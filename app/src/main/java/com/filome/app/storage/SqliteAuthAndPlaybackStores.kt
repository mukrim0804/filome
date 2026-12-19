package com.filome.app.storage

import android.content.ContentValues
import com.filome.server.auth.DeviceRecord
import com.filome.server.auth.DeviceStore
import com.filome.server.playback.PlaybackSessionRecord
import com.filome.server.playback.PlaybackStore
import com.filome.server.playback.WatchProgressRecord
import com.filome.server.playback.WatchProgressRules
import com.filome.server.playback.WatchProgressWriteResult
import java.util.UUID

class SqliteDeviceStore(
    private val dbHelper: FilomeDatabaseHelper,
) : DeviceStore {

    override fun insertDevice(device: DeviceRecord) {
        val values = ContentValues().apply {
            put("id", device.id)
            put("device_name", device.deviceName)
            put("device_type", device.deviceType)
            put("auth_token_hash", device.authTokenHash)
            put("paired_at", device.pairedAt)
            put("last_seen", device.lastSeen)
        }
        dbHelper.writableDatabase.insertOrThrow("devices", null, values)
    }

    override fun findById(id: String): DeviceRecord? {
        dbHelper.readableDatabase.rawQuery(
            """
            SELECT id, device_name, device_type, auth_token_hash, paired_at, last_seen
            FROM devices
            WHERE id = ?
            LIMIT 1
            """.trimIndent(),
            arrayOf(id),
        ).use { cursor ->
            return if (cursor.moveToFirst()) readDevice(cursor) else null
        }
    }

    override fun findByTokenHash(tokenHash: String): DeviceRecord? {
        dbHelper.readableDatabase.rawQuery(
            """
            SELECT id, device_name, device_type, auth_token_hash, paired_at, last_seen
            FROM devices
            WHERE auth_token_hash = ?
            LIMIT 1
            """.trimIndent(),
            arrayOf(tokenHash),
        ).use { cursor ->
            return if (cursor.moveToFirst()) readDevice(cursor) else null
        }
    }

    override fun touchLastSeen(id: String, lastSeenMs: Long) {
        val values = ContentValues().apply {
            put("last_seen", lastSeenMs)
        }
        dbHelper.writableDatabase.update("devices", values, "id = ?", arrayOf(id))
    }

    override fun listDevices(): List<DeviceRecord> {
        val result = mutableListOf<DeviceRecord>()
        dbHelper.readableDatabase.rawQuery(
            """
            SELECT id, device_name, device_type, auth_token_hash, paired_at, last_seen
            FROM devices
            ORDER BY paired_at DESC
            LIMIT 200
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(readDevice(cursor))
            }
        }
        return result
    }

    override fun deleteDevice(id: String): Boolean {
        val deleted = dbHelper.writableDatabase.delete("devices", "id = ?", arrayOf(id))
        return deleted > 0
    }

    override fun countDevices(): Int {
        dbHelper.readableDatabase.rawQuery("SELECT COUNT(1) FROM devices", null).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    private fun readDevice(cursor: android.database.Cursor): DeviceRecord =
        DeviceRecord(
            id = cursor.getString(0),
            deviceName = cursor.getString(1),
            deviceType = cursor.getString(2),
            authTokenHash = cursor.getString(3),
            pairedAt = cursor.getLong(4),
            lastSeen = cursor.getLong(5),
        )
}

class SqlitePlaybackStore(
    private val dbHelper: FilomeDatabaseHelper,
    private val onProgressChanged: () -> Unit = {},
) : PlaybackStore {

    override fun getProgress(mediaId: String): WatchProgressRecord? {
        dbHelper.readableDatabase.rawQuery(
            """
            SELECT media_id, position, duration, completed, updated_at
            FROM watch_progress
            WHERE media_id = ?
            LIMIT 1
            """.trimIndent(),
            arrayOf(mediaId),
        ).use { cursor ->
            return if (cursor.moveToFirst()) readProgress(cursor) else null
        }
    }

    override fun listProgress(): List<WatchProgressRecord> {
        val result = mutableListOf<WatchProgressRecord>()
        dbHelper.readableDatabase.rawQuery(
            """
            SELECT media_id, position, duration, completed, updated_at
            FROM watch_progress
            ORDER BY updated_at DESC
            LIMIT 500
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(readProgress(cursor))
            }
        }
        return result
    }

    override fun upsertProgressLww(
        mediaId: String,
        positionMs: Long,
        durationMs: Long,
        incomingUpdatedAt: Long,
    ): WatchProgressWriteResult {
        val db = dbHelper.writableDatabase
        var applied = false
        db.beginTransaction()
        try {
            val existing = db.rawQuery(
                """
                SELECT media_id, position, duration, completed, updated_at
                FROM watch_progress
                WHERE media_id = ?
                LIMIT 1
                """.trimIndent(),
                arrayOf(mediaId),
            ).use { cursor ->
                if (cursor.moveToFirst()) readProgress(cursor) else null
            }

            val hostNow = System.currentTimeMillis()
            val effectiveExistingUpdatedAt = existing?.updatedAt?.coerceAtMost(hostNow)
            if (!WatchProgressRules.shouldApplyLww(effectiveExistingUpdatedAt, incomingUpdatedAt)) {
                db.setTransactionSuccessful()
                return WatchProgressWriteResult(record = existing!!, applied = false)
            }

            val resolvedDuration = if (durationMs > 0L) durationMs else (existing?.durationMs ?: 0L)
            val completed = WatchProgressRules.isCompleted(positionMs, resolvedDuration)

            val values = ContentValues().apply {
                put("position", positionMs)
                put("duration", resolvedDuration)
                put("completed", if (completed) 1 else 0)
                put("updated_at", incomingUpdatedAt)
            }

            val updatedRows = db.update("watch_progress", values, "media_id = ?", arrayOf(mediaId))
            if (updatedRows == 0) {
                values.put("id", "wp_$mediaId")
                values.put("media_id", mediaId)
                db.insertOrThrow("watch_progress", null, values)
            }

            // Backfill media.duration once the client reports the true playback duration.
            if (resolvedDuration > 0L) {
                val durValues = ContentValues().apply { put("duration", resolvedDuration) }
                db.update("media", durValues, "id = ? AND duration = 0", arrayOf(mediaId))
            }

            db.setTransactionSuccessful()
            applied = true
            val saved = WatchProgressRecord(
                mediaId = mediaId,
                positionMs = positionMs,
                durationMs = resolvedDuration,
                completed = completed,
                updatedAt = incomingUpdatedAt,
            )
            return WatchProgressWriteResult(record = saved, applied = true)
        } finally {
            db.endTransaction()
            if (applied) {
                onProgressChanged()
            }
        }
    }

    override fun clearProgress(mediaId: String): Boolean {
        val deleted = dbHelper.writableDatabase.delete("watch_progress", "media_id = ?", arrayOf(mediaId))
        if (deleted > 0) {
            onProgressChanged()
        }
        return deleted > 0
    }

    override fun clearAllProgress(): Int {
        val deleted = dbHelper.writableDatabase.delete("watch_progress", null, null)
        if (deleted > 0) {
            onProgressChanged()
        }
        return deleted
    }

    override fun startSession(
        mediaId: String,
        deviceId: String,
        initialPositionMs: Long,
        nowMs: Long,
    ): PlaybackSessionRecord {
        val session = PlaybackSessionRecord(
            id = "ses_${UUID.randomUUID().toString().replace("-", "").take(16)}",
            mediaId = mediaId,
            deviceId = deviceId,
            positionMs = initialPositionMs.coerceAtLeast(0L),
            status = "playing",
            startedAt = nowMs,
            updatedAt = nowMs,
        )
        val values = ContentValues().apply {
            put("id", session.id)
            put("media_id", session.mediaId)
            put("device_id", session.deviceId)
            put("position", session.positionMs)
            put("status", session.status)
            put("started_at", session.startedAt)
            put("updated_at", session.updatedAt)
        }
        dbHelper.writableDatabase.insertOrThrow("playback_sessions", null, values)
        return session
    }

    override fun updateSession(sessionId: String, positionMs: Long, status: String?, nowMs: Long) {
        val values = ContentValues().apply {
            put("position", positionMs.coerceAtLeast(0L))
            put("updated_at", nowMs)
            val safeStatus = status?.lowercase()?.takeIf { it in WatchProgressRules.ALLOWED_SESSION_STATUSES }
            if (safeStatus != null) {
                put("status", safeStatus)
            }
        }
        dbHelper.writableDatabase.update(
            "playback_sessions",
            values,
            "id = ? AND status != 'closed'",
            arrayOf(sessionId),
        )
    }

    override fun closeSession(
        sessionId: String,
        finalPositionMs: Long?,
        nowMs: Long,
    ): PlaybackSessionRecord? {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            val existing = db.rawQuery(
                """
                SELECT id, media_id, device_id, position, status, started_at, updated_at
                FROM playback_sessions
                WHERE id = ?
                LIMIT 1
                """.trimIndent(),
                arrayOf(sessionId),
            ).use { cursor ->
                if (cursor.moveToFirst()) readSession(cursor) else null
            } ?: return null

            val resolvedPosition = (finalPositionMs ?: existing.positionMs).coerceAtLeast(0L)
            val values = ContentValues().apply {
                put("position", resolvedPosition)
                put("status", "closed")
                put("updated_at", nowMs)
            }
            db.update("playback_sessions", values, "id = ?", arrayOf(sessionId))
            db.setTransactionSuccessful()
            return existing.copy(
                positionMs = resolvedPosition,
                status = "closed",
                updatedAt = nowMs,
            )
        } finally {
            db.endTransaction()
        }
    }

    override fun closeSessionsForDevice(deviceId: String, nowMs: Long) {
        val values = ContentValues().apply {
            put("status", "closed")
            put("updated_at", nowMs)
        }
        dbHelper.writableDatabase.update(
            "playback_sessions",
            values,
            "device_id = ? AND status != 'closed'",
            arrayOf(deviceId),
        )
    }

    override fun countActiveSessions(): Int {
        dbHelper.readableDatabase.rawQuery(
            "SELECT COUNT(1) FROM playback_sessions WHERE status != 'closed'",
            null,
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    private fun readProgress(cursor: android.database.Cursor): WatchProgressRecord =
        WatchProgressRecord(
            mediaId = cursor.getString(0),
            positionMs = cursor.getLong(1),
            durationMs = cursor.getLong(2),
            completed = cursor.getInt(3) == 1,
            updatedAt = cursor.getLong(4),
        )

    private fun readSession(cursor: android.database.Cursor): PlaybackSessionRecord =
        PlaybackSessionRecord(
            id = cursor.getString(0),
            mediaId = cursor.getString(1),
            deviceId = cursor.getString(2),
            positionMs = cursor.getLong(3),
            status = cursor.getString(4),
            startedAt = cursor.getLong(5),
            updatedAt = cursor.getLong(6),
        )
}
