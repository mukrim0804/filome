package com.filome.server.model

import kotlinx.serialization.Serializable

@Serializable
data class HealthResponse(
    val status: String,
    val service: String,
    val uptimeMs: Long,
)

@Serializable
data class ServerStatusResponse(
    val status: String,
    val running: Boolean,
    val uptimeMs: Long,
    val activeSessions: Int,
    val pairedClients: Int,
)

@Serializable
data class ServerCapabilities(
    val directPlay: Boolean = true,
    val httpRange: Boolean = true,
    val subtitlesWebVtt: Boolean = true,
    val transcoding: Boolean = false,
)

@Serializable
data class ServerInfoResponse(
    val name: String,
    val version: String,
    val protocolVersion: Int,
    val deviceName: String,
    val platform: String,
    val authRequired: Boolean = false,
    val capabilities: ServerCapabilities = ServerCapabilities(),
)

@Serializable
data class ApiErrorResponse(
    val error: String,
    val message: String,
)
