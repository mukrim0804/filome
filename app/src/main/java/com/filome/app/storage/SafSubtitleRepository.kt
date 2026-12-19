package com.filome.app.storage

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.filome.server.media.MediaFolderIndexer
import com.filome.server.media.ScannedDocument
import com.filome.server.model.SubtitleTrackInfo
import com.filome.server.subtitle.SrtToWebVttConverter
import com.filome.server.subtitle.SubtitleRepository
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

data class SidecarSubtitleEntry(
    val trackId: String,
    val fileName: String,
    val label: String,
    val language: String,
    val format: String,
    val uriString: String,
    val rootUri: String,
)

class SafSubtitleRepository(
    context: Context,
    private val mediaRepository: SafMediaRepository,
) : SubtitleRepository {

    private val appContext = context.applicationContext
    private val contentResolver: ContentResolver = appContext.contentResolver
    private val subtitleCacheDir = File(appContext.cacheDir, "filome-subs")
    private val sidecarsByMediaId = ConcurrentHashMap<String, List<SidecarSubtitleEntry>>()
    private val activeExtraction = AtomicReference<Pair<String, AtomicBoolean>?>(null)

    fun registerScannedSidecars(
        rootUri: String,
        scannedDocuments: List<ScannedDocument>,
    ) {
        val mediaDocs = scannedDocuments.filter {
            it.fileSize >= 0L && MediaFolderIndexer.isSupportedMediaFile(it.fileName, it.reportedMimeType)
        }
        val subtitleDocs = scannedDocuments.filter { isSubtitleFileName(it.fileName) }
        if (mediaDocs.isEmpty()) return

        val subsByFolder = subtitleDocs.groupBy { it.relativeFolderPath }
        for (mediaDoc in mediaDocs) {
            val mediaId = MediaFolderIndexer.generateMediaId(mediaDoc.fileReference)
            val candidates = subsByFolder[mediaDoc.relativeFolderPath].orEmpty()
                .mapNotNull { sub ->
                    val score = matchSidecarScore(mediaDoc.fileName, sub.fileName) ?: return@mapNotNull null
                    score to sub
                }
                .sortedWith(compareBy<Pair<Int, ScannedDocument>>({ it.first }, { it.second.fileName.lowercase(Locale.US) }))

            if (candidates.isEmpty()) {
                sidecarsByMediaId.remove(mediaId)
            } else {
                val entries = candidates.mapIndexed { idx, (_, sub) ->
                    buildSidecarEntry(
                        videoFileName = mediaDoc.fileName,
                        subtitleFileName = sub.fileName,
                        subtitleUriString = sub.fileReference,
                        rootUri = rootUri,
                        index = idx,
                    )
                }
                sidecarsByMediaId[mediaId] = entries
            }
        }
    }

    fun getSidecarsForMedia(mediaId: String): List<SidecarSubtitleEntry> =
        sidecarsByMediaId[mediaId].orEmpty()

    /**
     * Resolves sidecar subtitles (.srt/.vtt/.ass/.ssa) for a media item.
     * Uses the in-memory cache when populated, and falls back to a fast single-folder
     * SAF sibling lookup on-demand (so auto-load works after cold app restarts or newly
     * dropped .srt files without requiring a full library rescan).
     */
    fun resolveSidecarsForMedia(mediaId: String): List<SidecarSubtitleEntry> {
        val cached = sidecarsByMediaId[mediaId]
        if (!cached.isNullOrEmpty() && mediaRepository.hasActiveReadGrant(cached.first().rootUri)) {
            return cached
        }

        val media = mediaRepository.getMedia(mediaId) ?: return emptyList()
        val lookup = mediaRepository.resolveAuthorizedStreamLookup(mediaId) ?: return emptyList()
        val rootUri = Uri.parse(lookup.rootUri)
        if (!DocumentsContract.isTreeUri(rootUri)) {
            return cached.orEmpty()
        }

        val discovered = discoverSiblingSidecarsInTree(
            treeUri = rootUri,
            rootUriString = lookup.rootUri,
            mediaUri = Uri.parse(lookup.fileReference),
            videoFileName = media.fileName,
        )
        if (discovered.isNotEmpty()) {
            sidecarsByMediaId[mediaId] = discovered
        }
        return discovered
    }

    fun loadSidecarWebVtt(entry: SidecarSubtitleEntry): String? {
        if (!mediaRepository.hasActiveReadGrant(entry.rootUri)) return null
        val raw = readTextBounded(Uri.parse(entry.uriString)) ?: return null
        return SrtToWebVttConverter.convert(raw, entry.format)
    }

    override fun listSubtitles(mediaId: String): List<SubtitleTrackInfo> {
        val tracks = mutableListOf<SubtitleTrackInfo>()

        resolveSidecarsForMedia(mediaId).forEach { side ->
            tracks.add(
                SubtitleTrackInfo(
                    id = side.trackId,
                    label = side.label,
                    language = side.language,
                    format = side.format,
                    source = "sidecar",
                ),
            )
        }

        val probed = mediaRepository.probeMetadata(mediaId)
        probed?.embeddedSubtitles.orEmpty().forEachIndexed { idx, emb ->
            tracks.add(
                SubtitleTrackInfo(
                    id = "emb_${emb.trackIndex}",
                    label = "Embedded ${idx + 1} (${emb.language.uppercase(Locale.US)})",
                    language = emb.language,
                    format = emb.format,
                    source = "embedded",
                ),
            )
        }

        return tracks
    }

    override fun loadSubtitleWebVtt(mediaId: String, trackId: String): String? {
        val sidecar = resolveSidecarsForMedia(mediaId).firstOrNull { it.trackId == trackId }
        if (sidecar != null) {
            return loadSidecarWebVtt(sidecar)
        }

        if (trackId.startsWith("emb_")) {
            val trackIndex = trackId.removePrefix("emb_").toIntOrNull() ?: return null
            val lookup = mediaRepository.resolveAuthorizedStreamLookup(mediaId) ?: return null
            val cacheFile = File(subtitleCacheDir, "${mediaId}_emb_${trackIndex}.vtt")
            val cancelFlag = AtomicBoolean(false)
            val currentToken = mediaId to cancelFlag
            val previous = activeExtraction.getAndSet(currentToken)
            if (previous != null && previous.first != mediaId) {
                // Immediately abort superseded full-file MKV subtitle scan from an earlier skipped episode
                previous.second.set(true)
            }
            return try {
                MediaCodecProbe.extractEmbeddedSubtitleToVtt(
                    contentResolver = contentResolver,
                    uri = Uri.parse(lookup.fileReference),
                    trackIndex = trackIndex,
                    cacheFile = cacheFile,
                    shouldCancel = { cancelFlag.get() },
                )
            } finally {
                activeExtraction.compareAndSet(currentToken, null)
            }
        }

        return null
    }

    private fun discoverSiblingSidecarsInTree(
        treeUri: Uri,
        rootUriString: String,
        mediaUri: Uri,
        videoFileName: String,
    ): List<SidecarSubtitleEntry> {
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return emptyList()
        val fileDocId = runCatching { DocumentsContract.getDocumentId(mediaUri) }.getOrNull() ?: return emptyList()
        val parentDocId = deriveParentDocumentId(treeDocId, fileDocId)

        val candidateFolders = if (parentDocId != treeDocId) listOf(parentDocId, treeDocId) else listOf(treeDocId)
        for (folderDocId in candidateFolders) {
            val matches = queryMatchingSubtitlesInFolder(
                treeUri = treeUri,
                rootUriString = rootUriString,
                folderDocId = folderDocId,
                videoFileName = videoFileName,
            )
            if (matches.isNotEmpty()) return matches
        }
        return emptyList()
    }

    private fun queryMatchingSubtitlesInFolder(
        treeUri: Uri,
        rootUriString: String,
        folderDocId: String,
        videoFileName: String,
    ): List<SidecarSubtitleEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderDocId)
        val matched = mutableListOf<Triple<Int, String, String>>() // (score, displayName, docUriString)

        runCatching {
            contentResolver.query(childrenUri, SIBLING_PROJECTION, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0 && !cursor.isNull(idIdx)) cursor.getString(idIdx) else continue
                    val name = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else continue
                    val mime = if (mimeIdx >= 0 && !cursor.isNull(mimeIdx)) cursor.getString(mimeIdx) else null
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue

                    val score = matchSidecarScore(videoFileName, name) ?: continue
                    val subUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString()
                    matched.add(Triple(score, name, subUri))
                }
            }
        }

        if (matched.isEmpty()) return emptyList()

        return matched
            .sortedWith(compareBy<Triple<Int, String, String>>({ it.first }, { it.second.lowercase(Locale.US) }))
            .mapIndexed { idx, (_, name, subUri) ->
                buildSidecarEntry(
                    videoFileName = videoFileName,
                    subtitleFileName = name,
                    subtitleUriString = subUri,
                    rootUri = rootUriString,
                    index = idx,
                )
            }
    }

    private fun readTextBounded(uri: Uri): String? = runCatching {
        contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8 * 1024)
            var total = 0
            while (total < MAX_SIDECAR_BYTES) {
                val maxRead = minOf(buf.size, MAX_SIDECAR_BYTES - total)
                val read = input.read(buf, 0, maxRead)
                if (read <= 0) break
                out.write(buf, 0, read)
                total += read
            }
            decodeSubtitleBytes(out.toByteArray())
        }
    }.getOrNull()

    companion object {
        private const val MAX_SIDECAR_BYTES = 5 * 1024 * 1024
        private val SIBLING_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )

        internal fun isSubtitleFileName(fileName: String): Boolean {
            val trimmed = fileName.trim()
            if (trimmed.isEmpty() || trimmed.startsWith('.')) return false
            return when (trimmed.substringAfterLast('.', "").lowercase(Locale.US)) {
                "srt", "vtt", "ass", "ssa" -> true
                else -> false
            }
        }

        private fun normalizeBaseName(fileName: String): String {
            val base = fileName.trim().substringBeforeLast('.', fileName.trim())
            return Normalizer.normalize(base, Normalizer.Form.NFC)
                .trim()
                .lowercase(Locale.US)
        }

        private fun safeUrlDecode(raw: String): String = runCatching {
            URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(raw)

        /**
         * Matches a subtitle filename against a video filename (case-insensitive, Unicode NFC,
         * URL-encoding tolerant). Returns priority score (0 = exact basename match, 1 = dot
         * language suffix, 2 = underscore/bracket suffix, 3 = hyphen text tag), or null if unrelated.
         */
        internal fun matchSidecarScore(videoFileName: String, subtitleFileName: String): Int? {
            if (!isSubtitleFileName(subtitleFileName)) return null
            val vRaw = normalizeBaseName(videoFileName)
            val sRaw = normalizeBaseName(subtitleFileName)
            scoreBasePair(vRaw, sRaw)?.let { return it }

            val vDec = normalizeBaseName(safeUrlDecode(videoFileName))
            val sDec = normalizeBaseName(safeUrlDecode(subtitleFileName))
            return scoreBasePair(vDec, sDec)
        }

        private fun scoreBasePair(videoBase: String, subBase: String): Int? {
            if (videoBase.isEmpty() || subBase.isEmpty()) return null
            if (subBase == videoBase) return 0
            if (!subBase.startsWith(videoBase)) return null

            val remainder = subBase.substring(videoBase.length)
            if (remainder.isEmpty()) return 0

            val firstChar = remainder[0]
            return when {
                firstChar == '.' -> if (remainder.length > 1) 1 else null
                firstChar == '_' -> {
                    val tag = remainder.substring(1).trim()
                    if (tag.isNotEmpty() && !tag.all { it.isDigit() }) 2 else null
                }
                firstChar == '(' || firstChar == '[' -> 2
                firstChar == ' ' -> {
                    val trimmed = remainder.trimStart()
                    when {
                        trimmed.startsWith('(') || trimmed.startsWith('[') -> 2
                        trimmed.startsWith('-') -> {
                            val tag = trimmed.substring(1).trim()
                            if (tag.isNotEmpty() && tag.any { it.isLetter() }) 3 else null
                        }
                        else -> null
                    }
                }
                firstChar == '-' -> {
                    val tag = remainder.substring(1).trim()
                    if (tag.isNotEmpty() && tag.any { it.isLetter() }) 3 else null
                }
                else -> null
            }
        }

        internal fun deriveParentDocumentId(treeDocId: String, fileDocId: String): String {
            val lastColon = fileDocId.lastIndexOf(':')
            val lastSlash = fileDocId.lastIndexOf('/')
            if (lastSlash > lastColon) {
                val candidate = fileDocId.substring(0, lastSlash)
                if (candidate.length >= treeDocId.length) {
                    return candidate
                }
            }
            return treeDocId
        }

        internal fun decodeSubtitleBytes(bytes: ByteArray): String {
            if (bytes.isEmpty()) return ""
            if (bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() &&
                bytes[1] == 0xBB.toByte() &&
                bytes[2] == 0xBF.toByte()
            ) {
                return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            }
            if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
            return try {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString()
            } catch (_: CharacterCodingException) {
                runCatching { String(bytes, Charset.forName("windows-1252")) }
                    .getOrElse { String(bytes, Charsets.ISO_8859_1) }
            }
        }

        internal fun buildSidecarEntry(
            videoFileName: String,
            subtitleFileName: String,
            subtitleUriString: String,
            rootUri: String,
            index: Int,
        ): SidecarSubtitleEntry {
            val ext = subtitleFileName.substringAfterLast('.', "srt").lowercase(Locale.US)
            val vBase = normalizeBaseName(safeUrlDecode(videoFileName))
            val sBaseRaw = safeUrlDecode(subtitleFileName).trim().substringBeforeLast('.', subtitleFileName.trim())
            val sBaseNorm = normalizeBaseName(safeUrlDecode(subtitleFileName))
            val rawSuffix = if (sBaseNorm.startsWith(vBase) && sBaseRaw.length > vBase.length) {
                sBaseRaw.substring(vBase.length)
                    .trim()
                    .trimStart('.', '_', '-', ' ', '(', '[')
                    .trimEnd(')', ']', ' ')
                    .trim()
            } else {
                ""
            }
            val lang = rawSuffix.takeIf { it.length in 2..8 && it.all { c -> c.isLetterOrDigit() || c == '-' } }
                ?.lowercase(Locale.US) ?: "und"
            val label = when {
                rawSuffix.isNotEmpty() && rawSuffix.length <= 10 -> "${rawSuffix.uppercase(Locale.US)} ($ext)"
                rawSuffix.isNotEmpty() -> "$rawSuffix ($ext)"
                else -> "Subtitle ${index + 1} ($ext)"
            }
            return SidecarSubtitleEntry(
                trackId = "side_${MediaFolderIndexer.generateMediaId(subtitleUriString).take(10)}",
                fileName = subtitleFileName,
                label = label,
                language = lang,
                format = ext,
                uriString = subtitleUriString,
                rootUri = rootUri,
            )
        }
    }
}
