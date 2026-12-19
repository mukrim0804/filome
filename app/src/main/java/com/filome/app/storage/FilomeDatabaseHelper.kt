package com.filome.app.storage

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.filome.server.media.IndexedMediaRecord
import com.filome.server.model.MediaItem
import com.filome.server.storage.FilomeSchema

data class SafRootRecord(
    val uri: String,
    val kind: String,
    val displayName: String,
    val addedAt: Long,
    val lastScannedAt: Long,
)

data class MediaStreamLookup(
    val id: String,
    val fileReference: String,
    val rootUri: String,
)

data class MediaDeleteResult(
    val deleted: Boolean,
    val revokedRootUri: String? = null,
)

data class FolderDeleteResult(
    val affectedCount: Int,
    val revokedRootUris: List<String> = emptyList(),
)

class FilomeDatabaseHelper(
    context: Context,
) : SQLiteOpenHelper(
    context.applicationContext,
    FilomeSchema.DATABASE_NAME,
    null,
    FilomeSchema.DATABASE_VERSION,
) {
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
        db.rawQuery("PRAGMA busy_timeout = 5000", null).use { cursor ->
            cursor.moveToFirst()
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        for (statement in FilomeSchema.CREATE_STATEMENTS) {
            db.execSQL(statement)
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Additive migrations only; never drop user watch_progress or paired devices tables.
        if (oldVersion < 2) {
            for (statement in FilomeSchema.MIGRATE_V1_TO_V2) {
                runCatching { db.execSQL(statement) }
            }
        }
        if (oldVersion < 3) {
            for (statement in FilomeSchema.MIGRATE_V2_TO_V3) {
                runCatching { db.execSQL(statement) }
            }
        }
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        if (!db.isReadOnly) {
            // Heal any watch_progress rows previously poisoned by a remote client with a faster clock.
            val now = System.currentTimeMillis()
            val healed = ContentValues().apply {
                put("updated_at", (now - 1_000L).coerceAtLeast(0L))
            }
            db.update("watch_progress", healed, "updated_at > ?", arrayOf(now.toString()))

            // Backfill original SAF tree folder names for legacy rows previously merged into root (NULL series_name).
            // Never touches series_override, so user renames or explicit moves to Movies remain intact.
            db.execSQL(
                """
                UPDATE media
                SET series_name = (
                    SELECT display_name FROM saf_roots
                    WHERE saf_roots.uri = media.root_uri AND saf_roots.kind = '$KIND_TREE'
                )
                WHERE (series_name IS NULL OR series_name = '')
                  AND EXISTS (
                      SELECT 1 FROM saf_roots
                      WHERE saf_roots.uri = media.root_uri
                        AND saf_roots.kind = '$KIND_TREE'
                        AND display_name IS NOT NULL
                        AND display_name != ''
                  )
                """.trimIndent(),
            )
        }
    }

    fun upsertSafRoot(
        uri: String,
        kind: String,
        displayName: String,
        nowMs: Long,
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val updateValues = ContentValues().apply {
                put("kind", kind)
                put("display_name", displayName)
            }
            val updated = db.update("saf_roots", updateValues, "uri = ?", arrayOf(uri))
            if (updated == 0) {
                val insertValues = ContentValues().apply {
                    put("uri", uri)
                    put("kind", kind)
                    put("display_name", displayName)
                    put("added_at", nowMs)
                    put("last_scanned_at", 0L)
                }
                db.insertOrThrow("saf_roots", null, insertValues)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun listSafRoots(limit: Int = MAX_ROOTS_LIMIT): List<SafRootRecord> {
        val result = mutableListOf<SafRootRecord>()
        readableDatabase.rawQuery(
            """
            SELECT uri, kind, display_name, added_at, last_scanned_at
            FROM saf_roots
            ORDER BY added_at ASC
            LIMIT ?
            """.trimIndent(),
            arrayOf(limit.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    SafRootRecord(
                        uri = cursor.getString(0),
                        kind = cursor.getString(1),
                        displayName = cursor.getString(2),
                        addedAt = cursor.getLong(3),
                        lastScannedAt = cursor.getLong(4),
                    ),
                )
            }
        }
        return result
    }

    fun deleteSafRootAndMedia(rootUri: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("media", "root_uri = ?", arrayOf(rootUri))
            db.delete("saf_roots", "uri = ?", arrayOf(rootUri))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun syncMediaForRoot(
        rootUri: String,
        records: List<IndexedMediaRecord>,
        nowMs: Long,
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val existingIds = HashSet<String>()
            db.rawQuery(
                "SELECT id FROM media WHERE root_uri = ?",
                arrayOf(rootUri),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    existingIds.add(cursor.getString(0))
                }
            }

            val scannedIds = HashSet<String>(records.size)
            for (record in records) {
                val item = record.item
                scannedIds.add(item.id)

                val updateValues = ContentValues().apply {
                    put("title", item.title)
                    put("file_name", item.fileName)
                    if (item.seriesName != null) {
                        put("series_name", item.seriesName)
                    } else {
                        putNull("series_name")
                    }
                    put("file_reference", record.fileReference)
                    put("root_uri", rootUri)
                    put("duration", item.durationMs)
                    put("file_size", item.fileSize)
                    put("mime_type", item.mimeType)
                    put("last_modified", item.lastModifiedMs)
                    put("updated_at", nowMs)
                }

                // Update in-place instead of INSERT OR REPLACE so watch_progress FK rows are preserved on minSdk 26+.
                val updatedRows = db.update("media", updateValues, "id = ?", arrayOf(item.id))
                if (updatedRows == 0) {
                    updateValues.put("id", item.id)
                    updateValues.put("created_at", nowMs)
                    db.insertOrThrow("media", null, updateValues)
                }
            }

            val staleIds = existingIds.filterNot { it in scannedIds }
            for (chunk in staleIds.chunked(DELETE_BATCH_SIZE)) {
                val placeholders = chunk.joinToString(",") { "?" }
                val args = Array(chunk.size + 1) { index ->
                    if (index == 0) rootUri else chunk[index - 1]
                }
                db.delete("media", "root_uri = ? AND id IN ($placeholders)", args)
            }

            val rootUpdate = ContentValues().apply {
                put("last_scanned_at", nowMs)
            }
            db.update("saf_roots", rootUpdate, "uri = ?", arrayOf(rootUri))

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun listAllMedia(limit: Int = MAX_MEDIA_LIMIT): List<MediaItem> {
        val result = mutableListOf<MediaItem>()
        readableDatabase.rawQuery(
            """
            SELECT id, COALESCE(title_override, title), file_name, file_size, mime_type,
                   last_modified, duration, series_name, series_override, sort_order
            FROM media
            WHERE is_hidden = 0
            ORDER BY sort_order ASC, id ASC
            LIMIT ?
            """.trimIndent(),
            arrayOf(limit.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(readMediaItem(cursor))
            }
        }
        return result
    }

    fun getMediaById(id: String): MediaItem? {
        readableDatabase.rawQuery(
            """
            SELECT id, COALESCE(title_override, title), file_name, file_size, mime_type,
                   last_modified, duration, series_name, series_override, sort_order
            FROM media
            WHERE id = ? AND is_hidden = 0
            LIMIT 1
            """.trimIndent(),
            arrayOf(id),
        ).use { cursor ->
            return if (cursor.moveToFirst()) readMediaItem(cursor) else null
        }
    }

    fun updateMediaMetadata(
        id: String,
        title: String? = null,
        seriesName: String? = null,
        clearSeries: Boolean = false,
        sortOrder: Int? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): MediaItem? {
        val db = writableDatabase
        val normalizedSeries = com.filome.server.media.MediaFolderIndexer.normalizeFolderPath(seriesName)
        val values = ContentValues().apply {
            if (title != null) put("title_override", title)
            when {
                clearSeries -> put("series_override", "")
                normalizedSeries != null -> put("series_override", normalizedSeries)
            }
            if (sortOrder != null) put("sort_order", sortOrder)
            put("updated_at", nowMs)
        }
        val rows = db.update("media", values, "id = ? AND is_hidden = 0", arrayOf(id))
        return if (rows > 0) getMediaById(id) else null
    }

    fun softDeleteMedia(id: String, nowMs: Long = System.currentTimeMillis()): Boolean =
        softDeleteMediaWithCleanup(id, nowMs).deleted

    fun softDeleteMediaWithCleanup(
        id: String,
        nowMs: Long = System.currentTimeMillis(),
    ): MediaDeleteResult {
        val db = writableDatabase
        db.beginTransaction()
        try {
            var rootUri: String? = null
            db.rawQuery(
                "SELECT root_uri FROM media WHERE id = ? AND is_hidden = 0 LIMIT 1",
                arrayOf(id),
            ).use { cursor ->
                if (cursor.moveToFirst()) {
                    rootUri = cursor.getString(0)
                }
            }
            val targetRoot = rootUri ?: return MediaDeleteResult(deleted = false)

            val values = ContentValues().apply {
                put("is_hidden", 1)
                put("updated_at", nowMs)
            }
            val updated = db.update("media", values, "id = ? AND is_hidden = 0", arrayOf(id))
            if (updated <= 0) return MediaDeleteResult(deleted = false)

            db.delete("watch_progress", "media_id = ?", arrayOf(id))

            var revokedRoot: String? = null
            if (countVisibleMediaForRoot(db, targetRoot) == 0) {
                db.delete("media", "root_uri = ?", arrayOf(targetRoot))
                db.delete("saf_roots", "uri = ?", arrayOf(targetRoot))
                revokedRoot = targetRoot
            }

            db.setTransactionSuccessful()
            return MediaDeleteResult(deleted = true, revokedRootUri = revokedRoot)
        } finally {
            db.endTransaction()
        }
    }

    fun createVirtualFolder(
        path: String,
        nowMs: Long = System.currentTimeMillis(),
    ): String? {
        val cleanPath = com.filome.server.media.MediaFolderIndexer.normalizeFolderPath(path) ?: return null
        val db = writableDatabase
        db.beginTransaction()
        try {
            insertVirtualFolderAncestors(db, cleanPath, nowMs)
            db.setTransactionSuccessful()
            return cleanPath
        } finally {
            db.endTransaction()
        }
    }

    fun listVirtualFolders(limit: Int = MAX_VIRTUAL_FOLDERS_LIMIT): List<String> {
        val result = mutableListOf<String>()
        readableDatabase.rawQuery(
            "SELECT path FROM virtual_folders ORDER BY path ASC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.getString(0))
            }
        }
        return result
    }

    private fun insertVirtualFolderAncestors(db: SQLiteDatabase, normalizedPath: String, nowMs: Long) {
        val parts = normalizedPath.split(" / ")
        for (i in 1..parts.size) {
            val prefix = parts.take(i).joinToString(" / ")
            val values = ContentValues().apply {
                put("path", prefix)
                put("created_at", nowMs)
            }
            db.insertWithOnConflict("virtual_folders", null, values, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    fun renameFolder(
        oldName: String?,
        newName: String,
        isMoviesBucket: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): Int {
        val cleanNew = com.filome.server.media.MediaFolderIndexer.normalizeFolderPath(newName) ?: return 0
        val cleanOld = if (isMoviesBucket) null else com.filome.server.media.MediaFolderIndexer.normalizeFolderPath(oldName)
        if (!isMoviesBucket && cleanOld == null) return 0

        val db = writableDatabase
        db.beginTransaction()
        try {
            val updates = mutableListOf<Pair<String, String>>()
            db.rawQuery(
                "SELECT id, series_name, series_override FROM media WHERE is_hidden = 0",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0)
                    val seriesCol = if (cursor.isNull(1)) null else cursor.getString(1)
                    val overrideCol = if (cursor.isNull(2)) null else cursor.getString(2)
                    val resolved = resolveEffectiveSeriesPath(seriesCol, overrideCol)

                    val nextPath = when {
                        isMoviesBucket -> if (resolved == null) cleanNew else null
                        resolved == cleanOld -> cleanNew
                        resolved != null && resolved.startsWith("$cleanOld / ") ->
                            cleanNew + resolved.removePrefix(cleanOld!!)
                        else -> null
                    }
                    if (nextPath != null) {
                        updates.add(id to nextPath)
                    }
                }
            }

            for ((id, nextPath) in updates) {
                val values = ContentValues().apply {
                    put("series_override", nextPath)
                    put("updated_at", nowMs)
                }
                db.update("media", values, "id = ?", arrayOf(id))
            }

            var vfUpdated = 0
            if (!isMoviesBucket && cleanOld != null) {
                val matchedVfs = mutableListOf<String>()
                db.rawQuery("SELECT path FROM virtual_folders", null).use { cursor ->
                    while (cursor.moveToNext()) {
                        val p = cursor.getString(0)
                        if (p == cleanOld || p.startsWith("$cleanOld / ")) {
                            matchedVfs.add(p)
                        }
                    }
                }
                for (p in matchedVfs) {
                    db.delete("virtual_folders", "path = ?", arrayOf(p))
                }
                for (p in matchedVfs) {
                    val nextPath = if (p == cleanOld) cleanNew else cleanNew + p.removePrefix(cleanOld)
                    insertVirtualFolderAncestors(db, nextPath, nowMs)
                    vfUpdated++
                }
            }
            if (updates.isNotEmpty() || vfUpdated > 0) {
                insertVirtualFolderAncestors(db, cleanNew, nowMs)
            }

            db.setTransactionSuccessful()
            return updates.size + vfUpdated
        } finally {
            db.endTransaction()
        }
    }

    fun softDeleteFolder(
        folderName: String?,
        isMoviesBucket: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): FolderDeleteResult {
        val cleanTarget = if (isMoviesBucket) null else com.filome.server.media.MediaFolderIndexer.normalizeFolderPath(folderName)
        if (!isMoviesBucket && cleanTarget == null) return FolderDeleteResult(0)

        val db = writableDatabase
        db.beginTransaction()
        try {
            val mediaIds = mutableListOf<String>()
            val touchedRoots = LinkedHashSet<String>()
            db.rawQuery(
                "SELECT id, root_uri, series_name, series_override FROM media WHERE is_hidden = 0",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0)
                    val rootUri = cursor.getString(1)
                    val seriesCol = if (cursor.isNull(2)) null else cursor.getString(2)
                    val overrideCol = if (cursor.isNull(3)) null else cursor.getString(3)
                    val resolved = resolveEffectiveSeriesPath(seriesCol, overrideCol)

                    val matches = when {
                        isMoviesBucket -> resolved == null
                        resolved == cleanTarget -> true
                        resolved != null && resolved.startsWith("$cleanTarget / ") -> true
                        else -> false
                    }
                    if (matches) {
                        mediaIds.add(id)
                        touchedRoots.add(rootUri)
                    }
                }
            }

            var removedVfs = 0
            if (!isMoviesBucket && cleanTarget != null) {
                val matchedVfs = mutableListOf<String>()
                db.rawQuery("SELECT path FROM virtual_folders", null).use { cursor ->
                    while (cursor.moveToNext()) {
                        val p = cursor.getString(0)
                        if (p == cleanTarget || p.startsWith("$cleanTarget / ")) {
                            matchedVfs.add(p)
                        }
                    }
                }
                for (p in matchedVfs) {
                    removedVfs += db.delete("virtual_folders", "path = ?", arrayOf(p))
                }
            }

            if (mediaIds.isEmpty() && removedVfs == 0) return FolderDeleteResult(0)

            for (chunk in mediaIds.chunked(DELETE_BATCH_SIZE)) {
                val placeholders = chunk.joinToString(",") { "?" }
                val hideValues = ContentValues().apply {
                    put("is_hidden", 1)
                    put("updated_at", nowMs)
                }
                db.update("media", hideValues, "id IN ($placeholders)", chunk.toTypedArray())
                db.delete("watch_progress", "media_id IN ($placeholders)", chunk.toTypedArray())
            }

            val revokedRoots = mutableListOf<String>()
            for (rootUri in touchedRoots) {
                if (countVisibleMediaForRoot(db, rootUri) == 0) {
                    db.delete("media", "root_uri = ?", arrayOf(rootUri))
                    db.delete("saf_roots", "uri = ?", arrayOf(rootUri))
                    revokedRoots.add(rootUri)
                }
            }

            db.setTransactionSuccessful()
            return FolderDeleteResult(
                affectedCount = mediaIds.size + removedVfs,
                revokedRootUris = revokedRoots,
            )
        } finally {
            db.endTransaction()
        }
    }

    private fun resolveEffectiveSeriesPath(seriesCol: String?, overrideCol: String?): String? {
        val raw = when {
            overrideCol != null -> overrideCol.takeIf { it.isNotEmpty() }
            else -> seriesCol?.takeIf { it.isNotEmpty() }
        }
        return com.filome.server.media.MediaFolderIndexer.normalizeFolderPath(raw)
    }

    private fun countVisibleMediaForRoot(db: SQLiteDatabase, rootUri: String): Int {
        db.rawQuery(
            "SELECT COUNT(1) FROM media WHERE root_uri = ? AND is_hidden = 0",
            arrayOf(rootUri),
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    fun unhideMedia(id: String, nowMs: Long = System.currentTimeMillis()) {
        val values = ContentValues().apply {
            put("is_hidden", 0)
            put("updated_at", nowMs)
        }
        writableDatabase.update("media", values, "id = ?", arrayOf(id))
    }

    fun getStreamLookup(id: String): MediaStreamLookup? {
        readableDatabase.rawQuery(
            """
            SELECT id, file_reference, root_uri
            FROM media
            WHERE id = ? AND is_hidden = 0
            LIMIT 1
            """.trimIndent(),
            arrayOf(id),
        ).use { cursor ->
            return if (cursor.moveToFirst()) {
                MediaStreamLookup(
                    id = cursor.getString(0),
                    fileReference = cursor.getString(1),
                    rootUri = cursor.getString(2),
                )
            } else {
                null
            }
        }
    }

    fun updateMediaDurationIfUnset(id: String, durationMs: Long) {
        if (durationMs <= 0L) return
        val values = ContentValues().apply { put("duration", durationMs) }
        writableDatabase.update("media", values, "id = ? AND duration = 0", arrayOf(id))
    }

    private fun readMediaItem(cursor: android.database.Cursor): MediaItem {
        val resolvedSeries = when {
            !cursor.isNull(8) -> cursor.getString(8).takeIf { it.isNotEmpty() }
            !cursor.isNull(7) -> cursor.getString(7)
            else -> null
        }
        return MediaItem(
            id = cursor.getString(0),
            title = cursor.getString(1),
            fileName = cursor.getString(2),
            fileSize = cursor.getLong(3),
            mimeType = cursor.getString(4),
            lastModifiedMs = cursor.getLong(5),
            durationMs = cursor.getLong(6),
            seriesName = resolvedSeries,
            sortOrder = cursor.getInt(9),
        )
    }

    companion object {
        const val KIND_TREE = "tree"
        const val KIND_DOCUMENT = "document"
        private const val MAX_ROOTS_LIMIT = 200
        private const val MAX_MEDIA_LIMIT = 5_000
        private const val MAX_VIRTUAL_FOLDERS_LIMIT = 1_000
        private const val DELETE_BATCH_SIZE = 400
    }
}
