package com.filome.server.model

import kotlinx.serialization.Serializable

@Serializable
data class DeviceInfoResponse(
    val authenticated: Boolean,
    val authRequired: Boolean,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val deviceType: String? = null,
)

@Serializable
data class PairDeviceRequest(
    val pairingToken: String,
    val deviceName: String,
    val deviceType: String = "web",
)

@Serializable
data class CreatePairRequestBody(
    val deviceName: String,
    val deviceType: String = "web",
)

@Serializable
data class PairRequestCreatedResponse(
    val requestId: String,
    val claimSecret: String,
    val qrPayload: String,
    val qrSvgUrl: String,
    val expiresAtMs: Long,
)

@Serializable
data class ClaimPairRequestBody(
    val claimSecret: String,
)

@Serializable
data class ClaimPairStatusResponse(
    val status: String,
    val device: PairedDeviceSummary? = null,
)

@Serializable
data class PairedDeviceSummary(
    val id: String,
    val deviceName: String,
    val deviceType: String,
    val pairedAt: Long,
    val lastSeen: Long,
)

@Serializable
data class PairedClientsResponse(
    val clients: List<PairedDeviceSummary>,
    val total: Int,
)

@Serializable
data class StartSessionRequest(
    val mediaId: String,
    val positionMs: Long = 0L,
)

@Serializable
data class PlaybackSessionResponse(
    val id: String,
    val mediaId: String,
    val deviceId: String,
    val positionMs: Long,
    val status: String,
    val startedAt: Long,
    val updatedAt: Long,
)

@Serializable
data class UpdateWatchProgressRequest(
    val positionMs: Long,
    val durationMs: Long = 0L,
    val updatedAt: Long? = null,
    val sessionId: String? = null,
    val status: String? = null,
)

@Serializable
data class WatchProgressResponse(
    val mediaId: String,
    val positionMs: Long,
    val durationMs: Long,
    val completed: Boolean,
    val updatedAt: Long,
    val applied: Boolean = true,
)

@Serializable
data class WatchProgressListResponse(
    val items: List<WatchProgressResponse>,
    val total: Int,
)

@Serializable
data class CloseSessionRequest(
    val positionMs: Long? = null,
    val durationMs: Long? = null,
    val updatedAt: Long? = null,
)

@Serializable
data class ResetHistoryResponse(
    val clearedCount: Int,
)
