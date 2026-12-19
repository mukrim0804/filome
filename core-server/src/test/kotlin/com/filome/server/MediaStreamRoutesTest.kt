package com.filome.server

import com.filome.server.api.configureFilomeServer
import com.filome.server.media.FileMediaStreamHandle
import com.filome.server.media.MediaRepository
import com.filome.server.media.MediaStreamHandle
import com.filome.server.model.ApiErrorResponse
import com.filome.server.model.MediaItem
import com.filome.server.model.MediaListResponse
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MediaStreamRoutesTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `BE-01 full stream without Range header returns 200 OK with Accept-Ranges and exact bytes`() = testApplication {
        val payload = ByteArray(4096) { i -> ((i * 31 + 7) and 0xFF).toByte() }
        val tempFile = createTempMediaFile("sample-video.mp4", payload)
        try {
            val repo = TestFileMediaRepository(
                mapOf(
                    "vid_01" to TestMediaEntry(
                        item = MediaItem(
                            id = "vid_01",
                            title = "Sample Video",
                            fileName = "sample-video.mp4",
                            fileSize = payload.size.toLong(),
                            mimeType = "video/mp4",
                            lastModifiedMs = 1_700_000_000_000L,
                        ),
                        file = tempFile,
                    ),
                ),
            )
            application {
                configureFilomeServer(ServerConfig(), mediaRepository = repo)
            }

            val response = client.get("/api/media/vid_01/stream")
            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals("bytes", response.headers[HttpHeaders.AcceptRanges])
            assertEquals(payload.size.toString(), response.headers[HttpHeaders.ContentLength])
            assertEquals("video/mp4", response.headers[HttpHeaders.ContentType])
            assertNotNull(response.headers[HttpHeaders.ETag])
            assertContentEquals(payload, response.bodyAsBytes())
            assertTrue(repo.allHandlesClosed(), "All opened stream handles must be closed")
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun `BE-02 explicit byte Range returns 206 Partial Content with exact Content-Range and slice`() = testApplication {
        val payload = ByteArray(2048) { i -> (i and 0xFF).toByte() }
        val tempFile = createTempMediaFile("episode-01.mp4", payload)
        try {
            val repo = TestFileMediaRepository(
                mapOf(
                    "ep_01" to TestMediaEntry(
                        item = MediaItem(
                            id = "ep_01",
                            title = "Episode 1",
                            fileName = "episode-01.mp4",
                            fileSize = payload.size.toLong(),
                            mimeType = "video/mp4",
                        ),
                        file = tempFile,
                    ),
                ),
            )
            application {
                configureFilomeServer(ServerConfig(), mediaRepository = repo)
            }

            val response = client.get("/api/media/ep_01/stream") {
                header(HttpHeaders.Range, "bytes=100-199")
            }

            assertEquals(HttpStatusCode.PartialContent, response.status)
            assertEquals("bytes", response.headers[HttpHeaders.AcceptRanges])
            assertEquals("bytes 100-199/2048", response.headers[HttpHeaders.ContentRange])
            assertEquals("100", response.headers[HttpHeaders.ContentLength])
            assertEquals("video/mp4", response.headers[HttpHeaders.ContentType])
            assertContentEquals(payload.copyOfRange(100, 200), response.bodyAsBytes())
            assertTrue(repo.allHandlesClosed())
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun `BE-03 open-ended, clamped past-EOF, and suffix byte ranges return RFC-compliant 206`() = testApplication {
        val payload = ByteArray(1000) { i -> ((i * 13) and 0xFF).toByte() }
        val tempFile = createTempMediaFile("clip.mkv", payload)
        try {
            val repo = TestFileMediaRepository(
                mapOf(
                    "clip_1" to TestMediaEntry(
                        item = MediaItem(
                            id = "clip_1",
                            title = "Clip",
                            fileName = "clip.mkv",
                            fileSize = payload.size.toLong(),
                            mimeType = "video/x-matroska",
                        ),
                        file = tempFile,
                    ),
                ),
            )
            application {
                configureFilomeServer(ServerConfig(), mediaRepository = repo)
            }

            // Open-ended range: bytes=600-
            val openEnded = client.get("/api/media/clip_1/stream") {
                header(HttpHeaders.Range, "bytes=600-")
            }
            assertEquals(HttpStatusCode.PartialContent, openEnded.status)
            assertEquals("bytes 600-999/1000", openEnded.headers[HttpHeaders.ContentRange])
            assertEquals("400", openEnded.headers[HttpHeaders.ContentLength])
            assertContentEquals(payload.copyOfRange(600, 1000), openEnded.bodyAsBytes())

            // End past EOF gets clamped to fileSize - 1: bytes=900-999999
            val clamped = client.get("/api/media/clip_1/stream") {
                header(HttpHeaders.Range, "bytes=900-999999")
            }
            assertEquals(HttpStatusCode.PartialContent, clamped.status)
            assertEquals("bytes 900-999/1000", clamped.headers[HttpHeaders.ContentRange])
            assertEquals("100", clamped.headers[HttpHeaders.ContentLength])
            assertContentEquals(payload.copyOfRange(900, 1000), clamped.bodyAsBytes())

            // Suffix range: bytes=-128 (last 128 bytes)
            val suffix = client.get("/api/media/clip_1/stream") {
                header(HttpHeaders.Range, "bytes=-128")
            }
            assertEquals(HttpStatusCode.PartialContent, suffix.status)
            assertEquals("bytes 872-999/1000", suffix.headers[HttpHeaders.ContentRange])
            assertEquals("128", suffix.headers[HttpHeaders.ContentLength])
            assertContentEquals(payload.copyOfRange(872, 1000), suffix.bodyAsBytes())

            // Suffix larger than file size clamps to full file [0..999]
            val largeSuffix = client.get("/api/media/clip_1/stream") {
                header(HttpHeaders.Range, "bytes=-5000")
            }
            assertEquals(HttpStatusCode.PartialContent, largeSuffix.status)
            assertEquals("bytes 0-999/1000", largeSuffix.headers[HttpHeaders.ContentRange])
            assertEquals("1000", largeSuffix.headers[HttpHeaders.ContentLength])
            assertContentEquals(payload, largeSuffix.bodyAsBytes())

            assertTrue(repo.allHandlesClosed())
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun `BE-04 unsatisfiable or malformed Range returns 416 with Content-Range bytes star slash size`() = testApplication {
        val payload = ByteArray(512) { it.toByte() }
        val nonEmptyFile = createTempMediaFile("small.mp4", payload)
        val emptyFile = createTempMediaFile("empty.mp4", ByteArray(0))
        try {
            val repo = TestFileMediaRepository(
                mapOf(
                    "small" to TestMediaEntry(
                        item = MediaItem("small", "Small", "small.mp4", 512L, "video/mp4"),
                        file = nonEmptyFile,
                    ),
                    "empty" to TestMediaEntry(
                        item = MediaItem("empty", "Empty", "empty.mp4", 0L, "video/mp4"),
                        file = emptyFile,
                    ),
                ),
            )
            application {
                configureFilomeServer(ServerConfig(), mediaRepository = repo)
            }

            val invalidRanges = listOf(
                "bytes=512-",
                "bytes=1000-2000",
                "bytes=300-100",
                "bytes=-0",
                "bytes=abc-def",
                "bytes=-",
                "items=0-10",
            )
            for (headerValue in invalidRanges) {
                val response = client.get("/api/media/small/stream") {
                    header(HttpHeaders.Range, headerValue)
                }
                assertEquals(
                    HttpStatusCode.RequestedRangeNotSatisfiable,
                    response.status,
                    "Expected 416 for Range: $headerValue",
                )
                assertEquals("bytes */512", response.headers[HttpHeaders.ContentRange])
                assertEquals("bytes", response.headers[HttpHeaders.AcceptRanges])
            }

            // Empty file: range must return 416 with bytes */0, while non-range returns 200 with length 0
            val emptyRangeResp = client.get("/api/media/empty/stream") {
                header(HttpHeaders.Range, "bytes=0-0")
            }
            assertEquals(HttpStatusCode.RequestedRangeNotSatisfiable, emptyRangeResp.status)
            assertEquals("bytes */0", emptyRangeResp.headers[HttpHeaders.ContentRange])

            val emptyFullResp = client.get("/api/media/empty/stream")
            assertEquals(HttpStatusCode.OK, emptyFullResp.status)
            assertEquals("0", emptyFullResp.headers[HttpHeaders.ContentLength])
            assertEquals(0, emptyFullResp.bodyAsBytes().size)
            assertEquals(0, repo.openCount.get(), "416 and 0-byte responses must not open stream handles")
        } finally {
            nonEmptyFile.delete()
            emptyFile.delete()
        }
    }

    @Test
    fun `BE-05 HEAD stream returns metadata headers with empty body and zero stream opens`() = testApplication {
        val payload = ByteArray(8192) { it.toByte() }
        val tempFile = createTempMediaFile("movie.mp4", payload)
        try {
            val repo = TestFileMediaRepository(
                mapOf(
                    "mov_1" to TestMediaEntry(
                        item = MediaItem("mov_1", "Movie", "movie.mp4", payload.size.toLong(), "video/mp4"),
                        file = tempFile,
                    ),
                ),
            )
            application {
                configureFilomeServer(ServerConfig(), mediaRepository = repo)
            }

            val headFull = client.head("/api/media/mov_1/stream")
            assertEquals(HttpStatusCode.OK, headFull.status)
            assertEquals("bytes", headFull.headers[HttpHeaders.AcceptRanges])
            assertEquals("8192", headFull.headers[HttpHeaders.ContentLength])
            assertEquals("video/mp4", headFull.headers[HttpHeaders.ContentType])
            assertEquals(0, headFull.bodyAsBytes().size)

            val headPartial = client.head("/api/media/mov_1/stream") {
                header(HttpHeaders.Range, "bytes=1024-2047")
            }
            assertEquals(HttpStatusCode.PartialContent, headPartial.status)
            assertEquals("bytes 1024-2047/8192", headPartial.headers[HttpHeaders.ContentRange])
            assertEquals("1024", headPartial.headers[HttpHeaders.ContentLength])
            assertEquals(0, headPartial.bodyAsBytes().size)

            assertEquals(0, repo.openCount.get(), "HEAD requests must never open file descriptors")
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun `BE-06 unknown media returns 404 JSON, traversal IDs are rejected, and metadata leaks no file paths`() = testApplication {
        val tempFile = createTempMediaFile("secret-movie.mp4", ByteArray(64) { 1 })
        try {
            val repo = TestFileMediaRepository(
                mapOf(
                    "safe_id-123" to TestMediaEntry(
                        item = MediaItem("safe_id-123", "Safe Movie", "secret-movie.mp4", 64L, "video/mp4"),
                        file = tempFile,
                    ),
                ),
            )
            application {
                configureFilomeServer(ServerConfig(), mediaRepository = repo)
            }

            // List & single metadata expose only safe catalog data (no raw filesystem paths)
            val listResp = client.get("/api/media")
            assertEquals(HttpStatusCode.OK, listResp.status)
            val listText = listResp.bodyAsText()
            assertFalse(listText.contains(tempFile.parent ?: "nonexistent"), "Response must not leak local directory paths")
            val listPayload = json.decodeFromString<MediaListResponse>(listText)
            assertEquals(1, listPayload.total)
            assertEquals("safe_id-123", listPayload.items.single().id)

            val metaResp = client.get("/api/media/safe_id-123")
            assertEquals(HttpStatusCode.OK, metaResp.status)
            assertEquals("Safe Movie", json.decodeFromString<MediaItem>(metaResp.bodyAsText()).title)

            // Unknown valid ID -> 404 JSON
            val missingResp = client.get("/api/media/does_not_exist/stream")
            assertEquals(HttpStatusCode.NotFound, missingResp.status)
            val missingError = json.decodeFromString<ApiErrorResponse>(missingResp.bodyAsText())
            assertEquals("media_not_found", missingError.error)

            // Encoded path traversal & illegal characters -> 400 Bad Request
            val traversalIds = listOf(
                "..%2F..%2Fetc%2Fpasswd",
                "..%5Csecret",
                "foo%20bar",
                "bad.id",
            )
            for (badId in traversalIds) {
                val resp = client.get("/api/media/$badId/stream")
                assertEquals(
                    HttpStatusCode.BadRequest,
                    resp.status,
                    "Expected 400 Bad Request for malformed/traversal media id: $badId",
                )
                val err = json.decodeFromString<ApiErrorResponse>(resp.bodyAsText())
                assertEquals("invalid_media_id", err.error)
            }

            assertEquals(0, repo.openCount.get(), "Rejected requests must never open any stream handle")
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun `BE-07 zero-copy 64-bit Range seek beyond 2 GiB reads only requested bytes with bounded buffer`() = testApplication {
        val virtualSize = 4L * 1024L * 1024L * 1024L // 4 GiB (> Int.MAX_VALUE)
        val seekOffset = 3L * 1024L * 1024L * 1024L  // 3 GiB
        val sliceLen = 1024L
        val endOffset = seekOffset + sliceLen - 1L

        val spyHandle = VirtualLargeMediaHandle(virtualSize)
        val repo = object : MediaRepository {
            private val item = MediaItem(
                id = "big4gb",
                title = "4GB Movie",
                fileName = "big4gb.mp4",
                fileSize = virtualSize,
                mimeType = "video/mp4",
            )

            override fun listMedia(): List<MediaItem> = listOf(item)
            override fun getMedia(id: String): MediaItem? = if (id == item.id) item else null
            override fun openStream(id: String): MediaStreamHandle? = if (id == item.id) spyHandle else null
        }

        application {
            configureFilomeServer(ServerConfig(), mediaRepository = repo)
        }

        val response = client.get("/api/media/big4gb/stream") {
            header(HttpHeaders.Range, "bytes=$seekOffset-$endOffset")
        }

        assertEquals(HttpStatusCode.PartialContent, response.status)
        assertEquals("bytes $seekOffset-$endOffset/$virtualSize", response.headers[HttpHeaders.ContentRange])
        assertEquals(sliceLen.toString(), response.headers[HttpHeaders.ContentLength])

        val body = response.bodyAsBytes()
        assertEquals(sliceLen.toInt(), body.size)
        val expected = ByteArray(sliceLen.toInt()) { i -> (((seekOffset + i) * 17L) and 0xFFL).toByte() }
        assertContentEquals(expected, body)

        // Prove true zero-copy O(1) seek and bounded chunk reads (no full-file buffering)
        assertEquals(seekOffset, spyHandle.lastSeekPosition.get())
        assertEquals(sliceLen, spyHandle.totalBytesRead.get())
        assertTrue(spyHandle.maxReadRequest.get() <= 64 * 1024, "Read buffer must stay bounded <= 64 KiB")
        assertTrue(spyHandle.closed.get(), "Stream handle must be closed after response completes")
    }

    @Test
    fun `BE-08 multi-chunk file streaming and concurrent range seeks stay byte-exact and close all handles`() = testApplication {
        val totalSize = 300 * 1024 + 137 // > 4x 64 KiB chunks with uneven tail
        val payload = ByteArray(totalSize) { i -> ((i * 73 + 19) and 0xFF).toByte() }
        val expectedSha256 = sha256(payload)
        val tempFile = createTempMediaFile("multichunk.mp4", payload)

        try {
            val repo = TestFileMediaRepository(
                mapOf(
                    "chunk_vid" to TestMediaEntry(
                        item = MediaItem("chunk_vid", "Multi Chunk", "multichunk.mp4", totalSize.toLong(), "video/mp4"),
                        file = tempFile,
                    ),
                ),
            )
            application {
                configureFilomeServer(ServerConfig(), mediaRepository = repo)
            }

            // Full multi-chunk download SHA-256 verification
            val fullResponse = client.get("/api/media/chunk_vid/stream")
            assertEquals(HttpStatusCode.OK, fullResponse.status)
            assertEquals(expectedSha256, sha256(fullResponse.bodyAsBytes()))

            // Concurrent range seeks across multiple offsets (simulating browser scrub + multi-device)
            val ranges = listOf(
                0L to 65_535L,
                65_536L to 140_000L,
                140_001L to 250_000L,
                250_001L to (totalSize - 1).toLong(),
                12_345L to 98_765L,
            )
            coroutineScope {
                ranges.map { (start, end) ->
                    async {
                        val resp = client.get("/api/media/chunk_vid/stream") {
                            header(HttpHeaders.Range, "bytes=$start-$end")
                        }
                        assertEquals(HttpStatusCode.PartialContent, resp.status)
                        assertEquals("bytes $start-$end/$totalSize", resp.headers[HttpHeaders.ContentRange])
                        assertContentEquals(
                            payload.copyOfRange(start.toInt(), end.toInt() + 1),
                            resp.bodyAsBytes(),
                        )
                    }
                }.awaitAll()
            }

            assertEquals(1 + ranges.size, repo.openCount.get())
            assertTrue(repo.allHandlesClosed(), "Every concurrent FileChannel handle must be closed")
        } finally {
            tempFile.delete()
        }
    }

    private fun createTempMediaFile(name: String, bytes: ByteArray): File {
        val file = Files.createTempFile("filome-test-", "-$name").toFile()
        file.writeBytes(bytes)
        return file
    }

    private fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private data class TestMediaEntry(
        val item: MediaItem,
        val file: File,
    )

    private class TestFileMediaRepository(
        private val entries: Map<String, TestMediaEntry>,
    ) : MediaRepository {
        val openCount = AtomicInteger(0)
        private val openedHandles = CopyOnWriteArrayList<TrackingHandle>()

        override fun listMedia(): List<MediaItem> = entries.values.map { it.item }
        override fun getMedia(id: String): MediaItem? = entries[id]?.item
        override fun openStream(id: String): MediaStreamHandle? {
            val file = entries[id]?.file ?: return null
            openCount.incrementAndGet()
            val handle = TrackingHandle(FileMediaStreamHandle(file))
            openedHandles.add(handle)
            return handle
        }

        fun allHandlesClosed(): Boolean = openedHandles.all { it.closed.get() }
    }

    private class TrackingHandle(
        private val delegate: MediaStreamHandle,
    ) : MediaStreamHandle {
        val closed = AtomicBoolean(false)

        override fun seek(position: Long) = delegate.seek(position)
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = delegate.read(buffer, offset, length)
        override fun close() {
            closed.set(true)
            delegate.close()
        }
    }

    private class VirtualLargeMediaHandle(
        private val totalSize: Long,
    ) : MediaStreamHandle {
        private var position: Long = 0L
        val lastSeekPosition = AtomicLong(-1L)
        val totalBytesRead = AtomicLong(0L)
        val maxReadRequest = AtomicInteger(0)
        val closed = AtomicBoolean(false)

        override fun seek(position: Long) {
            this.position = position
            lastSeekPosition.set(position)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (position >= totalSize) return -1
            maxReadRequest.accumulateAndGet(length, ::maxOf)
            val count = minOf(length.toLong(), totalSize - position).toInt()
            for (i in 0 until count) {
                buffer[offset + i] = (((position + i) * 17L) and 0xFFL).toByte()
            }
            position += count.toLong()
            totalBytesRead.addAndGet(count.toLong())
            return count
        }

        override fun close() {
            closed.set(true)
        }
    }
}
