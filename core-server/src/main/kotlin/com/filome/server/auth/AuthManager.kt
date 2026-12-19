package com.filome.server.auth

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class DeviceRecord(
    val id: String,
    val deviceName: String,
    val deviceType: String,
    val authTokenHash: String,
    val pairedAt: Long,
    val lastSeen: Long,
)

interface DeviceStore {
    fun insertDevice(device: DeviceRecord)
    fun findById(id: String): DeviceRecord?
    fun findByTokenHash(tokenHash: String): DeviceRecord?
    fun touchLastSeen(id: String, lastSeenMs: Long)
    fun listDevices(): List<DeviceRecord>
    fun deleteDevice(id: String): Boolean
    fun countDevices(): Int
}

class InMemoryDeviceStore : DeviceStore {
    private val byId = ConcurrentHashMap<String, DeviceRecord>()
    private val idByHash = ConcurrentHashMap<String, String>()

    override fun insertDevice(device: DeviceRecord) {
        byId[device.id] = device
        idByHash[device.authTokenHash] = device.id
    }

    override fun findById(id: String): DeviceRecord? = byId[id]

    override fun findByTokenHash(tokenHash: String): DeviceRecord? {
        val id = idByHash[tokenHash] ?: return null
        return byId[id]
    }

    override fun touchLastSeen(id: String, lastSeenMs: Long) {
        byId.computeIfPresent(id) { _, existing -> existing.copy(lastSeen = lastSeenMs) }
    }

    override fun listDevices(): List<DeviceRecord> =
        byId.values.sortedByDescending { it.pairedAt }

    override fun deleteDevice(id: String): Boolean {
        val removed = byId.remove(id) ?: return false
        idByHash.remove(removed.authTokenHash)
        return true
    }

    override fun countDevices(): Int = byId.size
}

data class PairingChallenge(
    val token: String,
    val expiresAtMs: Long,
)

data class PairResult(
    val device: DeviceRecord,
    val sessionToken: String,
)

data class PendingPairRequest(
    val requestId: String,
    val deviceName: String,
    val deviceType: String,
    val createdAtMs: Long,
    val expiresAtMs: Long,
)

data class CreatedPairRequest(
    val requestId: String,
    val claimSecret: String,
    val qrPayload: String,
    val expiresAtMs: Long,
)

sealed interface ClaimPairResult {
    data object Pending : ClaimPairResult
    data object RejectedOrExpired : ClaimPairResult
    data class Approved(val pairResult: PairResult) : ClaimPairResult
}

object QrSvgRenderer {
    fun renderSvg(content: String, quietZone: Int = 2): String {
        val hints = mapOf(EncodeHintType.MARGIN to 0)
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
        val w = matrix.width
        val h = matrix.height
        val totalW = w + quietZone * 2
        val totalH = h + quietZone * 2

        val path = StringBuilder()
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (matrix.get(x, y)) {
                    path.append('M').append(x + quietZone).append(',').append(y + quietZone)
                        .append("h1v1h-1z")
                }
            }
        }
        return """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 $totalW $totalH" shape-rendering="crispEdges"><rect width="$totalW" height="$totalH" fill="#ffffff"/><path fill="#0b0d12" d="$path"/></svg>"""
    }
}

class AuthManager(
    val deviceStore: DeviceStore = InMemoryDeviceStore(),
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val pairingTtlMs: Long = DEFAULT_PAIRING_TTL_MS,
    private val pairRequestTtlMs: Long = DEFAULT_PAIR_REQUEST_TTL_MS,
    private val ticketTtlMs: Long = DEFAULT_TICKET_TTL_MS,
    private val onStateChanged: () -> Unit = {},
) {
    private data class StreamTicketRecord(
        val deviceId: String,
        val mediaId: String,
        val expiresAtMs: Long,
    )

    private data class InternalPairRequest(
        val requestId: String,
        val claimSecretHash: String,
        val deviceName: String,
        val deviceType: String,
        val createdAtMs: Long,
        val expiresAtMs: Long,
        val state: String, // "pending" | "approved" | "rejected"
    )

    private val secureRandom = SecureRandom()
    private val challengeLock = Any()
    private var activeChallenge: PairingChallenge? = null
    private var failedPinAttempts: Int = 0
    private val pairRequests = ConcurrentHashMap<String, InternalPairRequest>()
    private val streamTickets = ConcurrentHashMap<String, StreamTicketRecord>()

    fun issuePairingChallenge(): PairingChallenge {
        val challenge = synchronized(challengeLock) {
            val now = clockMs()
            val pin = randomSixDigitPin()
            val created = PairingChallenge(token = pin, expiresAtMs = now + pairingTtlMs)
            activeChallenge = created
            failedPinAttempts = 0
            created
        }
        onStateChanged()
        return challenge
    }

    fun currentPairingChallenge(): PairingChallenge? = synchronized(challengeLock) {
        val current = activeChallenge ?: return null
        if (clockMs() >= current.expiresAtMs) {
            activeChallenge = null
            failedPinAttempts = 0
            null
        } else {
            current
        }
    }

    fun pair(
        pairingToken: String,
        deviceName: String,
        deviceType: String,
    ): PairResult? {
        // Accept formatted PIN input such as "482 915" or "482-915"
        val normalizedPin = pairingToken.filter { !it.isWhitespace() && it != '-' }
        if (normalizedPin.isEmpty()) return null

        val consumed = synchronized(challengeLock) {
            val current = activeChallenge ?: return@synchronized false
            val now = clockMs()
            if (now >= current.expiresAtMs) {
                activeChallenge = null
                failedPinAttempts = 0
                return@synchronized false
            }
            val matches = MessageDigest.isEqual(
                current.token.toByteArray(Charsets.UTF_8),
                normalizedPin.toByteArray(Charsets.UTF_8),
            )
            if (matches) {
                activeChallenge = null
                failedPinAttempts = 0
                true
            } else {
                failedPinAttempts++
                if (failedPinAttempts >= MAX_PIN_ATTEMPTS) {
                    activeChallenge = null
                    failedPinAttempts = 0
                }
                false
            }
        }
        if (!consumed) {
            onStateChanged()
            return null
        }

        val result = createAndStoreDevice(deviceName, deviceType)
        onStateChanged()
        return result
    }

    fun createReversePairRequest(
        deviceName: String,
        deviceType: String,
    ): CreatedPairRequest {
        sweepExpiredPairRequests()
        val now = clockMs()
        val requestId = "pr_${randomUrlSafeToken(12)}"
        val claimSecret = randomUrlSafeToken(24)
        val record = InternalPairRequest(
            requestId = requestId,
            claimSecretHash = sha256Hex(claimSecret),
            deviceName = sanitizeDeviceName(deviceName),
            deviceType = normalizeDeviceType(deviceType),
            createdAtMs = now,
            expiresAtMs = now + pairRequestTtlMs,
            state = "pending",
        )
        pairRequests[requestId] = record
        onStateChanged()
        return CreatedPairRequest(
            requestId = requestId,
            claimSecret = claimSecret,
            qrPayload = "$REVERSE_QR_PREFIX$requestId",
            expiresAtMs = record.expiresAtMs,
        )
    }

    fun getQrPayloadForRequest(requestId: String): String? {
        sweepExpiredPairRequests()
        val req = pairRequests[requestId] ?: return null
        if (req.state == "rejected" || clockMs() >= req.expiresAtMs) return null
        return "$REVERSE_QR_PREFIX${req.requestId}"
    }

    fun listPendingPairRequests(): List<PendingPairRequest> {
        sweepExpiredPairRequests()
        return pairRequests.values
            .asSequence()
            .filter { it.state == "pending" }
            .sortedByDescending { it.createdAtMs }
            .map {
                PendingPairRequest(
                    requestId = it.requestId,
                    deviceName = it.deviceName,
                    deviceType = it.deviceType,
                    createdAtMs = it.createdAtMs,
                    expiresAtMs = it.expiresAtMs,
                )
            }
            .toList()
    }

    fun approvePairRequestFromHost(scannedOrRawId: String): Boolean {
        val requestId = extractRequestId(scannedOrRawId) ?: return false
        sweepExpiredPairRequests()
        var approved = false
        pairRequests.computeIfPresent(requestId) { _, existing ->
            if (existing.state == "pending" && clockMs() < existing.expiresAtMs) {
                approved = true
                existing.copy(state = "approved")
            } else {
                existing
            }
        }
        if (approved) onStateChanged()
        return approved
    }

    fun rejectPairRequestFromHost(requestId: String): Boolean {
        val removed = pairRequests.remove(requestId) != null
        if (removed) onStateChanged()
        return removed
    }

    fun claimReversePairRequest(requestId: String, claimSecret: String): ClaimPairResult {
        sweepExpiredPairRequests()
        val existing = pairRequests[requestId] ?: return ClaimPairResult.RejectedOrExpired
        if (clockMs() >= existing.expiresAtMs || existing.state == "rejected") {
            pairRequests.remove(requestId)
            return ClaimPairResult.RejectedOrExpired
        }

        val incomingHash = sha256Hex(claimSecret.trim())
        val secretMatches = MessageDigest.isEqual(
            existing.claimSecretHash.toByteArray(Charsets.UTF_8),
            incomingHash.toByteArray(Charsets.UTF_8),
        )
        if (!secretMatches) {
            return ClaimPairResult.RejectedOrExpired
        }

        if (existing.state == "pending") {
            return ClaimPairResult.Pending
        }

        // Atomically consume the approved request exactly once.
        val consumed = pairRequests.remove(requestId, existing)
        if (!consumed) return ClaimPairResult.RejectedOrExpired

        val result = createAndStoreDevice(existing.deviceName, existing.deviceType)
        onStateChanged()
        return ClaimPairResult.Approved(result)
    }

    fun authenticateSessionCookie(rawToken: String?): DeviceRecord? {
        val cleaned = rawToken?.trim()?.takeIf { it.length in 16..256 } ?: return null
        val hash = sha256Hex(cleaned)
        val device = deviceStore.findByTokenHash(hash) ?: return null
        val now = clockMs()
        deviceStore.touchLastSeen(device.id, now)
        return device.copy(lastSeen = now)
    }

    fun issueStreamTicket(deviceId: String, mediaId: String): String {
        sweepExpiredTickets()
        val ticket = randomUrlSafeToken(24)
        streamTickets[ticket] = StreamTicketRecord(
            deviceId = deviceId,
            mediaId = mediaId,
            expiresAtMs = clockMs() + ticketTtlMs,
        )
        return ticket
    }

    fun authenticateStreamTicket(ticket: String?, expectedMediaId: String): DeviceRecord? {
        val cleaned = ticket?.trim()?.takeIf { it.length in 16..256 } ?: return null
        val record = streamTickets[cleaned] ?: return null
        val now = clockMs()
        if (now >= record.expiresAtMs) {
            streamTickets.remove(cleaned)
            return null
        }
        if (record.mediaId != expectedMediaId) return null
        val device = deviceStore.findById(record.deviceId) ?: run {
            streamTickets.remove(cleaned)
            return null
        }
        deviceStore.touchLastSeen(device.id, now)
        return device.copy(lastSeen = now)
    }

    fun revokeDevice(deviceId: String): Boolean {
        streamTickets.entries.removeIf { it.value.deviceId == deviceId }
        val deleted = deviceStore.deleteDevice(deviceId)
        if (deleted) onStateChanged()
        return deleted
    }

    fun listDevices(): List<DeviceRecord> = deviceStore.listDevices()
    fun countDevices(): Int = deviceStore.countDevices()

    private fun createAndStoreDevice(deviceName: String, deviceType: String): PairResult {
        val now = clockMs()
        val rawSessionToken = randomUrlSafeToken(32)
        val device = DeviceRecord(
            id = "dev_${UUID.randomUUID().toString().replace("-", "").take(16)}",
            deviceName = sanitizeDeviceName(deviceName),
            deviceType = normalizeDeviceType(deviceType),
            authTokenHash = sha256Hex(rawSessionToken),
            pairedAt = now,
            lastSeen = now,
        )
        deviceStore.insertDevice(device)
        return PairResult(device = device, sessionToken = rawSessionToken)
    }

    private fun sweepExpiredPairRequests() {
        val now = clockMs()
        pairRequests.entries.removeIf { now >= it.value.expiresAtMs }
    }

    private fun sweepExpiredTickets() {
        val now = clockMs()
        streamTickets.entries.removeIf { now >= it.value.expiresAtMs }
    }

    private fun randomSixDigitPin(): String =
        String.format("%06d", secureRandom.nextInt(1_000_000))

    private fun randomUrlSafeToken(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    companion object {
        const val SESSION_COOKIE_NAME = "filome_session"
        const val SESSION_MAX_AGE_SECONDS = 30 * 24 * 60 * 60
        const val DEFAULT_PAIRING_TTL_MS = 5L * 60L * 1000L
        const val DEFAULT_PAIR_REQUEST_TTL_MS = 3L * 60L * 1000L
        const val DEFAULT_TICKET_TTL_MS = 6L * 60L * 60L * 1000L
        const val MAX_PIN_ATTEMPTS = 5
        const val REVERSE_QR_PREFIX = "filome-pair:"

        private val ALLOWED_DEVICE_TYPES = setOf("web", "tv", "mobile", "desktop", "unknown")

        fun extractRequestId(raw: String): String? {
            val trimmed = raw.trim()
            val candidate = if (trimmed.startsWith(REVERSE_QR_PREFIX)) {
                trimmed.removePrefix(REVERSE_QR_PREFIX).trim()
            } else {
                trimmed
            }
            return candidate.takeIf { it.startsWith("pr_") && it.length in 10..64 }
        }

        fun formatPinDisplay(pin: String): String =
            if (pin.length == 6) "${pin.substring(0, 3)} ${pin.substring(3)}" else pin

        fun sha256Hex(raw: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun sanitizeDeviceName(raw: String): String {
            val cleaned = raw.filter { !it.isISOControl() }.trim()
            return cleaned.ifEmpty { "Unknown Device" }.take(64)
        }

        fun normalizeDeviceType(raw: String): String {
            val cleaned = raw.trim().lowercase()
            return if (cleaned in ALLOWED_DEVICE_TYPES) cleaned else "unknown"
        }
    }
}
