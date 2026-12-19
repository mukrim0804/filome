package com.filome.app.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.filome.server.auth.AuthManager
import com.filome.server.media.MediaFolderIndexer
import com.filome.server.media.MediaIdValidator
import com.filome.server.media.MediaRepository
import com.filome.server.media.MediaStreamHandle
import com.filome.server.model.MediaCodecInfo
import com.filome.server.model.MediaItem
import com.filome.server.model.SeriesGroup
import com.filome.server.playback.PlaybackStore
import com.filome.server.playback.WatchProgressRecord
import com.filome.server.streaming.AudioPcmStreamHandle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap

data class LibraryUiSnapshot(
    val rootCount: Int = 0,
    val roots: List<SafRootRecord> = emptyList(),
    val virtualFolders: List<String> = emptyList(),
    val totalMedia: Int = 0,
    val movieCount: Int = 0,
    val series: List<SeriesGroup> = emptyList(),
    val movies: List<MediaItem> = emptyList(),
    val items: List<MediaItem> = emptyList(),
    val progressMap: Map<String, WatchProgressRecord> = emptyMap(),
    val isScanning: Boolean = false,
)

class SafMediaRepository(
    context: Context,
) : MediaRepository {

    private val appContext = context.applicationContext
    private val contentResolver = appContext.contentResolver
    val dbHelper = FilomeDatabaseHelper(appContext)
    val authManager = AuthManager(
        deviceStore = SqliteDeviceStore(dbHelper),
        onStateChanged = { com.filome.app.service.FilomeServerService.refreshPairingState(appContext) },
    )
    val playbackStore: PlaybackStore = SqlitePlaybackStore(
        dbHelper = dbHelper,
        onProgressChanged = { refreshProgressSnapshot() },
    )
    val subtitleRepository = SafSubtitleRepository(appContext, this)
    private val thumbnailExtractor = MediaThumbnailExtractor(appContext)

    private val scanLock = Any()
    private val probeLocks = ConcurrentHashMap<String, Any>()
    private val probeCache = ConcurrentHashMap<String, ProbedMediaMetadata>()
    private val audioBridgeLock = Any()
    private val activeAudioHandles = ArrayDeque<AudioPcmStreamHandle>()

    private val _libraryState = MutableStateFlow(LibraryUiSnapshot())
    val libraryState: StateFlow<LibraryUiSnapshot> = _libraryState.asStateFlow()

    fun loadCachedSnapshot() {
        publishSnapshot(isScanning = _libraryState.value.isScanning)
    }

    fun refreshProgressSnapshot() {
        val map = playbackStore.listProgress().associateBy { it.mediaId }
        _libraryState.value = _libraryState.value.copy(progressMap = map)
    }

    fun getOrGenerateThumbnailFile(id: String): File? {
        val lookup = resolveAuthorizedStreamLookup(id) ?: return null
        return thumbnailExtractor.getOrGenerateThumbnailFile(
            mediaId = id,
            uri = Uri.parse(lookup.fileReference),
            onDurationDetected = { durMs -> dbHelper.updateMediaDurationIfUnset(id, durMs) },
        )
    }

    override fun loadThumbnailJpeg(id: String): ByteArray? {
        val lookup = resolveAuthorizedStreamLookup(id) ?: return null
        return thumbnailExtractor.loadThumbnailBytes(
            mediaId = id,
            uri = Uri.parse(lookup.fileReference),
            onDurationDetected = { durMs -> dbHelper.updateMediaDurationIfUnset(id, durMs) },
        )
    }

    fun resolveAuthorizedDocumentUri(id: String): Uri? =
        resolveAuthorizedStreamLookup(id)?.let { Uri.parse(it.fileReference) }

    fun addFolderTreeUri(treeUri: Uri, targetVirtualFolder: String? = null): Int {
        runCatching {
            contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }

        return synchronized(scanLock) {
            setScanning(true)
            try {
                val nowMs = System.currentTimeMillis()
                val rootKey = treeUri.toString()
                val displayName = SafTreeScanner.resolveTreeDisplayName(contentResolver, treeUri)
                val normalizedTarget = MediaFolderIndexer.normalizeFolderPath(targetVirtualFolder)
                dbHelper.upsertSafRoot(
                    uri = rootKey,
                    kind = FilomeDatabaseHelper.KIND_TREE,
                    displayName = displayName,
                    nowMs = nowMs,
                )

                val scanned = SafTreeScanner.scanTree(
                    contentResolver = contentResolver,
                    treeUri = treeUri,
                    rootFolderName = if (normalizedTarget != null) "" else displayName,
                )
                val indexed = MediaFolderIndexer.index(scanned)
                dbHelper.syncMediaForRoot(rootUri = rootKey, records = indexed, nowMs = nowMs)
                if (normalizedTarget != null) {
                    dbHelper.createVirtualFolder(normalizedTarget, nowMs)
                    for (rec in indexed) {
                        val sub = MediaFolderIndexer.normalizeFolderPath(rec.item.seriesName)
                        val dest = if (sub == null) normalizedTarget else "$normalizedTarget / $sub"
                        dbHelper.unhideMedia(rec.item.id, nowMs)
                        dbHelper.updateMediaMetadata(id = rec.item.id, seriesName = dest, nowMs = nowMs)
                    }
                }
                subtitleRepository.registerScannedSidecars(rootKey, scanned)
                probeCache.clear()
                publishSnapshot(isScanning = false)
                indexed.size
            } finally {
                if (_libraryState.value.isScanning) {
                    setScanning(false)
                }
            }
        }
    }

    fun addDocumentUri(documentUri: Uri, targetVirtualFolder: String? = null): MediaItem? {
        runCatching {
            contentResolver.takePersistableUriPermission(
                documentUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }

        return synchronized(scanLock) {
            val nowMs = System.currentTimeMillis()
            val rootKey = documentUri.toString()
            val doc = SafTreeScanner.scanSingleDocument(contentResolver, documentUri) ?: return@synchronized null
            val indexed = MediaFolderIndexer.index(listOf(doc))
            val record = indexed.firstOrNull() ?: return@synchronized null
            val normalizedTarget = MediaFolderIndexer.normalizeFolderPath(targetVirtualFolder)

            dbHelper.upsertSafRoot(
                uri = rootKey,
                kind = FilomeDatabaseHelper.KIND_DOCUMENT,
                displayName = record.item.title,
                nowMs = nowMs,
            )
            dbHelper.syncMediaForRoot(rootUri = rootKey, records = indexed, nowMs = nowMs)
            dbHelper.unhideMedia(record.item.id, nowMs)
            val finalItem = if (normalizedTarget != null) {
                dbHelper.createVirtualFolder(normalizedTarget, nowMs)
                dbHelper.updateMediaMetadata(
                    id = record.item.id,
                    seriesName = normalizedTarget,
                    nowMs = nowMs,
                ) ?: record.item
            } else {
                record.item
            }
            probeCache.remove(record.item.id)
            publishSnapshot(isScanning = false)
            finalItem
        }
    }

    fun rescanAllRoots(): Int {
        return synchronized(scanLock) {
            setScanning(true)
            try {
                val nowMs = System.currentTimeMillis()
                val grantedReadUris = currentGrantedReadUris()
                val roots = dbHelper.listSafRoots()
                var totalIndexed = 0

                for (root in roots) {
                    if (root.uri !in grantedReadUris) {
                        dbHelper.deleteSafRootAndMedia(root.uri)
                        continue
                    }

                    val parsedUri = Uri.parse(root.uri)
                    val scanned = when (root.kind) {
                        FilomeDatabaseHelper.KIND_TREE -> SafTreeScanner.scanTree(contentResolver, parsedUri, root.displayName)
                        FilomeDatabaseHelper.KIND_DOCUMENT -> listOfNotNull(
                            SafTreeScanner.scanSingleDocument(contentResolver, parsedUri),
                        )
                        else -> emptyList()
                    }
                    val indexed = MediaFolderIndexer.index(scanned)
                    dbHelper.syncMediaForRoot(rootUri = root.uri, records = indexed, nowMs = nowMs)
                    subtitleRepository.registerScannedSidecars(root.uri, scanned)
                    totalIndexed += indexed.size
                }

                probeCache.clear()
                publishSnapshot(isScanning = false)
                totalIndexed
            } finally {
                if (_libraryState.value.isScanning) {
                    setScanning(false)
                }
            }
        }
    }

    override fun listMedia(): List<MediaItem> =
        MediaFolderIndexer.sortMediaItems(dbHelper.listAllMedia())

    override fun getMedia(id: String): MediaItem? {
        if (!MediaIdValidator.isValid(id)) return null
        return dbHelper.getMediaById(id)
    }

    override fun updateMedia(
        id: String,
        title: String?,
        seriesName: String?,
        clearSeries: Boolean,
        sortOrder: Int?,
    ): MediaItem? {
        if (!MediaIdValidator.isValid(id)) return null
        val updated = dbHelper.updateMediaMetadata(
            id = id,
            title = title,
            seriesName = seriesName,
            clearSeries = clearSeries,
            sortOrder = sortOrder,
        ) ?: return null
        publishSnapshot(isScanning = _libraryState.value.isScanning)
        return updated
    }

    override fun deleteMedia(id: String): Boolean {
        if (!MediaIdValidator.isValid(id)) return false
        val result = dbHelper.softDeleteMediaWithCleanup(id)
        if (result.deleted) {
            result.revokedRootUri?.let { releaseSafReadPermission(it) }
            probeCache.remove(id)
            publishSnapshot(isScanning = _libraryState.value.isScanning)
        }
        return result.deleted
    }

    fun deleteMediaBatch(ids: Collection<String>): Int {
        var removedCount = 0
        for (id in ids) {
            if (!MediaIdValidator.isValid(id)) continue
            val result = dbHelper.softDeleteMediaWithCleanup(id)
            if (result.deleted) {
                removedCount++
                result.revokedRootUri?.let { releaseSafReadPermission(it) }
                probeCache.remove(id)
            }
        }
        if (removedCount > 0) {
            publishSnapshot(isScanning = _libraryState.value.isScanning)
        }
        return removedCount
    }

    fun moveMediaBatch(
        ids: Collection<String>,
        targetFolder: String?,
        moveToMovies: Boolean = false,
    ): Int {
        val cleanFolder = MediaFolderIndexer.normalizeFolderPath(targetFolder)
        if (!moveToMovies && cleanFolder == null) return 0

        var movedCount = 0
        for (id in ids) {
            if (!MediaIdValidator.isValid(id)) continue
            val updated = dbHelper.updateMediaMetadata(
                id = id,
                seriesName = if (moveToMovies) null else cleanFolder,
                clearSeries = moveToMovies,
            )
            if (updated != null) movedCount++
        }
        if (movedCount > 0) {
            publishSnapshot(isScanning = _libraryState.value.isScanning)
        }
        return movedCount
    }

    override fun listVirtualFolders(): List<String> = dbHelper.listVirtualFolders()

    override fun createFolder(path: String): String? {
        val created = dbHelper.createVirtualFolder(path) ?: return null
        publishSnapshot(isScanning = _libraryState.value.isScanning)
        return created
    }

    override fun renameFolder(
        oldName: String?,
        newName: String,
        isMoviesBucket: Boolean,
    ): Int {
        val cleanNew = MediaFolderIndexer.normalizeFolderPath(newName) ?: return 0
        val cleanOld = if (isMoviesBucket) null else MediaFolderIndexer.normalizeFolderPath(oldName)
        val affected = dbHelper.renameFolder(
            oldName = cleanOld,
            newName = cleanNew,
            isMoviesBucket = isMoviesBucket,
        )
        if (affected > 0) {
            publishSnapshot(isScanning = _libraryState.value.isScanning)
        }
        return affected
    }

    override fun deleteFolder(
        folderName: String?,
        isMoviesBucket: Boolean,
    ): Int {
        val cleanName = if (isMoviesBucket) null else MediaFolderIndexer.normalizeFolderPath(folderName)
        val result = dbHelper.softDeleteFolder(
            folderName = cleanName,
            isMoviesBucket = isMoviesBucket,
        )
        if (result.affectedCount > 0) {
            result.revokedRootUris.forEach { releaseSafReadPermission(it) }
            probeCache.clear()
            publishSnapshot(isScanning = _libraryState.value.isScanning)
        }
        return result.affectedCount
    }

    fun removeSafRoot(rootUri: String): Boolean {
        return synchronized(scanLock) {
            val existed = dbHelper.listSafRoots().any { it.uri == rootUri }
            if (!existed) return@synchronized false
            dbHelper.deleteSafRootAndMedia(rootUri)
            releaseSafReadPermission(rootUri)
            probeCache.clear()
            publishSnapshot(isScanning = false)
            true
        }
    }

    private fun releaseSafReadPermission(rootUri: String) {
        runCatching {
            contentResolver.releasePersistableUriPermission(
                Uri.parse(rootUri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    fun resetAllWatchHistory(): Int = playbackStore.clearAllProgress()

    fun resetMediaProgress(mediaId: String): Boolean = playbackStore.clearProgress(mediaId)

    override fun getCodecInfo(id: String): MediaCodecInfo? = probeMetadata(id)?.codecInfo

    fun probeMetadata(id: String): ProbedMediaMetadata? {
        probeCache[id]?.let { return it }
        val itemLock = probeLocks.computeIfAbsent(id) { Any() }
        return synchronized(itemLock) {
            probeCache[id]?.let { return@synchronized it }
            val media = getMedia(id) ?: return@synchronized null
            val lookup = resolveAuthorizedStreamLookup(id) ?: return@synchronized null
            val probed = MediaCodecProbe.probe(
                contentResolver = contentResolver,
                uri = Uri.parse(lookup.fileReference),
                containerMime = media.mimeType,
            ) ?: return@synchronized null
            probeCache[id] = probed
            if (probed.durationMs > 0L) {
                dbHelper.updateMediaDurationIfUnset(id, probed.durationMs)
            }
            probed
        }
    }

    fun hasActiveReadGrant(rootUri: String): Boolean = rootUri in currentGrantedReadUris()

    fun resolveAuthorizedStreamLookup(id: String): MediaStreamLookup? {
        if (!MediaIdValidator.isValid(id)) return null
        val lookup = dbHelper.getStreamLookup(id) ?: return null
        if (!hasActiveReadGrant(lookup.rootUri)) return null
        return lookup
    }

    override fun openStream(id: String): MediaStreamHandle? {
        val lookup = resolveAuthorizedStreamLookup(id) ?: return null
        val pfd = try {
            contentResolver.openFileDescriptor(Uri.parse(lookup.fileReference), "r")
        } catch (_: SecurityException) {
            null
        } catch (_: FileNotFoundException) {
            null
        } ?: return null

        return SafMediaStreamHandle(pfd)
    }

    override fun openAudioPcmStream(id: String, startMs: Long): AudioPcmStreamHandle? {
        val lookup = resolveAuthorizedStreamLookup(id) ?: return null
        val opened = AndroidAudioDecoderHandle.open(
            contentResolver = contentResolver,
            uri = Uri.parse(lookup.fileReference),
            startMs = startMs,
        ) ?: return null

        // Track active MediaCodec audio bridges and evict oldest if rapid switching leaves stale streams > 3
        val wrapped = object : AudioPcmStreamHandle by opened {
            override fun close() {
                synchronized(audioBridgeLock) {
                    activeAudioHandles.remove(this)
                }
                opened.close()
            }
        }
        val evicted = mutableListOf<AudioPcmStreamHandle>()
        synchronized(audioBridgeLock) {
            activeAudioHandles.addLast(wrapped)
            while (activeAudioHandles.size > MAX_CONCURRENT_AUDIO_BRIDGES) {
                evicted.add(activeAudioHandles.removeFirst())
            }
        }
        evicted.forEach { runCatching { it.close() } }
        return wrapped
    }

    private fun currentGrantedReadUris(): Set<String> =
        contentResolver.persistedUriPermissions
            .asSequence()
            .filter { it.isReadPermission }
            .map { it.uri.toString() }
            .toSet()

    private fun setScanning(scanning: Boolean) {
        _libraryState.value = _libraryState.value.copy(isScanning = scanning)
    }

    private fun publishSnapshot(isScanning: Boolean) {
        val roots = dbHelper.listSafRoots()
        val virtualFolders = dbHelper.listVirtualFolders()
        val catalog = MediaFolderIndexer.buildCatalogResponse(dbHelper.listAllMedia(), virtualFolders = virtualFolders)
        val progress = playbackStore.listProgress().associateBy { it.mediaId }
        _libraryState.value = LibraryUiSnapshot(
            rootCount = roots.size,
            roots = roots,
            virtualFolders = catalog.folders,
            totalMedia = catalog.total,
            movieCount = catalog.movies.size,
            series = catalog.series,
            movies = catalog.movies,
            items = catalog.items,
            progressMap = progress,
            isScanning = isScanning,
        )
    }

    companion object {
        private const val MAX_CONCURRENT_AUDIO_BRIDGES = 3

        @Volatile
        private var instance: SafMediaRepository? = null

        fun getInstance(context: Context): SafMediaRepository =
            instance ?: synchronized(this) {
                instance ?: SafMediaRepository(context).also { instance = it }
            }
    }
}
