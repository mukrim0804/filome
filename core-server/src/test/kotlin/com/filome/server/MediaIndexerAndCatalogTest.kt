package com.filome.server

import com.filome.server.api.configureFilomeServer
import com.filome.server.media.MediaFolderIndexer
import com.filome.server.media.MediaIdValidator
import com.filome.server.media.MediaRepository
import com.filome.server.media.MediaStreamHandle
import com.filome.server.media.NaturalSortComparator
import com.filome.server.media.ScannedDocument
import com.filome.server.model.MediaItem
import com.filome.server.model.MediaListResponse
import com.filome.server.storage.FilomeSchema
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaIndexerAndCatalogTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `natural sort orders episodes numerically, case-insensitively, and handles huge numbers`() {
        val unsorted = listOf(
            "Ep 10.mkv",
            "Ep 2.mkv",
            "ep 1.mkv",
            "Ep 100.mkv",
            "Ep 9.mkv",
            "Ep 20.mkv",
            "Ep 02.mkv",
        )
        val sorted = unsorted.sortedWith(NaturalSortComparator)
        assertEquals(
            listOf(
                "ep 1.mkv",
                "Ep 2.mkv",
                "Ep 02.mkv",
                "Ep 9.mkv",
                "Ep 10.mkv",
                "Ep 20.mkv",
                "Ep 100.mkv",
            ),
            sorted,
        )

        val seasonEpisodes = listOf("S02E01.mp4", "S01E10.mp4", "S01E02.mp4", "S01E01.mp4")
        assertEquals(
            listOf("S01E01.mp4", "S01E02.mp4", "S01E10.mp4", "S02E01.mp4"),
            seasonEpisodes.sortedWith(NaturalSortComparator),
        )

        // Numbers exceeding 64-bit Long.MAX_VALUE must compare numerically without throwing
        val huge = listOf("clip_10000000000000000000000000.mp4", "clip_9999999999999999999999999.mp4")
        assertEquals(
            listOf("clip_9999999999999999999999999.mp4", "clip_10000000000000000000000000.mp4"),
            huge.sortedWith(NaturalSortComparator),
        )

        // Verify strict antisymmetry for every pair
        for (a in sorted) {
            for (b in sorted) {
                val ab = NaturalSortComparator.compare(a, b)
                val ba = NaturalSortComparator.compare(b, a)
                assertEquals(
                    Integer.signum(ab),
                    -Integer.signum(ba),
                    "Antisymmetry violated for '$a' vs '$b'",
                )
            }
        }
    }

    @Test
    fun `folder indexer groups subfolders as series, naturally sorts episodes, and filters non-media and hidden files`() {
        val docs = listOf(
            // Root-level standalone videos
            ScannedDocument("content://saf/doc/movie2", "", "Open Film Part 2.mp4", 2_000_000L, "video/mp4"),
            ScannedDocument("content://saf/doc/movie1", "", "Open Film Part 1.mp4", 1_500_000L, "video/mp4"),
            // Subfolder series with out-of-order episodes
            ScannedDocument("content://saf/doc/bb10", "Course Lectures", "Ep 10.mkv", 500_000L, "application/octet-stream"),
            ScannedDocument("content://saf/doc/bb2", "Course Lectures", "Ep 2.mkv", 480_000L, null),
            ScannedDocument("content://saf/doc/bb1", "Course Lectures", "Ep 1.mkv", 490_000L, "video/x-matroska"),
            // Nested season folder
            ScannedDocument("content://saf/doc/an2", "Archive/Season 2", "Episode 1.mp4", 300_000L, "video/mp4"),
            ScannedDocument("content://saf/doc/an1", "Archive/Season 1", "Episode 12.mp4", 310_000L, "video/mp4"),
            // Non-media files and hidden files/folders must be excluded
            ScannedDocument("content://saf/doc/sub1", "Course Lectures", "Ep 1.srt", 12_000L, "application/x-subrip"),
            ScannedDocument("content://saf/doc/poster", "Course Lectures", "poster.jpg", 45_000L, "image/jpeg"),
            ScannedDocument("content://saf/doc/hiddenfile", "Course Lectures", ".Ep 3.mkv", 400_000L, "video/x-matroska"),
            ScannedDocument("content://saf/doc/hiddenfolder", ".thumbnails", "cache.mp4", 10_000L, "video/mp4"),
            ScannedDocument("content://saf/doc/negsize", "", "broken.mp4", -1L, "video/mp4"),
        )

        val indexed = MediaFolderIndexer.index(docs)
        assertEquals(7, indexed.size)

        // All generated IDs must be valid, deterministic, and opaque
        for (rec in indexed) {
            assertTrue(MediaIdValidator.isValid(rec.item.id), "Invalid id: ${rec.item.id}")
            assertEquals(MediaFolderIndexer.generateMediaId(rec.fileReference), rec.item.id)
        }

        // MIME fallback on MKV
        val bbEp2 = indexed.first { it.item.fileName == "Ep 2.mkv" }.item
        assertEquals("video/x-matroska", bbEp2.mimeType)
        assertEquals("Ep 2", bbEp2.title)
        assertEquals("Course Lectures", bbEp2.seriesName)

        val catalog = MediaFolderIndexer.buildCatalogResponse(indexed.map { it.item })
        assertEquals(7, catalog.total)
        assertEquals(listOf("Open Film Part 1", "Open Film Part 2"), catalog.movies.map { it.title })
        assertTrue(catalog.movies.all { it.seriesName == null })

        assertEquals(
            listOf("Archive / Season 1", "Archive / Season 2", "Course Lectures"),
            catalog.series.map { it.name },
        )
        val bbSeries = catalog.series.first { it.name == "Course Lectures" }
        assertEquals(3, bbSeries.episodeCount)
        assertEquals(listOf("Ep 1", "Ep 2", "Ep 10"), bbSeries.episodes.map { it.title })
    }

    @Test
    fun `GET api media returns grouped series and movies, supports series filter, and leaks no SAF URIs`() = testApplication {
        val docs = listOf(
            ScannedDocument("content://com.android.externalstorage/tree/primary:Movies/doc/m1", "", "Keynote Talk.mp4", 1024L, "video/mp4"),
            ScannedDocument("content://com.android.externalstorage/tree/primary:Movies/doc/s10", "Tech Series", "S01E10.mkv", 2048L, "video/x-matroska"),
            ScannedDocument("content://com.android.externalstorage/tree/primary:Movies/doc/s2", "Tech Series", "S01E02.mkv", 2048L, "video/x-matroska"),
        )
        val indexed = MediaFolderIndexer.index(docs)
        val repo = object : MediaRepository {
            override fun listMedia(): List<MediaItem> = indexed.map { it.item }
            override fun getMedia(id: String): MediaItem? = indexed.firstOrNull { it.item.id == id }?.item
            override fun openStream(id: String): MediaStreamHandle? = null
        }

        application {
            configureFilomeServer(ServerConfig(), mediaRepository = repo)
        }

        val fullResp = client.get("/api/media")
        assertEquals(HttpStatusCode.OK, fullResp.status)
        val fullText = fullResp.bodyAsText()
        assertFalse(fullText.contains("content://"), "API response must never leak SAF content:// URIs")

        val catalog = json.decodeFromString<MediaListResponse>(fullText)
        assertEquals(3, catalog.total)
        assertEquals(1, catalog.movies.size)
        assertEquals("Keynote Talk", catalog.movies.single().title)
        assertNull(catalog.movies.single().seriesName)
        assertEquals(1, catalog.series.size)
        assertEquals("Tech Series", catalog.series.single().name)
        assertEquals(listOf("S01E02", "S01E10"), catalog.series.single().episodes.map { it.title })

        // Filtered query: /api/media?series=Tech Series
        val filteredResp = client.get("/api/media?series=Tech%20Series")
        assertEquals(HttpStatusCode.OK, filteredResp.status)
        val filtered = json.decodeFromString<MediaListResponse>(filteredResp.bodyAsText())
        assertEquals(2, filtered.total)
        assertEquals(0, filtered.movies.size)
        assertEquals(1, filtered.series.size)
        assertEquals(listOf("S01E02", "S01E10"), filtered.items.map { it.title })
    }

    @Test
    fun `SQLite schema defines all 4 MVP tables, saf_roots, FK cascades, CHECK constraints, and FK indexes`() {
        val ddl = FilomeSchema.CREATE_STATEMENTS.joinToString("\n")
        assertTrue(ddl.contains("CREATE TABLE IF NOT EXISTS media"), "Missing media table")
        assertTrue(ddl.contains("CREATE TABLE IF NOT EXISTS watch_progress"), "Missing watch_progress table")
        assertTrue(ddl.contains("CREATE TABLE IF NOT EXISTS devices"), "Missing devices table")
        assertTrue(ddl.contains("CREATE TABLE IF NOT EXISTS playback_sessions"), "Missing playback_sessions table")
        assertTrue(ddl.contains("CREATE TABLE IF NOT EXISTS saf_roots"), "Missing saf_roots table")

        // Foreign keys with cascade and explicit FK indexes
        assertTrue(ddl.contains("REFERENCES media(id) ON DELETE CASCADE"))
        assertTrue(ddl.contains("REFERENCES devices(id) ON DELETE CASCADE"))
        assertTrue(ddl.contains("CREATE INDEX IF NOT EXISTS idx_watch_progress_media_id"))
        assertTrue(ddl.contains("CREATE INDEX IF NOT EXISTS idx_playback_sessions_media_id"))
        assertTrue(ddl.contains("CREATE INDEX IF NOT EXISTS idx_playback_sessions_device_id"))
        assertTrue(ddl.contains("CREATE INDEX IF NOT EXISTS idx_media_series_name"))
        assertTrue(ddl.contains("CHECK (status IN ('playing', 'paused', 'closed'))"))
    }

    @Test
    fun `normalizeFolderPath canonicalizes nested paths with slashes and skips hidden segments`() {
        assertEquals("Documentary Series / Season 1", MediaFolderIndexer.normalizeFolderPath("Documentary Series/Season 1"))
        assertEquals("Documentary Series / Season 2", MediaFolderIndexer.normalizeFolderPath("  Documentary Series \\ Season 2 / "))
        assertEquals("Archive / Workshop / Module 1", MediaFolderIndexer.normalizeFolderPath("Archive / / Workshop\\Module 1"))
        assertNull(MediaFolderIndexer.normalizeFolderPath("   / .hidden /  "))
    }
}
