package com.filome.server.api

import com.filome.server.ServerConfig
import com.filome.server.auth.AuthManager
import com.filome.server.auth.ClaimPairResult
import com.filome.server.auth.DeviceRecord
import com.filome.server.auth.QrSvgRenderer
import com.filome.server.media.MediaIdValidator
import com.filome.server.model.ClaimPairRequestBody
import com.filome.server.model.ClaimPairStatusResponse
import com.filome.server.model.CreatePairRequestBody
import com.filome.server.model.DeviceInfoResponse
import com.filome.server.model.PairDeviceRequest
import com.filome.server.model.PairRequestCreatedResponse
import com.filome.server.model.PairedClientsResponse
import com.filome.server.model.PairedDeviceSummary
import com.filome.server.playback.PlaybackStore
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.withCharset
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route

internal fun Route.registerDeviceRoutes(
    config: ServerConfig,
    authManager: AuthManager,
    playbackStore: PlaybackStore,
) {
    route("/device") {
        get("/info") {
            val cookieToken = call.request.cookies[AuthManager.SESSION_COOKIE_NAME]
            val device = authManager.authenticateSessionCookie(cookieToken)
            call.respond(
                DeviceInfoResponse(
                    authenticated = device != null || !config.requireAuth,
                    authRequired = config.requireAuth,
                    deviceId = device?.id,
                    deviceName = device?.deviceName,
                    deviceType = device?.deviceType,
                ),
            )
        }

        // Pair via 6-digit PIN shown on the Android host phone
        post("/pair") {
            val request = runCatching { call.receive<PairDeviceRequest>() }.getOrNull()
            if (request == null || request.pairingToken.isBlank() || request.deviceName.isBlank()) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_pair_request",
                    message = "6-digit PIN and deviceName are required",
                )
                return@post
            }

            val result = authManager.pair(
                pairingToken = request.pairingToken,
                deviceName = request.deviceName,
                deviceType = request.deviceType,
            )
            if (result == null) {
                call.respondApiError(
                    status = HttpStatusCode.Unauthorized,
                    error = "invalid_pairing_token",
                    message = "PIN is invalid, expired, or already used. Generate a new PIN on your phone.",
                )
                return@post
            }

            call.appendSessionCookie(result.sessionToken)
            call.respond(result.device.toSummary())
        }

        // Reverse QR pairing: laptop creates pending request and displays QR for the phone to scan
        post("/pair-request") {
            val request = runCatching { call.receive<CreatePairRequestBody>() }.getOrNull()
            val name = request?.deviceName?.takeIf { it.isNotBlank() } ?: "Browser"
            val type = request?.deviceType ?: "web"
            val created = authManager.createReversePairRequest(name, type)
            call.respond(
                PairRequestCreatedResponse(
                    requestId = created.requestId,
                    claimSecret = created.claimSecret,
                    qrPayload = created.qrPayload,
                    qrSvgUrl = "/api/device/pair-request/${created.requestId}/qr.svg",
                    expiresAtMs = created.expiresAtMs,
                ),
            )
        }

        get("/pair-request/{id}/qr.svg") {
            val id = call.parameters["id"].orEmpty()
            if (!MediaIdValidator.isValid(id)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_request_id",
                    message = "Invalid pair request identifier",
                )
                return@get
            }
            val payload = authManager.getQrPayloadForRequest(id)
            if (payload == null) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "pair_request_not_found",
                    message = "Pair request expired or not found",
                )
                return@get
            }
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respondText(
                text = QrSvgRenderer.renderSvg(payload),
                contentType = ContentType.Image.SVG.withCharset(Charsets.UTF_8),
                status = HttpStatusCode.OK,
            )
        }

        post("/pair-request/{id}/claim") {
            val id = call.parameters["id"].orEmpty()
            if (!MediaIdValidator.isValid(id)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_request_id",
                    message = "Invalid pair request identifier",
                )
                return@post
            }
            val body = runCatching { call.receive<ClaimPairRequestBody>() }.getOrNull()
            if (body == null || body.claimSecret.isBlank()) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_claim_request",
                    message = "claimSecret is required",
                )
                return@post
            }

            when (val res = authManager.claimReversePairRequest(id, body.claimSecret)) {
                ClaimPairResult.Pending -> {
                    call.respond(
                        HttpStatusCode.Accepted,
                        ClaimPairStatusResponse(status = "pending"),
                    )
                }

                ClaimPairResult.RejectedOrExpired -> {
                    call.respondApiError(
                        status = HttpStatusCode.Unauthorized,
                        error = "pair_request_expired",
                        message = "Pairing request expired, rejected, or invalid secret",
                    )
                }

                is ClaimPairResult.Approved -> {
                    call.appendSessionCookie(res.pairResult.sessionToken)
                    call.respond(
                        HttpStatusCode.OK,
                        ClaimPairStatusResponse(
                            status = "approved",
                            device = res.pairResult.device.toSummary(),
                        ),
                    )
                }
            }
        }

        get("/clients") {
            call.requireAuthenticatedCaller(config, authManager) ?: return@get
            val clients = authManager.listDevices().map { it.toSummary() }
            call.respond(PairedClientsResponse(clients = clients, total = clients.size))
        }

        delete("/clients/{id}") {
            call.requireAuthenticatedCaller(config, authManager) ?: return@delete
            val id = call.parameters["id"].orEmpty()
            if (!MediaIdValidator.isValid(id)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_device_id",
                    message = "Invalid device identifier",
                )
                return@delete
            }

            playbackStore.closeSessionsForDevice(id, System.currentTimeMillis())
            val revoked = authManager.revokeDevice(id)
            if (!revoked) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "device_not_found",
                    message = "Paired device not found",
                )
                return@delete
            }

            call.respond(mapOf("status" to "revoked", "deviceId" to id))
        }
    }
}

private fun io.ktor.server.application.ApplicationCall.appendSessionCookie(sessionToken: String) {
    response.cookies.append(
        name = AuthManager.SESSION_COOKIE_NAME,
        value = sessionToken,
        maxAge = AuthManager.SESSION_MAX_AGE_SECONDS.toLong(),
        path = "/",
        httpOnly = true,
        extensions = mapOf("SameSite" to "Lax"),
    )
}

private fun DeviceRecord.toSummary(): PairedDeviceSummary =
    PairedDeviceSummary(
        id = id,
        deviceName = deviceName,
        deviceType = deviceType,
        pairedAt = pairedAt,
        lastSeen = lastSeen,
    )
