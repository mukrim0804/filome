package com.filome.server.api

import com.filome.server.ServerConfig
import com.filome.server.auth.AuthManager
import com.filome.server.media.MediaIdValidator
import com.filome.server.media.MediaRepository
import com.filome.server.model.CloseSessionRequest
import com.filome.server.model.PlaybackSessionResponse
import com.filome.server.model.ResetHistoryResponse
import com.filome.server.model.StartSessionRequest
import com.filome.server.model.UpdateWatchProgressRequest
import com.filome.server.model.WatchProgressListResponse
import com.filome.server.model.WatchProgressResponse
import com.filome.server.playback.PlaybackSessionRecord
import com.filome.server.playback.PlaybackStore
import com.filome.server.playback.WatchProgressRecord
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route

internal fun Route.registerPlaybackRoutes(
    config: ServerConfig,
    authManager: AuthManager,
    mediaRepository: MediaRepository,
    playbackStore: PlaybackStore,
) {
    route("/playback") {
        post("/session") {
            val caller = call.requireAuthenticatedCaller(config, authManager) ?: return@post
            val request = runCatching { call.receive<StartSessionRequest>() }.getOrNull()
            if (request == null || !MediaIdValidator.isValid(request.mediaId) || request.positionMs < 0L) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_session_request",
                    message = "Valid mediaId and non-negative positionMs are required",
                )
                return@post
            }

            if (mediaRepository.getMedia(request.mediaId) == null) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "media_not_found",
                    message = "Media item not found",
                )
                return@post
            }

            val session = playbackStore.startSession(
                mediaId = request.mediaId,
                deviceId = caller.deviceIdOrDefault,
                initialPositionMs = request.positionMs,
                nowMs = System.currentTimeMillis(),
            )
            call.respond(session.toResponse())
        }

        post("/session/{id}/close") {
            call.requireAuthenticatedCaller(config, authManager) ?: return@post
            val sessionId = call.parameters["id"].orEmpty()
            if (!MediaIdValidator.isValid(sessionId)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_session_id",
                    message = "Invalid session identifier",
                )
                return@post
            }

            val body = runCatching { call.receive<CloseSessionRequest>() }.getOrNull()
            if (body?.positionMs != null && body.positionMs < 0L) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_progress",
                    message = "positionMs must be non-negative",
                )
                return@post
            }

            val now = System.currentTimeMillis()
            val closed = playbackStore.closeSession(sessionId, body?.positionMs, now)
            if (closed == null) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "session_not_found",
                    message = "Playback session not found",
                )
                return@post
            }

            if (body?.positionMs != null) {
                val effectiveUpdatedAt = body.updatedAt?.coerceAtMost(now) ?: now
                playbackStore.upsertProgressLww(
                    mediaId = closed.mediaId,
                    positionMs = body.positionMs,
                    durationMs = body.durationMs ?: 0L,
                    incomingUpdatedAt = effectiveUpdatedAt,
                )
            }

            call.respond(closed.toResponse())
        }

        get("/progress") {
            call.requireAuthenticatedCaller(config, authManager) ?: return@get
            val items = playbackStore.listProgress().map { it.toResponse(applied = true) }
            call.respond(WatchProgressListResponse(items = items, total = items.size))
        }

        delete("/progress") {
            call.requireAuthenticatedCaller(config, authManager) ?: return@delete
            val cleared = playbackStore.clearAllProgress()
            call.respond(ResetHistoryResponse(clearedCount = cleared))
        }

        delete("/progress/{mediaId}") {
            call.requireAuthenticatedCaller(config, authManager) ?: return@delete
            val mediaId = call.parameters["mediaId"].orEmpty()
            if (!MediaIdValidator.isValid(mediaId)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_media_id",
                    message = "Invalid media identifier",
                )
                return@delete
            }
            val cleared = if (playbackStore.clearProgress(mediaId)) 1 else 0
            call.respond(ResetHistoryResponse(clearedCount = cleared))
        }

        get("/progress/{mediaId}") {
            call.requireAuthenticatedCaller(config, authManager) ?: return@get
            val mediaId = call.parameters["mediaId"].orEmpty()
            if (!MediaIdValidator.isValid(mediaId)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_media_id",
                    message = "Invalid media identifier",
                )
                return@get
            }

            val media = mediaRepository.getMedia(mediaId)
            if (media == null) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "media_not_found",
                    message = "Media item not found",
                )
                return@get
            }

            val progress = playbackStore.getProgress(mediaId)
            if (progress != null) {
                call.respond(progress.toResponse(applied = true))
            } else {
                call.respond(
                    WatchProgressResponse(
                        mediaId = mediaId,
                        positionMs = 0L,
                        durationMs = media.durationMs,
                        completed = false,
                        updatedAt = 0L,
                        applied = true,
                    ),
                )
            }
        }

        put("/progress/{mediaId}") {
            call.requireAuthenticatedCaller(config, authManager) ?: return@put
            val mediaId = call.parameters["mediaId"].orEmpty()
            if (!MediaIdValidator.isValid(mediaId)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_media_id",
                    message = "Invalid media identifier",
                )
                return@put
            }

            if (mediaRepository.getMedia(mediaId) == null) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "media_not_found",
                    message = "Media item not found",
                )
                return@put
            }

            val request = runCatching { call.receive<UpdateWatchProgressRequest>() }.getOrNull()
            if (request == null || request.positionMs < 0L || request.durationMs < 0L) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_progress",
                    message = "positionMs and durationMs must be non-negative",
                )
                return@put
            }

            val now = System.currentTimeMillis()
            val effectiveUpdatedAt = request.updatedAt?.coerceAtMost(now) ?: now
            val writeResult = playbackStore.upsertProgressLww(
                mediaId = mediaId,
                positionMs = request.positionMs,
                durationMs = request.durationMs,
                incomingUpdatedAt = effectiveUpdatedAt,
            )

            if (request.sessionId != null && MediaIdValidator.isValid(request.sessionId)) {
                playbackStore.updateSession(
                    sessionId = request.sessionId,
                    positionMs = writeResult.record.positionMs,
                    status = request.status,
                    nowMs = now,
                )
            }

            call.respond(writeResult.record.toResponse(applied = writeResult.applied))
        }
    }
}

private fun WatchProgressRecord.toResponse(applied: Boolean): WatchProgressResponse =
    WatchProgressResponse(
        mediaId = mediaId,
        positionMs = positionMs,
        durationMs = durationMs,
        completed = completed,
        updatedAt = updatedAt,
        applied = applied,
    )

private fun PlaybackSessionRecord.toResponse(): PlaybackSessionResponse =
    PlaybackSessionResponse(
        id = id,
        mediaId = mediaId,
        deviceId = deviceId,
        positionMs = positionMs,
        status = status,
        startedAt = startedAt,
        updatedAt = updatedAt,
    )
