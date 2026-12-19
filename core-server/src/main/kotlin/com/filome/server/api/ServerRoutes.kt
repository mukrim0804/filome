package com.filome.server.api

import com.filome.server.ServerConfig
import com.filome.server.ServerRuntimeState
import com.filome.server.auth.AuthManager
import com.filome.server.media.EmptyMediaRepository
import com.filome.server.media.MediaRepository
import com.filome.server.playback.InMemoryPlaybackStore
import com.filome.server.playback.PlaybackStore
import com.filome.server.subtitle.EmptySubtitleRepository
import com.filome.server.subtitle.SubtitleRepository
import com.filome.server.model.ApiErrorResponse
import com.filome.server.model.HealthResponse
import com.filome.server.model.ServerInfoResponse
import com.filome.server.model.ServerStatusResponse
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.plugins.autohead.AutoHeadResponse
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.util.AttributeKey
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

internal val CustomApiErrorHandledKey = AttributeKey<Boolean>("FilomeCustomApiErrorHandled")

internal suspend fun ApplicationCall.respondApiError(
    status: HttpStatusCode,
    error: String,
    message: String,
) {
    attributes.put(CustomApiErrorHandledKey, true)
    respond(status, ApiErrorResponse(error = error, message = message))
}

fun Application.configureFilomeServer(
    config: ServerConfig,
    runtimeState: ServerRuntimeState = ServerRuntimeState(),
    mediaRepository: MediaRepository = EmptyMediaRepository,
    authManager: AuthManager = AuthManager(),
    playbackStore: PlaybackStore = InMemoryPlaybackStore(),
    subtitleRepository: SubtitleRepository = EmptySubtitleRepository,
) {
    install(AutoHeadResponse)
    install(CallLogging)
    install(ContentNegotiation) {
        json(
            Json {
                prettyPrint = false
                ignoreUnknownKeys = true
                encodeDefaults = true
            },
        )
    }
    install(StatusPages) {
        status(HttpStatusCode.NotFound) { call, status ->
            if (!call.attributes.contains(CustomApiErrorHandledKey)) {
                call.respond(
                    status,
                    ApiErrorResponse(
                        error = "not_found",
                        message = "Endpoint not found",
                    ),
                )
            }
        }
        exception<Throwable> { call, cause ->
            if (cause is CancellationException) throw cause
            if (call.response.isCommitted) return@exception
            call.respond(
                HttpStatusCode.InternalServerError,
                ApiErrorResponse(
                    error = "internal_error",
                    message = cause.message ?: "Unexpected server error",
                ),
            )
        }
    }

    routing {
        registerWebClientRoutes(config)

        get("/health") {
            call.respond(
                HealthResponse(
                    status = "ok",
                    service = "filome",
                    uptimeMs = runtimeState.uptimeMs(),
                ),
            )
        }

        route("/api") {
            route("/server") {
                get("/status") {
                    call.requireAuthenticatedCaller(config, authManager) ?: return@get
                    call.respond(
                        ServerStatusResponse(
                            status = "online",
                            running = true,
                            uptimeMs = runtimeState.uptimeMs(),
                            activeSessions = runtimeState.activeSessionsCount(),
                            pairedClients = runtimeState.pairedClientsCount(),
                        ),
                    )
                }

                get("/info") {
                    call.respond(
                        ServerInfoResponse(
                            name = "FILOME",
                            version = config.appVersion,
                            protocolVersion = config.protocolVersion,
                            deviceName = config.deviceName,
                            platform = config.platform,
                            authRequired = config.requireAuth,
                        ),
                    )
                }
            }
            registerDeviceRoutes(config, authManager, playbackStore)
            registerMediaRoutes(config, authManager, mediaRepository, subtitleRepository)
            registerPlaybackRoutes(config, authManager, mediaRepository, playbackStore)
        }
    }
}
