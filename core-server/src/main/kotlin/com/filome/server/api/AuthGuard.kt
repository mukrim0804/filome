package com.filome.server.api

import com.filome.server.ServerConfig
import com.filome.server.auth.AuthManager
import com.filome.server.auth.DeviceRecord
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall

internal sealed interface AuthenticatedCaller {
    data object Anonymous : AuthenticatedCaller
    data class Paired(val device: DeviceRecord) : AuthenticatedCaller

    val deviceIdOrDefault: String
        get() = when (this) {
            is Paired -> device.id
            Anonymous -> "local-anonymous"
        }
}

internal suspend fun ApplicationCall.requireAuthenticatedCaller(
    config: ServerConfig,
    authManager: AuthManager,
    allowStreamTicketForMediaId: String? = null,
): AuthenticatedCaller? {
    val cookieToken = request.cookies[AuthManager.SESSION_COOKIE_NAME]
    val cookieDevice = authManager.authenticateSessionCookie(cookieToken)
    if (cookieDevice != null) {
        return AuthenticatedCaller.Paired(cookieDevice)
    }

    if (allowStreamTicketForMediaId != null) {
        val ticket = request.queryParameters["ticket"]
        val ticketDevice = authManager.authenticateStreamTicket(ticket, allowStreamTicketForMediaId)
        if (ticketDevice != null) {
            return AuthenticatedCaller.Paired(ticketDevice)
        }
    }

    if (!config.requireAuth) {
        return AuthenticatedCaller.Anonymous
    }

    respondApiError(
        status = HttpStatusCode.Unauthorized,
        error = "unauthorized",
        message = "Device authentication required. Pair via QR code first.",
    )
    return null
}
