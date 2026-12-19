package com.filome.server.media

import com.filome.server.model.MediaItem
import com.filome.server.model.MediaListResponse
import com.filome.server.model.SeriesGroup
import java.security.MessageDigest

data class ScannedDocument(
    val fileReference: String,
    val relativeFolderPath: String,
    val fileName: String,
    val fileSize: Long,
    val reportedMimeType: String?,
    val lastModifiedMs: Long = 0L,
    val durationMs: Long = 0L,
)

data class IndexedMediaRecord(
    val item: MediaItem,
    val fileReference: String,
)

object MediaFolderIndexer {
    private val EXTENSION_MIME_MAP = mapOf(
        "mp4" to "video/mp4",
        "m4v" to "video/x-m4v",
        "mkv" to "video/x-matroska",
        "webm" to "video/webm",
        "mov" to "video/quicktime",
        "avi" to "video/x-msvideo",
        "ts" to "video/mp2t",
        "m2ts" to "video/mp2t",
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "flac" to "audio/flac",
        "ogg" to "audio/ogg",
        "wav" to "audio/wav",
    )

    private val MEDIA_ITEM_COMPARATOR = Comparator<MediaItem> { a, b ->
        val orderCmp = a.sortOrder.compareTo(b.sortOrder)
        if (orderCmp != 0) return@Comparator orderCmp
        val fileCmp = NaturalSortComparator.compare(a.fileName, b.fileName)
        if (fileCmp != 0) fileCmp else a.id.compareTo(b.id)
    }

    fun normalizeFolderPath(raw: String?): String? {
        val segments = raw
            ?.filter { !it.isISOControl() }
            ?.split('/', '\\')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() && !it.startsWith('.') }
            .orEmpty()
        return if (segments.isEmpty()) null else segments.joinToString(" / ").take(120)
    }

    fun generateMediaId(fileReference: String): String {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(fileReference.toByteArray(Charsets.UTF_8))
        return hash.take(8).joinToString("") { "%02x".format(it) }
    }

    fun titleFromFileName(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) fileName.substring(0, dot) else fileName
    }

    fun resolveMimeType(reportedMime: String?, fileName: String): String {
        val cleaned = reportedMime?.trim()?.lowercase()
        if (!cleaned.isNullOrEmpty() && cleaned != "application/octet-stream") {
            return cleaned
        }
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return EXTENSION_MIME_MAP[ext] ?: "application/octet-stream"
    }

    fun isSupportedMediaFile(fileName: String, reportedMime: String?): Boolean {
        val trimmedName = fileName.trim()
        if (trimmedName.isEmpty() || trimmedName.startsWith('.')) return false

        val ext = trimmedName.substringAfterLast('.', "").lowercase()
        if (ext in EXTENSION_MIME_MAP) return true

        val mime = reportedMime?.trim()?.lowercase().orEmpty()
        return mime.startsWith("video/") || mime.startsWith("audio/")
    }

    fun index(documents: List<ScannedDocument>): List<IndexedMediaRecord> {
        val records = ArrayList<IndexedMediaRecord>(documents.size)

        for (doc in documents) {
            if (doc.fileSize < 0L) continue
            if (!isSupportedMediaFile(doc.fileName, doc.reportedMimeType)) continue

            val folderSegments = doc.relativeFolderPath
                .split('/', '\\')
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            if (folderSegments.any { it.startsWith('.') }) continue

            val seriesName = if (folderSegments.isEmpty()) {
                null
            } else {
                folderSegments.joinToString(" / ")
            }

            val id = generateMediaId(doc.fileReference)
            val mimeType = resolveMimeType(doc.reportedMimeType, doc.fileName)
            val item = MediaItem(
                id = id,
                title = titleFromFileName(doc.fileName),
                fileName = doc.fileName,
                fileSize = doc.fileSize,
                mimeType = mimeType,
                lastModifiedMs = doc.lastModifiedMs,
                durationMs = doc.durationMs,
                seriesName = seriesName,
            )
            records.add(IndexedMediaRecord(item = item, fileReference = doc.fileReference))
        }

        return records.sortedWith { a, b ->
            compareCatalogOrder(a.item, b.item)
        }
    }

    fun sortMediaItems(items: List<MediaItem>): List<MediaItem> =
        items.sortedWith(::compareCatalogOrder)

    fun buildCatalogResponse(
        items: List<MediaItem>,
        seriesFilter: String? = null,
        virtualFolders: List<String> = emptyList(),
    ): MediaListResponse {
        val normalizedFilter = seriesFilter?.trim()?.takeIf { it.isNotEmpty() }
        val scoped = if (normalizedFilter != null) {
            items.filter { it.seriesName.equals(normalizedFilter, ignoreCase = true) }
        } else {
            items
        }

        val movies = scoped
            .filter { it.seriesName.isNullOrBlank() }
            .sortedWith(MEDIA_ITEM_COMPARATOR)

        val seriesGroups = scoped
            .filter { !it.seriesName.isNullOrBlank() }
            .groupBy { it.seriesName!! }
            .entries
            .sortedWith { a, b -> NaturalSortComparator.compare(a.key, b.key) }
            .map { (name, episodes) ->
                val sortedEpisodes = episodes.sortedWith(MEDIA_ITEM_COMPARATOR)
                SeriesGroup(
                    name = name,
                    episodeCount = sortedEpisodes.size,
                    episodes = sortedEpisodes,
                )
            }

        val normalizedFolders = virtualFolders
            .asSequence()
            .mapNotNull { normalizeFolderPath(it) }
            .filter { path ->
                normalizedFilter == null ||
                    path.equals(normalizedFilter, ignoreCase = true) ||
                    path.startsWith("$normalizedFilter / ", ignoreCase = true)
            }
            .distinct()
            .sortedWith(NaturalSortComparator)
            .toList()

        val orderedItems = movies + seriesGroups.flatMap { it.episodes }
        return MediaListResponse(
            items = orderedItems,
            total = orderedItems.size,
            series = seriesGroups,
            movies = movies,
            folders = normalizedFolders,
        )
    }

    private fun compareCatalogOrder(a: MediaItem, b: MediaItem): Int {
        val sa = a.seriesName
        val sb = b.seriesName
        return when {
            sa == null && sb != null -> -1
            sa != null && sb == null -> 1
            sa != null && sb != null -> {
                val seriesCmp = NaturalSortComparator.compare(sa, sb)
                if (seriesCmp != 0) seriesCmp else MEDIA_ITEM_COMPARATOR.compare(a, b)
            }
            else -> MEDIA_ITEM_COMPARATOR.compare(a, b)
        }
    }
}
