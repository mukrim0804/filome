package com.filome.server.playback

import java.util.UUID

data class WatchProgressRecord(
    val mediaId: String,
    val positionMs: Long,
    val durationMs: Long,
    val completed: Boolean,
    val updatedAt: Long,
)

data class WatchProgressWriteResult(
    val record: WatchProgressRecord,
    val applied: Boolean,
)

data class PlaybackSessionRecord(
    val id: String,
    val mediaId: String,
    val deviceId: String,
    val positionMs: Long,
    val status: String,
    val startedAt: Long,
    val updatedAt: Long,
)

interface PlaybackStore {
    fun getProgress(mediaId: String): WatchProgressRecord?
    fun listProgress(): List<WatchProgressRecord>
    fun upsertProgressLww(
        mediaId: String,
        positionMs: Long,
        durationMs: Long,
        incomingUpdatedAt: Long,
    ): WatchProgressWriteResult

    fun clearProgress(mediaId: String): Boolean
    fun clearAllProgress(): Int

    fun startSession(
        mediaId: String,
        deviceId: String,
        initialPositionMs: Long,
        nowMs: Long,
    ): PlaybackSessionRecord

    fun updateSession(sessionId: String, positionMs: Long, status: String?, nowMs: Long)
    fun closeSession(sessionId: String, finalPositionMs: Long?, nowMs: Long): PlaybackSessionRecord?
    fun closeSessionsForDevice(deviceId: String, nowMs: Long)
    fun countActiveSessions(): Int
}

object WatchProgressRules {
    const val COMPLETION_THRESHOLD_PERCENT = 90L
    val ALLOWED_SESSION_STATUSES = setOf("playing", "paused", "closed")

    fun isCompleted(positionMs: Long, durationMs: Long): Boolean {
        if (durationMs <= 0L || positionMs < 0L) return false
        return positionMs * 100L >= durationMs * COMPLETION_THRESHOLD_PERCENT
    }

    fun shouldApplyLww(existingUpdatedAt: Long?, incomingUpdatedAt: Long): Boolean =
        existingUpdatedAt == null || incomingUpdatedAt >= existingUpdatedAt
}

class InMemoryPlaybackStore : PlaybackStore {
    private val lock = Any()
    private val progressByMediaId = HashMap<String, WatchProgressRecord>()
    private val sessionsById = HashMap<String, PlaybackSessionRecord>()

    override fun getProgress(mediaId: String): WatchProgressRecord? = synchronized(lock) {
        progressByMediaId[mediaId]
    }

    override fun listProgress(): List<WatchProgressRecord> = synchronized(lock) {
        progressByMediaId.values.sortedByDescending { it.updatedAt }
    }

    override fun upsertProgressLww(
        mediaId: String,
        positionMs: Long,
        durationMs: Long,
        incomingUpdatedAt: Long,
    ): WatchProgressWriteResult = synchronized(lock) {
        val existing = progressByMediaId[mediaId]
        if (!WatchProgressRules.shouldApplyLww(existing?.updatedAt, incomingUpdatedAt)) {
            return@synchronized WatchProgressWriteResult(record = existing!!, applied = false)
        }

        val resolvedDuration = if (durationMs > 0L) durationMs else (existing?.durationMs ?: 0L)
        val record = WatchProgressRecord(
            mediaId = mediaId,
            positionMs = positionMs,
            durationMs = resolvedDuration,
            completed = WatchProgressRules.isCompleted(positionMs, resolvedDuration),
            updatedAt = incomingUpdatedAt,
        )
        progressByMediaId[mediaId] = record
        WatchProgressWriteResult(record = record, applied = true)
    }

    override fun clearProgress(mediaId: String): Boolean = synchronized(lock) {
        progressByMediaId.remove(mediaId) != null
    }

    override fun clearAllProgress(): Int = synchronized(lock) {
        val count = progressByMediaId.size
        progressByMediaId.clear()
        count
    }

    override fun startSession(
        mediaId: String,
        deviceId: String,
        initialPositionMs: Long,
        nowMs: Long,
    ): PlaybackSessionRecord = synchronized(lock) {
        val session = PlaybackSessionRecord(
            id = "ses_${UUID.randomUUID().toString().replace("-", "").take(16)}",
            mediaId = mediaId,
            deviceId = deviceId,
            positionMs = initialPositionMs.coerceAtLeast(0L),
            status = "playing",
            startedAt = nowMs,
            updatedAt = nowMs,
        )
        sessionsById[session.id] = session
        session
    }

    override fun updateSession(sessionId: String, positionMs: Long, status: String?, nowMs: Long) {
        synchronized(lock) {
            val existing = sessionsById[sessionId] ?: return
            if (existing.status == "closed") return
            val safeStatus = status?.lowercase()?.takeIf { it in WatchProgressRules.ALLOWED_SESSION_STATUSES }
                ?: existing.status
            sessionsById[sessionId] = existing.copy(
                positionMs = positionMs.coerceAtLeast(0L),
                status = safeStatus,
                updatedAt = nowMs,
            )
        }
    }

    override fun closeSession(
        sessionId: String,
        finalPositionMs: Long?,
        nowMs: Long,
    ): PlaybackSessionRecord? = synchronized(lock) {
        val existing = sessionsById[sessionId] ?: return@synchronized null
        val closed = existing.copy(
            positionMs = (finalPositionMs ?: existing.positionMs).coerceAtLeast(0L),
            status = "closed",
            updatedAt = nowMs,
        )
        sessionsById[sessionId] = closed
        closed
    }

    override fun closeSessionsForDevice(deviceId: String, nowMs: Long) {
        synchronized(lock) {
            for ((id, session) in sessionsById) {
                if (session.deviceId == deviceId && session.status != "closed") {
                    sessionsById[id] = session.copy(status = "closed", updatedAt = nowMs)
                }
            }
        }
    }

    override fun countActiveSessions(): Int = synchronized(lock) {
        sessionsById.values.count { it.status != "closed" }
    }
}
