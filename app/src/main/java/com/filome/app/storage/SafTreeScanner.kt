package com.filome.app.storage

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.filome.server.media.ScannedDocument

object SafTreeScanner {
    private const val MAX_DEPTH = 6
    private const val MAX_FILES_PER_ROOT = 5_000

    private val CHILD_PROJECTION = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
    )

    private data class PendingFolder(
        val documentId: String,
        val relativeFolderPath: String,
        val depth: Int,
    )

    fun resolveTreeDisplayName(contentResolver: ContentResolver, treeUri: Uri): String {
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (rootDocId != null) {
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            val queried = runCatching {
                contentResolver.query(
                    rootDocUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
                }
            }.getOrNull()
            if (!queried.isNullOrBlank()) return queried
        }
        return treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')?.ifBlank { "Media Folder" }
            ?: "Media Folder"
    }

    internal fun normalizeRootFolderName(rawName: String?): String =
        rawName
            ?.trim()
            ?.replace('/', ' ')
            ?.replace('\\', ' ')
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.startsWith('.') }
            ?: ""

    fun scanTree(
        contentResolver: ContentResolver,
        treeUri: Uri,
        rootFolderName: String? = null,
    ): List<ScannedDocument> {
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return emptyList()

        val initialFolderPath = normalizeRootFolderName(
            rootFolderName ?: resolveTreeDisplayName(contentResolver, treeUri),
        )
        val scanned = mutableListOf<ScannedDocument>()
        val queue = ArrayDeque<PendingFolder>()
        val visited = HashSet<String>()

        queue.addLast(PendingFolder(documentId = rootDocId, relativeFolderPath = initialFolderPath, depth = 0))
        visited.add(rootDocId)

        while (queue.isNotEmpty() && scanned.size < MAX_FILES_PER_ROOT) {
            val current = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, current.documentId)

            runCatching {
                contentResolver.query(childrenUri, CHILD_PROJECTION, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext() && scanned.size < MAX_FILES_PER_ROOT) {
                        val docId = if (idIdx >= 0 && !cursor.isNull(idIdx)) cursor.getString(idIdx) else continue
                        val name = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else continue
                        val mime = if (mimeIdx >= 0 && !cursor.isNull(mimeIdx)) cursor.getString(mimeIdx) else null
                        val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else -1L
                        val lastMod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L

                        if (name.startsWith('.')) continue

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (current.depth < MAX_DEPTH && visited.add(docId)) {
                                val childPath = if (current.relativeFolderPath.isEmpty()) {
                                    name
                                } else {
                                    "${current.relativeFolderPath}/$name"
                                }
                                queue.addLast(
                                    PendingFolder(
                                        documentId = docId,
                                        relativeFolderPath = childPath,
                                        depth = current.depth + 1,
                                    ),
                                )
                            }
                        } else {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            val resolvedSize = if (size >= 0L) size else probeStatSize(contentResolver, docUri) ?: continue
                            scanned.add(
                                ScannedDocument(
                                    fileReference = docUri.toString(),
                                    relativeFolderPath = current.relativeFolderPath,
                                    fileName = name,
                                    fileSize = resolvedSize,
                                    reportedMimeType = mime,
                                    lastModifiedMs = lastMod,
                                ),
                            )
                        }
                    }
                }
            }
        }

        return scanned
    }

    fun scanSingleDocument(contentResolver: ContentResolver, documentUri: Uri): ScannedDocument? {
        var displayName: String? = null
        var fileSize: Long? = null
        var lastModified = 0L

        val projection = arrayOf(
            OpenableColumns.DISPLAY_NAME,
            OpenableColumns.SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        runCatching {
            contentResolver.query(documentUri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        fileSize = cursor.getLong(sizeIdx)
                    }
                    if (modIdx >= 0 && !cursor.isNull(modIdx)) {
                        lastModified = cursor.getLong(modIdx)
                    }
                }
            }
        }

        val resolvedSize = fileSize?.takeIf { it >= 0L }
            ?: probeStatSize(contentResolver, documentUri)
            ?: return null
        val safeName = displayName?.takeIf { it.isNotBlank() } ?: return null
        val mime = runCatching { contentResolver.getType(documentUri) }.getOrNull()

        return ScannedDocument(
            fileReference = documentUri.toString(),
            relativeFolderPath = "",
            fileName = safeName,
            fileSize = resolvedSize,
            reportedMimeType = mime,
            lastModifiedMs = lastModified,
        )
    }

    private fun probeStatSize(contentResolver: ContentResolver, uri: Uri): Long? =
        runCatching {
            contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                pfd.statSize.takeIf { it >= 0L }
            }
        }.getOrNull()
}
