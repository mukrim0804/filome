package com.filome.server

import com.filome.server.api.configureFilomeServer
import com.filome.server.auth.AuthManager
import com.filome.server.auth.InMemoryDeviceStore
import com.filome.server.media.MediaRepository
import com.filome.server.media.MediaStreamHandle
import com.filome.server.model.ApiErrorResponse
import com.filome.server.model.ClaimPairRequestBody
import com.filome.server.model.ClaimPairStatusResponse
import com.filome.server.model.CloseSessionRequest
import com.filome.server.model.CreateFolderRequest
import com.filome.server.model.CreatePairRequestBody
import com.filome.server.model.DeleteMediaResponse
import com.filome.server.model.DeviceInfoResponse
import com.filome.server.model.FolderMutationResponse
import com.filome.server.model.MediaCodecInfo
import com.filome.server.model.MediaItem
import com.filome.server.model.MediaListResponse
import com.filome.server.model.PairDeviceRequest
import com.filome.server.model.PairRequestCreatedResponse
import com.filome.server.model.PairedClientsResponse
import com.filome.server.model.PairedDeviceSummary
import com.filome.server.model.PlaybackSessionResponse
import com.filome.server.model.RenameFolderRequest
import com.filome.server.model.ResetHistoryResponse
import com.filome.server.model.ServerInfoResponse
import com.filome.server.model.ServerStatusResponse
import com.filome.server.model.StartSessionRequest
import com.filome.server.model.SubtitleListResponse
import com.filome.server.model.SubtitleTrackInfo
import com.filome.server.model.UpdateMediaRequest
import com.filome.server.model.UpdateWatchProgressRequest
import com.filome.server.model.WatchProgressListResponse
import com.filome.server.model.WatchProgressResponse
import com.filome.server.playback.InMemoryPlaybackStore
import com.filome.server.streaming.AudioPcmStreamHandle
import com.filome.server.subtitle.CodecCompatibility
import com.filome.server.subtitle.SrtToWebVttConverter
import com.filome.server.subtitle.SubtitleRepository
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AuthPlaybackSubtitleTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `BE-09 protected endpoints reject unauthenticated requests with 401 while public endpoints remain open`() = testApplication {
        val repo = FakeMediaRepo(
            listOf(MediaItem("vid_1", "Demo", "demo.mp4", 64L, "video/mp4")),
        )
        val auth = AuthManager(InMemoryDeviceStore())
        val playback = InMemoryPlaybackStore()

        application {
            configureFilomeServer(
                config = ServerConfig(requireAuth = true),
                mediaRepository = repo,
                authManager = auth,
                playbackStore = playback,
            )
        }

        // Public endpoints remain reachable without cookies
        assertEquals(HttpStatusCode.OK, client.get("/health").status)
        val infoResp = client.get("/api/server/info")
        assertEquals(HttpStatusCode.OK, infoResp.status)
        assertTrue(json.decodeFromString<ServerInfoResponse>(infoResp.bodyAsText()).authRequired)

        val deviceInfoResp = client.get("/api/device/info")
        assertEquals(HttpStatusCode.OK, deviceInfoResp.status)
        val deviceInfo = json.decodeFromString<DeviceInfoResponse>(deviceInfoResp.bodyAsText())
        assertFalse(deviceInfo.authenticated)
        assertTrue(deviceInfo.authRequired)

        // Protected endpoints must return 401 JSON
        val protectedUrls = listOf(
            "/api/media",
            "/api/media/vid_1",
            "/api/media/vid_1/stream",
            "/api/media/vid_1/subtitles",
            "/api/media/vid_1/playlist.m3u",
            "/api/playback/progress/vid_1",
            "/api/device/clients",
        )
        for (url in protectedUrls) {
            val resp = client.get(url)
            assertEquals(HttpStatusCode.Unauthorized, resp.status, "Expected 401 for $url")
            val err = json.decodeFromString<ApiErrorResponse>(resp.bodyAsText())
            assertEquals("unauthorized", err.error)
        }
    }

    @Test
    fun `BE-10 QR one-time pairing issues HttpOnly session cookie, hashes stored token, and rejects reuse or expiry`() = testApplication {
        val clock = AtomicLong(1_700_000_000_000L)
        val deviceStore = InMemoryDeviceStore()
        val auth = AuthManager(deviceStore = deviceStore, clockMs = { clock.get() }, pairingTtlMs = 60_000L)
        val repo = FakeMediaRepo(listOf(MediaItem("vid_1", "Demo", "demo.mp4", 64L, "video/mp4")))

        application {
            configureFilomeServer(
                config = ServerConfig(requireAuth = true),
                mediaRepository = repo,
                authManager = auth,
            )
        }

        val challenge = auth.issuePairingChallenge()

        // Pair with valid one-time token
        val pairResp = client.post("/api/device/pair") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(PairDeviceRequest(challenge.token, "Laptop Chrome", "web")))
        }
        assertEquals(HttpStatusCode.OK, pairResp.status)
        val paired = json.decodeFromString<PairedDeviceSummary>(pairResp.bodyAsText())
        assertEquals("Laptop Chrome", paired.deviceName)
        assertEquals("web", paired.deviceType)

        // Verify HttpOnly & SameSite=Lax cookie attribute
        val setCookie = pairResp.headers[HttpHeaders.SetCookie]
        assertNotNull(setCookie, "Missing Set-Cookie header")
        assertTrue(setCookie.contains("${AuthManager.SESSION_COOKIE_NAME}="))
        assertTrue(setCookie.contains("HttpOnly", ignoreCase = true))
        assertTrue(setCookie.contains("SameSite=Lax", ignoreCase = true))
        val cookiePair = setCookie.substringBefore(';')
        val rawToken = cookiePair.substringAfter('=')

        // Stored credential in DeviceStore must be a SHA-256 hash, never plaintext
        val storedDevice = deviceStore.findById(paired.id)
        assertNotNull(storedDevice)
        assertNotEquals(rawToken, storedDevice.authTokenHash)
        assertEquals(64, storedDevice.authTokenHash.length)

        // Cookie authorizes both catalog & stream requests seamlessly
        val mediaResp = client.get("/api/media") { header(HttpHeaders.Cookie, cookiePair) }
        assertEquals(HttpStatusCode.OK, mediaResp.status)
        val streamResp = client.get("/api/media/vid_1/stream") { header(HttpHeaders.Cookie, cookiePair) }
        assertEquals(HttpStatusCode.OK, streamResp.status)
        assertEquals(64, streamResp.bodyAsBytes().size)

        // One-time token reuse must be rejected with 401
        val reuseResp = client.post("/api/device/pair") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(PairDeviceRequest(challenge.token, "Attacker", "web")))
        }
        assertEquals(HttpStatusCode.Unauthorized, reuseResp.status)

        // Expired token must be rejected with 401
        val expiring = auth.issuePairingChallenge()
        clock.addAndGet(120_000L)
        val expiredResp = client.post("/api/device/pair") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(PairDeviceRequest(expiring.token, "Late Device", "web")))
        }
        assertEquals(HttpStatusCode.Unauthorized, expiredResp.status)
    }

    @Test
    fun `BE-11 revoking a client immediately invalidates its cookie while leaving other clients intact`() = testApplication {
        val deviceStore = InMemoryDeviceStore()
        val auth = AuthManager(deviceStore = deviceStore)
        val repo = FakeMediaRepo(listOf(MediaItem("vid_1", "Demo", "demo.mp4", 64L, "video/mp4")))

        application {
            configureFilomeServer(
                config = ServerConfig(requireAuth = true),
                mediaRepository = repo,
                authManager = auth,
            )
        }

        val (deviceA, cookieA) = pairClient(auth, "Laptop A", "web")
        val (_, cookieB) = pairClient(auth, "TV B", "tv")

        // List clients does not leak token hashes
        val listResp = client.get("/api/device/clients") { header(HttpHeaders.Cookie, cookieA) }
        assertEquals(HttpStatusCode.OK, listResp.status)
        val listBody = listResp.bodyAsText()
        assertFalse(listBody.contains("authTokenHash"), "Client listing must never expose authTokenHash")
        assertEquals(2, json.decodeFromString<PairedClientsResponse>(listBody).total)

        // Revoke device A
        val delResp = client.delete("/api/device/clients/${deviceA.id}") { header(HttpHeaders.Cookie, cookieB) }
        assertEquals(HttpStatusCode.OK, delResp.status)

        // Device A cookie is immediately unauthorized
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.get("/api/media/vid_1/stream") { header(HttpHeaders.Cookie, cookieA) }.status,
        )
        // Device B cookie remains authorized
        assertEquals(
            HttpStatusCode.OK,
            client.get("/api/media/vid_1/stream") { header(HttpHeaders.Cookie, cookieB) }.status,
        )
    }

    @Test
    fun `BE-12 watch progress PUT enforces Last-Write-Wins by updatedAt and rejects negative values`() = testApplication {
        val auth = AuthManager(InMemoryDeviceStore())
        val playback = InMemoryPlaybackStore()
        val repo = FakeMediaRepo(listOf(MediaItem("ep_1", "Ep 1", "ep1.mp4", 1024L, "video/mp4", durationMs = 3_600_000L)))

        application {
            configureFilomeServer(
                config = ServerConfig(requireAuth = true),
                mediaRepository = repo,
                authManager = auth,
                playbackStore = playback,
            )
        }

        val (_, cookie) = pairClient(auth, "Phone", "mobile")

        // Initial write at t=1000
        val first = client.put("/api/playback/progress/ep_1") {
            header(HttpHeaders.Cookie, cookie)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(UpdateWatchProgressRequest(positionMs = 600_000L, durationMs = 3_600_000L, updatedAt = 1_000L)))
        }
        assertEquals(HttpStatusCode.OK, first.status)
        val firstPayload = json.decodeFromString<WatchProgressResponse>(first.bodyAsText())
        assertTrue(firstPayload.applied)
        assertEquals(600_000L, firstPayload.positionMs)
        assertFalse(firstPayload.completed)

        // Stale write at t=900 must NOT overwrite newer t=1000 state
        val stale = client.put("/api/playback/progress/ep_1") {
            header(HttpHeaders.Cookie, cookie)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(UpdateWatchProgressRequest(positionMs = 120_000L, durationMs = 3_600_000L, updatedAt = 900L)))
        }
        assertEquals(HttpStatusCode.OK, stale.status)
        val stalePayload = json.decodeFromString<WatchProgressResponse>(stale.bodyAsText())
        assertFalse(stalePayload.applied, "Older timestamp must be rejected by LWW")
        assertEquals(600_000L, stalePayload.positionMs)
        assertEquals(1_000L, stalePayload.updatedAt)

        // Newer write at t=2000 wins
        val newer = client.put("/api/playback/progress/ep_1") {
            header(HttpHeaders.Cookie, cookie)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(UpdateWatchProgressRequest(positionMs = 1_800_000L, durationMs = 3_600_000L, updatedAt = 2_000L)))
        }
        assertEquals(HttpStatusCode.OK, newer.status)
        val newerPayload = json.decodeFromString<WatchProgressResponse>(newer.bodyAsText())
        assertTrue(newerPayload.applied)
        assertEquals(1_800_000L, newerPayload.positionMs)

        // GET returns latest winning progress
        val fetched = client.get("/api/playback/progress/ep_1") { header(HttpHeaders.Cookie, cookie) }
        assertEquals(HttpStatusCode.OK, fetched.status)
        assertEquals(1_800_000L, json.decodeFromString<WatchProgressResponse>(fetched.bodyAsText()).positionMs)

        // Negative position rejected with 400
        val bad = client.put("/api/playback/progress/ep_1") {
            header(HttpHeaders.Cookie, cookie)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(UpdateWatchProgressRequest(positionMs = -5L, durationMs = 1000L)))
        }
        assertEquals(HttpStatusCode.BadRequest, bad.status)
    }

    @Test
    fun `BE-13 watch progress auto-completes at 90 percent and playback sessions track active count`() = testApplication {
        val auth = AuthManager(InMemoryDeviceStore())
        val playback = InMemoryPlaybackStore()
        val repo = FakeMediaRepo(listOf(MediaItem("mov_1", "Movie", "movie.mp4", 2048L, "video/mp4")))

        application {
            val runtimeState = ServerRuntimeState(
                activeSessionsProvider = { playback.countActiveSessions() },
                pairedClientsProvider = { auth.countDevices() },
            )
            configureFilomeServer(
                config = ServerConfig(requireAuth = true),
                runtimeState = runtimeState,
                mediaRepository = repo,
                authManager = auth,
                playbackStore = playback,
            )
        }

        val (_, cookie) = pairClient(auth, "Laptop", "web")

        // Open session -> activeSessions = 1
        val startResp = client.post("/api/playback/session") {
            header(HttpHeaders.Cookie, cookie)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(StartSessionRequest(mediaId = "mov_1", positionMs = 0L)))
        }
        assertEquals(HttpStatusCode.OK, startResp.status)
        val session = json.decodeFromString<PlaybackSessionResponse>(startResp.bodyAsText())
        assertEquals("playing", session.status)

        val statusActive = json.decodeFromString<ServerStatusResponse>(
            client.get("/api/server/status") { header(HttpHeaders.Cookie, cookie) }.bodyAsText(),
        )
        assertEquals(1, statusActive.activeSessions)
        assertEquals(1, statusActive.pairedClients)

        // 89% -> completed = false
        val at89 = json.decodeFromString<WatchProgressResponse>(
            client.put("/api/playback/progress/mov_1") {
                header(HttpHeaders.Cookie, cookie)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(UpdateWatchProgressRequest(positionMs = 890L, durationMs = 1000L, updatedAt = 100L, sessionId = session.id)))
            }.bodyAsText(),
        )
        assertFalse(at89.completed)

        // 90% -> completed = true
        val at90 = json.decodeFromString<WatchProgressResponse>(
            client.put("/api/playback/progress/mov_1") {
                header(HttpHeaders.Cookie, cookie)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(UpdateWatchProgressRequest(positionMs = 900L, durationMs = 1000L, updatedAt = 200L, sessionId = session.id)))
            }.bodyAsText(),
        )
        assertTrue(at90.completed)

        // Close session -> activeSessions = 0
        val closeResp = client.post("/api/playback/session/${session.id}/close") {
            header(HttpHeaders.Cookie, cookie)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(CloseSessionRequest(positionMs = 950L, durationMs = 1000L, updatedAt = 300L)))
        }
        assertEquals(HttpStatusCode.OK, closeResp.status)
        assertEquals("closed", json.decodeFromString<PlaybackSessionResponse>(closeResp.bodyAsText()).status)

        val statusClosed = json.decodeFromString<ServerStatusResponse>(
            client.get("/api/server/status") { header(HttpHeaders.Cookie, cookie) }.bodyAsText(),
        )
        assertEquals(0, statusClosed.activeSessions)
    }

    @Test
    fun `BE-14 subtitle engine converts SRT and ASS to clean WebVTT, strips XSS tags, and serves text vtt`() = testApplication {
        val rawSrt = "\uFEFF1\r\n00:00:01,250 --> 00:00:04,500\r\n<i>Hello</i> <script>alert(1)</script>World\r\nLine 2\r\n\r\n2\r\n0:01:02,000 --> 0:01:05,750\r\nSecond cue\r\n"
        val convertedSrt = SrtToWebVttConverter.fromSrt(rawSrt)
        assertTrue(convertedSrt.startsWith("WEBVTT\n"))
        assertTrue(convertedSrt.contains("00:00:01.250 --> 00:00:04.500"))
        assertTrue(convertedSrt.contains("00:01:02.000 --> 00:01:05.750"))
        assertTrue(convertedSrt.contains("<i>Hello</i> World"))
        assertFalse(convertedSrt.contains("<script>"), "Converter must sanitize unsafe script tags")

        val rawAss = """
            [Script Info]
            Title: Sample Documentary
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:10.50,0:00:14.25,Default,,0,0,0,,{\an8\i1}Speaker says hi!\NSecond line
        """.trimIndent()
        val convertedAss = SrtToWebVttConverter.fromAss(rawAss)
        assertTrue(convertedAss.startsWith("WEBVTT\n"))
        assertTrue(convertedAss.contains("00:00:10.500 --> 00:00:14.250"))
        assertTrue(convertedAss.contains("Speaker says hi!\nSecond line"))
        assertFalse(convertedAss.contains("{\\an8"))

        val auth = AuthManager(InMemoryDeviceStore())
        val repo = FakeMediaRepo(listOf(MediaItem("ep_13", "S01E13", "s01e13.mkv", 512L, "video/x-matroska")))
        val subRepo = object : SubtitleRepository {
            override fun listSubtitles(mediaId: String): List<SubtitleTrackInfo> =
                if (mediaId == "ep_13") listOf(SubtitleTrackInfo("sub_en", "English", "en", "srt", "sidecar")) else emptyList()

            override fun loadSubtitleWebVtt(mediaId: String, trackId: String): String? =
                if (mediaId == "ep_13" && trackId == "sub_en") convertedSrt else null
        }

        application {
            configureFilomeServer(
                config = ServerConfig(requireAuth = true),
                mediaRepository = repo,
                authManager = auth,
                subtitleRepository = subRepo,
            )
        }

        val (_, cookie) = pairClient(auth, "Chrome", "web")
        val listResp = client.get("/api/media/ep_13/subtitles") { header(HttpHeaders.Cookie, cookie) }
        assertEquals(HttpStatusCode.OK, listResp.status)
        val list = json.decodeFromString<SubtitleListResponse>(listResp.bodyAsText())
        assertEquals(1, list.tracks.size)
        assertEquals("/api/media/ep_13/subtitles/sub_en.vtt", list.tracks.single().url)

        val vttResp = client.get("/api/media/ep_13/subtitles/sub_en.vtt") { header(HttpHeaders.Cookie, cookie) }
        assertEquals(HttpStatusCode.OK, vttResp.status)
        assertTrue(vttResp.headers[HttpHeaders.ContentType].orEmpty().startsWith("text/vtt"))
        assertTrue(vttResp.bodyAsText().startsWith("WEBVTT"))
    }

    @Test
    fun `BE-15 codec compatibility flags AC3 MKV honestly and playlist m3u ticket is media-scoped and revocable`() = testApplication {
        // Pure codec evaluation checks
        val mp4Good = CodecCompatibility.evaluate("video/mp4", "video/avc", "audio/mp4a-latm", 2, 0)
        assertTrue(mp4Good.browserVideoLikelySupported)
        assertTrue(mp4Good.browserAudioLikelySupported)

        val mkvAc3 = CodecCompatibility.evaluate("video/x-matroska", "video/hevc", "audio/ac3", 6, 2)
        assertFalse(mkvAc3.browserAudioLikelySupported, "AC-3 audio must be flagged as unsupported in standard browsers")
        assertEquals(2, mkvAc3.embeddedSubtitleCount)
        assertNotNull(mkvAc3.note)

        val auth = AuthManager(InMemoryDeviceStore())
        val repo = FakeMediaRepo(
            items = listOf(
                MediaItem("mkv_1", "Documentary\r\nInjected", "documentary.mkv", 128L, "video/x-matroska"),
                MediaItem("mkv_2", "Other Movie", "other.mkv", 128L, "video/x-matroska"),
            ),
            codecMap = mapOf("mkv_1" to mkvAc3),
        )

        application {
            configureFilomeServer(
                config = ServerConfig(requireAuth = true),
                mediaRepository = repo,
                authManager = auth,
            )
        }

        val (device, cookie) = pairClient(auth, "Laptop", "web")

        // GET /api/media/{id} includes codecInfo
        val metaResp = client.get("/api/media/mkv_1") { header(HttpHeaders.Cookie, cookie) }
        assertEquals(HttpStatusCode.OK, metaResp.status)
        val meta = json.decodeFromString<MediaItem>(metaResp.bodyAsText())
        assertNotNull(meta.codecInfo)
        assertFalse(meta.codecInfo!!.browserAudioLikelySupported)

        // GET /api/media/mkv_1/playlist.m3u returns sanitized M3U with scoped stream ticket
        val m3uResp = client.get("/api/media/mkv_1/playlist.m3u") { header(HttpHeaders.Cookie, cookie) }
        assertEquals(HttpStatusCode.OK, m3uResp.status)
        assertTrue(m3uResp.headers[HttpHeaders.ContentType].orEmpty().startsWith("audio/x-mpegurl"))
        val m3uBody = m3uResp.bodyAsText()
        val lines = m3uBody.trim().lines()
        assertEquals("#EXTM3U", lines[0])
        assertEquals(3, lines.size, "CRLF injection in title must be stripped so M3U has strictly 3 lines")
        val streamUrl = lines[2]
        assertTrue(streamUrl.contains("/api/media/mkv_1/stream?ticket="))
        val ticket = streamUrl.substringAfter("ticket=")

        // Ticket streams 206 for mkv_1 WITHOUT cookie (VLC flow)
        val vlcRange = client.get("/api/media/mkv_1/stream?ticket=$ticket") {
            header(HttpHeaders.Range, "bytes=0-15")
        }
        assertEquals(HttpStatusCode.PartialContent, vlcRange.status)
        assertContentEquals(ByteArray(16) { it.toByte() }, vlcRange.bodyAsBytes())

        // Ticket CANNOT access a different mediaId (strict media scope)
        val wrongMedia = client.get("/api/media/mkv_2/stream?ticket=$ticket")
        assertEquals(HttpStatusCode.Unauthorized, wrongMedia.status)

        // Revoking the device immediately invalidates the M3U stream ticket too
        assertTrue(auth.revokeDevice(device.id))
        val afterRevoke = client.get("/api/media/mkv_1/stream?ticket=$ticket")
        assertEquals(HttpStatusCode.Unauthorized, afterRevoke.status)
    }

    @Test
    fun `BE-16 companion audio wav endpoint streams valid RIFF WAV header, passes startMs, and closes handle`() = testApplication {
        val capturedStartMs = AtomicLong(-1L)
        var handleClosed = false
        val pcmChunk = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val auth = AuthManager(InMemoryDeviceStore())
        val repo = object : MediaRepository {
            private val item = MediaItem("ac3_1", "Documentary", "ep13.mkv", 1024L, "video/x-matroska")
            override fun listMedia(): List<MediaItem> = listOf(item)
            override fun getMedia(id: String): MediaItem? = if (id == item.id) item else null
            override fun openStream(id: String): MediaStreamHandle? = null
            override fun openAudioPcmStream(id: String, startMs: Long): AudioPcmStreamHandle? {
                if (id != item.id) return null
                capturedStartMs.set(startMs)
                var served = false
                return object : AudioPcmStreamHandle {
                    override val sampleRate: Int = 48_000
                    override val channels: Int = 2
                    override val estimatedDurationMs: Long = 10_000L
                    override fun readPcm(buffer: ByteArray, offset: Int, length: Int): Int {
                        if (served) return -1
                        served = true
                        System.arraycopy(pcmChunk, 0, buffer, offset, pcmChunk.size)
                        return pcmChunk.size
                    }
                    override fun close() { handleClosed = true }
                }
            }
        }

        application {
            configureFilomeServer(ServerConfig(requireAuth = true), mediaRepository = repo, authManager = auth)
        }

        // Unauthenticated -> 401
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/media/ac3_1/audio.wav?startMs=12000").status)

        val (_, cookie) = pairClient(auth, "Chrome", "web")
        val resp = client.get("/api/media/ac3_1/audio.wav?startMs=45000") {
            header(HttpHeaders.Cookie, cookie)
        }
        assertEquals(HttpStatusCode.OK, resp.status)
        assertTrue(resp.headers[HttpHeaders.ContentType].orEmpty().startsWith("audio/wav"))
        assertEquals(45_000L, capturedStartMs.get())

        val bytes = resp.bodyAsBytes()
        assertEquals(44 + pcmChunk.size, bytes.size)
        assertEquals("RIFF", String(bytes.copyOfRange(0, 4), Charsets.US_ASCII))
        assertEquals("WAVE", String(bytes.copyOfRange(8, 12), Charsets.US_ASCII))
        assertContentEquals(pcmChunk, bytes.copyOfRange(44, 44 + pcmChunk.size))
        assertTrue(handleClosed, "AudioPcmStreamHandle must be closed after stream finishes")
    }

    @Test
    fun `BE-17 pairing PIN is 6 digits, accepts spaced formatting, and locks out after 5 wrong guesses`() = testApplication {
        val auth = AuthManager(InMemoryDeviceStore())
        application {
            configureFilomeServer(ServerConfig(requireAuth = true), authManager = auth)
        }

        val pin1 = auth.issuePairingChallenge().token
        assertTrue(Regex("^[0-9]{6}$").matches(pin1), "Expected 6-digit PIN, got: $pin1")

        // Formatted PIN with space ("123 456") succeeds
        val spaced = "${pin1.substring(0, 3)} ${pin1.substring(3)}"
        val okResp = client.post("/api/device/pair") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(PairDeviceRequest(spaced, "Living Room TV", "tv")))
        }
        assertEquals(HttpStatusCode.OK, okResp.status)

        // Brute-force protection: 5 wrong guesses invalidate active PIN
        val pin2 = auth.issuePairingChallenge().token
        val wrongPin = if (pin2 == "000000") "999999" else "000000"
        repeat(AuthManager.MAX_PIN_ATTEMPTS) {
            val fail = client.post("/api/device/pair") {
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(PairDeviceRequest(wrongPin, "Guesser", "web")))
            }
            assertEquals(HttpStatusCode.Unauthorized, fail.status)
        }
        // Even the real PIN must now be rejected because challenge was burned
        val afterLockout = client.post("/api/device/pair") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(PairDeviceRequest(pin2, "Legit", "web")))
        }
        assertEquals(HttpStatusCode.Unauthorized, afterLockout.status)
    }

    @Test
    fun `BE-18 reverse QR pairing shows QR SVG on laptop, requires phone approval and claimSecret, and issues HttpOnly cookie`() = testApplication {
        val auth = AuthManager(InMemoryDeviceStore())
        val repo = FakeMediaRepo(listOf(MediaItem("m_1", "Film", "film.mp4", 32L, "video/mp4")))

        application {
            configureFilomeServer(
                config = ServerConfig(requireAuth = true),
                mediaRepository = repo,
                authManager = auth,
            )
        }

        // Laptop initiates reverse pair request
        val createResp = client.post("/api/device/pair-request") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(CreatePairRequestBody("Windows Chrome", "web")))
        }
        assertEquals(HttpStatusCode.OK, createResp.status)
        val created = json.decodeFromString<PairRequestCreatedResponse>(createResp.bodyAsText())
        assertTrue(created.qrPayload.startsWith(AuthManager.REVERSE_QR_PREFIX))

        // Laptop fetches SVG QR code to display on screen
        val qrResp = client.get(created.qrSvgUrl)
        assertEquals(HttpStatusCode.OK, qrResp.status)
        assertTrue(qrResp.headers[HttpHeaders.ContentType].orEmpty().startsWith("image/svg+xml"))
        assertTrue(qrResp.bodyAsText().contains("<svg"))

        // Before phone scans/approves, claim returns 202 Pending
        val pendingResp = client.post("/api/device/pair-request/${created.requestId}/claim") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ClaimPairRequestBody(created.claimSecret)))
        }
        assertEquals(HttpStatusCode.Accepted, pendingResp.status)
        assertEquals("pending", json.decodeFromString<ClaimPairStatusResponse>(pendingResp.bodyAsText()).status)

        // Phone scans laptop QR payload and approves
        assertEquals(1, auth.listPendingPairRequests().size)
        assertTrue(auth.approvePairRequestFromHost(created.qrPayload))

        // Attacker with wrong claimSecret cannot hijack the approved request
        val hijackResp = client.post("/api/device/pair-request/${created.requestId}/claim") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ClaimPairRequestBody("wrong-secret-00000000")))
        }
        assertEquals(HttpStatusCode.Unauthorized, hijackResp.status)

        // Real laptop with matching claimSecret receives 200 OK + HttpOnly session cookie
        val claimResp = client.post("/api/device/pair-request/${created.requestId}/claim") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ClaimPairRequestBody(created.claimSecret)))
        }
        assertEquals(HttpStatusCode.OK, claimResp.status)
        val setCookie = claimResp.headers[HttpHeaders.SetCookie]
        assertNotNull(setCookie)
        assertTrue(setCookie.contains("HttpOnly", ignoreCase = true))
        val cookiePair = setCookie.substringBefore(';')

        // Cookie authorizes /api/media immediately
        assertEquals(HttpStatusCode.OK, client.get("/api/media") { header(HttpHeaders.Cookie, cookiePair) }.status)

        // Second claim attempt fails (one-time)
        val secondClaim = client.post("/api/device/pair-request/${created.requestId}/claim") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ClaimPairRequestBody(created.claimSecret)))
        }
        assertEquals(HttpStatusCode.Unauthorized, secondClaim.status)
    }

    @Test
    fun `BE-19 thumbnail endpoint requires auth, serves image jpeg with cache header, and returns 404 when unavailable`() = testApplication {
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)
        val auth = AuthManager(InMemoryDeviceStore())
        val repo = object : MediaRepository {
            private val items = listOf(
                MediaItem("th_1", "Has Thumb", "has.mp4", 64L, "video/mp4"),
                MediaItem("th_2", "No Thumb", "no.mp3", 64L, "audio/mpeg"),
            )
            override fun listMedia(): List<MediaItem> = items
            override fun getMedia(id: String): MediaItem? = items.firstOrNull { it.id == id }
            override fun openStream(id: String): MediaStreamHandle? = null
            override fun loadThumbnailJpeg(id: String): ByteArray? = if (id == "th_1") fakeJpeg else null
        }

        application {
            configureFilomeServer(ServerConfig(requireAuth = true), mediaRepository = repo, authManager = auth)
        }

        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/media/th_1/thumbnail").status)

        val (_, cookie) = pairClient(auth, "Laptop", "web")
        val okResp = client.get("/api/media/th_1/thumbnail") { header(HttpHeaders.Cookie, cookie) }
        assertEquals(HttpStatusCode.OK, okResp.status)
        assertTrue(okResp.headers[HttpHeaders.ContentType].orEmpty().startsWith("image/jpeg"))
        assertTrue(okResp.headers[HttpHeaders.CacheControl].orEmpty().contains("max-age=86400"))
        assertContentEquals(fakeJpeg, okResp.bodyAsBytes())

        val missingResp = client.get("/api/media/th_2/thumbnail") { header(HttpHeaders.Cookie, cookie) }
        assertEquals(HttpStatusCode.NotFound, missingResp.status)
    }

    @Test
    fun `BE-20 future client clock skew on progress PUT and session close is clamped so phone updates still sync`() = testApplication {
        val auth = AuthManager(InMemoryDeviceStore())
        val playback = InMemoryPlaybackStore()
        val repo = FakeMediaRepo(listOf(MediaItem("ep_skew", "Ep Skew", "skew.mkv", 2048L, "video/x-matroska", durationMs = 3_600_000L)))

        application {
            configureFilomeServer(
                config = ServerConfig(requireAuth = true),
                mediaRepository = repo,
                authManager = auth,
                playbackStore = playback,
            )
        }

        val (_, cookie) = pairClient(auth, "Laptop Ahead Clock", "web")
        val futureSkewMs = System.currentTimeMillis() + 86_400_000L * 30L // 30 days ahead of host phone

        // 1. Laptop sends progress with a clock far ahead of host phone
        val laptopPut = json.decodeFromString<WatchProgressResponse>(
            client.put("/api/playback/progress/ep_skew") {
                header(HttpHeaders.Cookie, cookie)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(UpdateWatchProgressRequest(positionMs = 600_000L, durationMs = 3_600_000L, updatedAt = futureSkewMs)))
            }.bodyAsText(),
        )
        assertTrue(laptopPut.applied)
        assertTrue(laptopPut.updatedAt <= System.currentTimeMillis() + 1_000L, "Future client updatedAt must be clamped to host clock")

        // 2. Laptop closes session with future-skewed updatedAt as well
        val session = json.decodeFromString<PlaybackSessionResponse>(
            client.post("/api/playback/session") {
                header(HttpHeaders.Cookie, cookie)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(StartSessionRequest(mediaId = "ep_skew", positionMs = 600_000L)))
            }.bodyAsText(),
        )
        val closeResp = client.post("/api/playback/session/${session.id}/close") {
            header(HttpHeaders.Cookie, cookie)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(CloseSessionRequest(positionMs = 720_000L, durationMs = 3_600_000L, updatedAt = futureSkewMs + 5_000L)))
        }
        assertEquals(HttpStatusCode.OK, closeResp.status)

        // 3. Phone resumes and writes new progress using host phone's own clock -> MUST apply (not stuck at 720_000L)
        val phoneResult = playback.upsertProgressLww(
            mediaId = "ep_skew",
            positionMs = 950_000L,
            durationMs = 3_600_000L,
            incomingUpdatedAt = System.currentTimeMillis() + 1L,
        )
        assertTrue(phoneResult.applied, "Phone progress after laptop session must apply instead of being rejected by future clock skew")
        assertEquals(950_000L, phoneResult.record.positionMs)
    }

    @Test
    fun `BE-21 media CRUD supports updating title, series, sortOrder, and deleting from catalog`() = testApplication {
        val auth = AuthManager(InMemoryDeviceStore())
        val items = mutableListOf(
            MediaItem("m_1", "Alpha", "a.mkv", 100L, "video/x-matroska", seriesName = "Season 1", sortOrder = 0),
            MediaItem("m_2", "Beta", "b.mkv", 200L, "video/x-matroska", seriesName = "Season 1", sortOrder = 0),
        )
        val repo = object : MediaRepository {
            override fun listMedia(): List<MediaItem> = items.toList()
            override fun getMedia(id: String): MediaItem? = items.firstOrNull { it.id == id }
            override fun openStream(id: String): MediaStreamHandle? = null
            override fun updateMedia(
                id: String,
                title: String?,
                seriesName: String?,
                clearSeries: Boolean,
                sortOrder: Int?,
            ): MediaItem? {
                val idx = items.indexOfFirst { it.id == id }
                if (idx < 0) return null
                val cur = items[idx]
                val updated = cur.copy(
                    title = title ?: cur.title,
                    seriesName = if (clearSeries) null else (seriesName ?: cur.seriesName),
                    sortOrder = sortOrder ?: cur.sortOrder,
                )
                items[idx] = updated
                return updated
            }

            override fun deleteMedia(id: String): Boolean = items.removeIf { it.id == id }
        }

        application {
            configureFilomeServer(ServerConfig(requireAuth = true), mediaRepository = repo, authManager = auth)
        }

        val (_, cookie) = pairClient(auth, "Laptop", "web")

        // Rename Beta and give it sortOrder = -1 so it moves ahead of Alpha
        val putResp = client.put("/api/media/m_2") {
            header(HttpHeaders.Cookie, cookie)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(UpdateMediaRequest(title = "Beta Director Cut", sortOrder = -1)))
        }
        assertEquals(HttpStatusCode.OK, putResp.status)
        val updated = json.decodeFromString<MediaItem>(putResp.bodyAsText())
        assertEquals("Beta Director Cut", updated.title)
        assertEquals(-1, updated.sortOrder)

        // Blank title rejected
        val badPut = client.put("/api/media/m_2") {
            header(HttpHeaders.Cookie, cookie)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(UpdateMediaRequest(title = "   ")))
        }
        assertEquals(HttpStatusCode.BadRequest, badPut.status)

        // Catalog respects new sortOrder (-1 before 0)
        val catalog = json.decodeFromString<MediaListResponse>(
            client.get("/api/media") { header(HttpHeaders.Cookie, cookie) }.bodyAsText(),
        )
        assertEquals(listOf("m_2", "m_1"), catalog.items.map { it.id })

        // Delete removes m_1 from catalog
        val delResp = client.delete("/api/media/m_1") { header(HttpHeaders.Cookie, cookie) }
        assertEquals(HttpStatusCode.OK, delResp.status)
        assertTrue(json.decodeFromString<DeleteMediaResponse>(delResp.bodyAsText()).deleted)
        assertEquals(HttpStatusCode.NotFound, client.get("/api/media/m_1") { header(HttpHeaders.Cookie, cookie) }.status)
    }

    @Test
    fun `BE-22 watch history reset clears single item or all progress rows`() = testApplication {
        val auth = AuthManager(InMemoryDeviceStore())
        val playback = InMemoryPlaybackStore()
        val repo = FakeMediaRepo(
            listOf(
                MediaItem("v_1", "One", "one.mp4", 100L, "video/mp4"),
                MediaItem("v_2", "Two", "two.mp4", 100L, "video/mp4"),
            ),
        )

        application {
            configureFilomeServer(
                ServerConfig(requireAuth = true),
                mediaRepository = repo,
                authManager = auth,
                playbackStore = playback,
            )
        }

        val (_, cookie) = pairClient(auth, "Laptop", "web")
        playback.upsertProgressLww("v_1", 120_000L, 600_000L, 1_000L)
        playback.upsertProgressLww("v_2", 300_000L, 600_000L, 2_000L)

        // Clear single item
        val oneDel = client.delete("/api/playback/progress/v_1") { header(HttpHeaders.Cookie, cookie) }
        assertEquals(HttpStatusCode.OK, oneDel.status)
        assertEquals(1, json.decodeFromString<ResetHistoryResponse>(oneDel.bodyAsText()).clearedCount)
        assertEquals(1, playback.listProgress().size)

        // Clear all remaining history
        val allDel = client.delete("/api/playback/progress") { header(HttpHeaders.Cookie, cookie) }
        assertEquals(HttpStatusCode.OK, allDel.status)
        assertEquals(1, json.decodeFromString<ResetHistoryResponse>(allDel.bodyAsText()).clearedCount)
        val after = json.decodeFromString<WatchProgressListResponse>(
            client.get("/api/playback/progress") { header(HttpHeaders.Cookie, cookie) }.bodyAsText(),
        )
        assertEquals(0, after.total)
    }

    @Test
    fun `BE-23 virtual folder rename and delete endpoints update catalog without touching storage`() = testApplication {
        val auth = AuthManager(InMemoryDeviceStore())
        val items = mutableListOf(
            MediaItem("f_1", "Ep 1", "ep1.mkv", 100L, "video/x-matroska", seriesName = "Raw Folder"),
            MediaItem("f_2", "Ep 2", "ep2.mkv", 100L, "video/x-matroska", seriesName = "Raw Folder"),
            MediaItem("f_3", "Standalone", "movie.mp4", 200L, "video/mp4", seriesName = null),
        )
        val repo = object : MediaRepository {
            override fun listMedia(): List<MediaItem> = items.toList()
            override fun getMedia(id: String): MediaItem? = items.firstOrNull { it.id == id }
            override fun openStream(id: String): MediaStreamHandle? = null
            override fun renameFolder(oldName: String?, newName: String, isMoviesBucket: Boolean): Int {
                var count = 0
                for (i in items.indices) {
                    val cur = items[i]
                    val matches = if (isMoviesBucket) cur.seriesName == null else cur.seriesName == oldName
                    if (matches) {
                        items[i] = cur.copy(seriesName = newName)
                        count++
                    }
                }
                return count
            }

            override fun deleteFolder(folderName: String?, isMoviesBucket: Boolean): Int {
                val before = items.size
                items.removeAll { cur ->
                    if (isMoviesBucket) cur.seriesName == null else cur.seriesName == folderName
                }
                return before - items.size
            }
        }

        application {
            configureFilomeServer(ServerConfig(requireAuth = true), mediaRepository = repo, authManager = auth)
        }

        // Unauthenticated rejected
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.put("/api/media/folders") {
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(RenameFolderRequest(oldName = "Raw Folder", newName = "Documentary S1")))
            }.status,
        )

        val (_, cookie) = pairClient(auth, "Laptop", "web")

        // Blank newName rejected with 400
        assertEquals(
            HttpStatusCode.BadRequest,
            client.put("/api/media/folders") {
                header(HttpHeaders.Cookie, cookie)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(RenameFolderRequest(oldName = "Raw Folder", newName = "   ")))
            }.status,
        )

        // Rename series folder virtually
        val renameResp = client.put("/api/media/folders") {
            header(HttpHeaders.Cookie, cookie)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RenameFolderRequest(oldName = "Raw Folder", newName = "Documentary S1")))
        }
        assertEquals(HttpStatusCode.OK, renameResp.status)
        val renamePayload = json.decodeFromString<FolderMutationResponse>(renameResp.bodyAsText())
        assertEquals("Documentary S1", renamePayload.folderName)
        assertEquals(2, renamePayload.affectedCount)

        // Rename standalone movies bucket into a named virtual folder
        val renameMoviesResp = client.put("/api/media/folders") {
            header(HttpHeaders.Cookie, cookie)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RenameFolderRequest(newName = "Favorite Clips", isMoviesBucket = true)))
        }
        assertEquals(HttpStatusCode.OK, renameMoviesResp.status)
        assertEquals(1, json.decodeFromString<FolderMutationResponse>(renameMoviesResp.bodyAsText()).affectedCount)

        // Delete renamed folder from FILOME catalog
        val delResp = client.delete("/api/media/folders?name=Documentary%20S1") {
            header(HttpHeaders.Cookie, cookie)
        }
        assertEquals(HttpStatusCode.OK, delResp.status)
        assertEquals(2, json.decodeFromString<FolderMutationResponse>(delResp.bodyAsText()).affectedCount)

        val remaining = json.decodeFromString<MediaListResponse>(
            client.get("/api/media") { header(HttpHeaders.Cookie, cookie) }.bodyAsText(),
        )
        assertEquals(1, remaining.total)
        assertEquals("Favorite Clips", remaining.series.single().name)

        // Deleting non-existent folder returns 404
        assertEquals(
            HttpStatusCode.NotFound,
            client.delete("/api/media/folders?name=Missing") { header(HttpHeaders.Cookie, cookie) }.status,
        )
    }

    @Test
    fun `BE-24 empty nested virtual folders can be created, listed in catalog, renamed, and deleted`() = testApplication {
        val auth = AuthManager(InMemoryDeviceStore())
        val virtualFolders = linkedSetOf<String>()
        val repo = object : MediaRepository {
            override fun listMedia(): List<MediaItem> = emptyList()
            override fun getMedia(id: String): MediaItem? = null
            override fun openStream(id: String): MediaStreamHandle? = null
            override fun listVirtualFolders(): List<String> = virtualFolders.toList()
            override fun createFolder(path: String): String {
                val parts = path.split(" / ")
                for (i in 1..parts.size) {
                    virtualFolders.add(parts.take(i).joinToString(" / "))
                }
                return path
            }
            override fun renameFolder(oldName: String?, newName: String, isMoviesBucket: Boolean): Int {
                val old = oldName ?: return 0
                val matched = virtualFolders.filter { it == old || it.startsWith("$old / ") }
                if (matched.isEmpty()) return 0
                matched.forEach { virtualFolders.remove(it) }
                matched.forEach { path ->
                    val next = if (path == old) newName else newName + path.removePrefix(old)
                    createFolder(next)
                }
                return matched.size
            }
            override fun deleteFolder(folderName: String?, isMoviesBucket: Boolean): Int {
                val target = folderName ?: return 0
                val before = virtualFolders.size
                virtualFolders.removeAll { it == target || it.startsWith("$target / ") }
                return before - virtualFolders.size
            }
        }

        application {
            configureFilomeServer(ServerConfig(requireAuth = true), mediaRepository = repo, authManager = auth)
        }

        val (_, cookie) = pairClient(auth, "Laptop", "web")

        // Create nested empty folder ("Documentary Series/Season 1")
        val createResp = client.post("/api/media/folders") {
            header(HttpHeaders.Cookie, cookie)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(CreateFolderRequest(path = "Documentary Series/Season 1")))
        }
        assertEquals(HttpStatusCode.OK, createResp.status)
        assertEquals("Documentary Series / Season 1", json.decodeFromString<FolderMutationResponse>(createResp.bodyAsText()).folderName)

        // Blank path rejected
        assertEquals(
            HttpStatusCode.BadRequest,
            client.post("/api/media/folders") {
                header(HttpHeaders.Cookie, cookie)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateFolderRequest(path = "   /   ")))
            }.status,
        )

        // Catalog returns both parent and child empty folders even with 0 videos
        val cat = json.decodeFromString<MediaListResponse>(
            client.get("/api/media") { header(HttpHeaders.Cookie, cookie) }.bodyAsText(),
        )
        assertEquals(0, cat.total)
        assertEquals(listOf("Documentary Series", "Documentary Series / Season 1"), cat.folders)

        // Rename empty parent cascades to empty child
        val ren = client.put("/api/media/folders") {
            header(HttpHeaders.Cookie, cookie)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RenameFolderRequest(oldName = "Documentary Series", newName = "Documentaries")))
        }
        assertEquals(HttpStatusCode.OK, ren.status)
        assertTrue(virtualFolders.contains("Documentaries / Season 1"))

        // Delete empty parent removes parent and empty child
        val del = client.delete("/api/media/folders?name=Documentaries") { header(HttpHeaders.Cookie, cookie) }
        assertEquals(HttpStatusCode.OK, del.status)
        assertTrue(virtualFolders.isEmpty())
    }

    private suspend fun io.ktor.server.testing.ApplicationTestBuilder.pairClient(
        auth: AuthManager,
        name: String,
        type: String,
    ): Pair<PairedDeviceSummary, String> {
        val challenge = auth.issuePairingChallenge()
        val resp = client.post("/api/device/pair") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(PairDeviceRequest(challenge.token, name, type)))
        }
        assertEquals(HttpStatusCode.OK, resp.status)
        val summary = json.decodeFromString<PairedDeviceSummary>(resp.bodyAsText())
        val cookiePair = resp.headers[HttpHeaders.SetCookie]!!.substringBefore(';')
        return summary to cookiePair
    }

    private class FakeMediaRepo(
        private val items: List<MediaItem>,
        private val codecMap: Map<String, MediaCodecInfo> = emptyMap(),
    ) : MediaRepository {
        override fun listMedia(): List<MediaItem> = items
        override fun getMedia(id: String): MediaItem? = items.firstOrNull { it.id == id }
        override fun getCodecInfo(id: String): MediaCodecInfo? = codecMap[id]
        override fun openStream(id: String): MediaStreamHandle? {
            val item = getMedia(id) ?: return null
            val bytes = ByteArray(item.fileSize.toInt()) { i -> (i and 0xFF).toByte() }
            return object : MediaStreamHandle {
                private var pos = 0
                override fun seek(position: Long) { pos = position.toInt() }
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    if (pos >= bytes.size) return -1
                    val n = minOf(length, bytes.size - pos)
                    System.arraycopy(bytes, pos, buffer, offset, n)
                    pos += n
                    return n
                }
                override fun close() {}
            }
        }
    }
}
