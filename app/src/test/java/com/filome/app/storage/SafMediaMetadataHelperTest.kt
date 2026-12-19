package com.filome.app.storage

import com.filome.server.media.MediaFolderIndexer
import com.filome.server.media.MediaIdValidator
import com.filome.server.storage.FilomeSchema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SafMediaMetadataHelperTest {
    @Test
    fun `generated SAF media id is deterministic and passes MediaIdValidator`() {
        val uri = "content://com.android.externalstorage.documents/document/primary%3AMovies%2FSampleClip.mkv"
        val id1 = MediaFolderIndexer.generateMediaId(uri)
        val id2 = MediaFolderIndexer.generateMediaId(uri)

        assertEquals(id1, id2)
        assertEquals(16, id1.length)
        assertTrue(MediaIdValidator.isValid(id1))
    }

    @Test
    fun `resolveMimeType falls back to container extension when SAF reports generic octet-stream`() {
        assertEquals("video/x-matroska", MediaFolderIndexer.resolveMimeType("application/octet-stream", "Movie.MKV"))
        assertEquals("video/mp4", MediaFolderIndexer.resolveMimeType(null, "clip.mp4"))
        assertEquals("video/webm", MediaFolderIndexer.resolveMimeType("video/webm", "clip.unknown"))
    }

    @Test
    fun `SQLite schema exposes database constants and all 4 MVP tables plus saf_roots`() {
        assertEquals("filome.db", FilomeSchema.DATABASE_NAME)
        assertEquals(3, FilomeSchema.DATABASE_VERSION)
        assertEquals(4, FilomeSchema.MIGRATE_V1_TO_V2.size)
        assertEquals(1, FilomeSchema.MIGRATE_V2_TO_V3.size)
        assertTrue(FilomeSchema.CREATE_STATEMENTS.size >= 13)
    }

    @Test
    fun `distinct SAF root folders stay separated by original folder name instead of merging into movies`() {
        val rootA = SafTreeScanner.normalizeRootFolderName("Documentary Series")
        val rootB = SafTreeScanner.normalizeRootFolderName("Course Lectures")
        val docs = listOf(
            com.filome.server.media.ScannedDocument("content://saf/a/1", rootA, "S01E01.mkv", 1000L, "video/x-matroska"),
            com.filome.server.media.ScannedDocument("content://saf/b/1", rootB, "Ep 1.mkv", 1000L, "video/x-matroska"),
            com.filome.server.media.ScannedDocument("content://saf/b/2", "$rootB/Season 2", "Ep 1.mkv", 1000L, "video/x-matroska"),
        )
        val catalog = MediaFolderIndexer.buildCatalogResponse(MediaFolderIndexer.index(docs).map { it.item })
        assertEquals(0, catalog.movies.size)
        assertEquals(
            listOf("Course Lectures", "Course Lectures / Season 2", "Documentary Series"),
            catalog.series.map { it.name },
        )
        assertEquals("", SafTreeScanner.normalizeRootFolderName(".hidden"))
    }
}
