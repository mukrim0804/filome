package com.filome.app.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafSubtitleMatchingTest {

    @Test
    fun `matchSidecarScore matches exact basename case-insensitively with spaces and special chars`() {
        val video = "[Course.2026] Distributed Systems - S01E13 (1080p Lecture x265).mkv"
        val exactSrt = "[course.2026] distributed systems - s01e13 (1080p lecture x265).SRT"

        assertEquals(0, SafSubtitleRepository.matchSidecarScore(video, exactSrt))
    }

    @Test
    fun `matchSidecarScore handles URL-encoded filenames and language suffixes in priority order`() {
        val video = "My%20Favorite+Movie.mp4"
        assertEquals(0, SafSubtitleRepository.matchSidecarScore(video, "My Favorite+Movie.srt"))

        val baseVideo = "Open Cinema (2026).mkv"
        val exact = SafSubtitleRepository.matchSidecarScore(baseVideo, "Open Cinema (2026).srt")!!
        val dotLang = SafSubtitleRepository.matchSidecarScore(baseVideo, "Open Cinema (2026).id.srt")!!
        val underLang = SafSubtitleRepository.matchSidecarScore(baseVideo, "Open Cinema (2026)_en.vtt")!!
        val hyphenLang = SafSubtitleRepository.matchSidecarScore(baseVideo, "Open Cinema (2026) - Indo.ass")!!

        assertTrue(exact < dotLang)
        assertTrue(dotLang < underLang)
        assertTrue(underLang < hyphenLang)
    }

    @Test
    fun `matchSidecarScore rejects unrelated episodes and sequel numbers`() {
        assertNull(SafSubtitleRepository.matchSidecarScore("Episode 1.mkv", "Episode 10.srt"))
        assertNull(SafSubtitleRepository.matchSidecarScore("Movie.mkv", "Movie 2.srt"))
        assertNull(SafSubtitleRepository.matchSidecarScore("Movie.mkv", "Movie - 2.srt"))
        assertNull(SafSubtitleRepository.matchSidecarScore("Movie.mkv", "Movie.txt"))
    }

    @Test
    fun `deriveParentDocumentId handles nested subfolders, tree roots, and storage roots`() {
        assertEquals(
            "primary:Download/Movies/Season 1",
            SafSubtitleRepository.deriveParentDocumentId(
                treeDocId = "primary:Download/Movies",
                fileDocId = "primary:Download/Movies/Season 1/ep01.mkv",
            ),
        )
        assertEquals(
            "primary:Download/Movies",
            SafSubtitleRepository.deriveParentDocumentId(
                treeDocId = "primary:Download/Movies",
                fileDocId = "primary:Download/Movies/ep01.mkv",
            ),
        )
        assertEquals(
            "primary:",
            SafSubtitleRepository.deriveParentDocumentId(
                treeDocId = "primary:",
                fileDocId = "primary:ep01.mkv",
            ),
        )
    }

    @Test
    fun `decodeSubtitleBytes handles UTF-8 BOM, UTF-16LE BOM, and Windows-1252 fallback`() {
        val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Halo dunia".toByteArray(Charsets.UTF_8)
        assertEquals("Halo dunia", SafSubtitleRepository.decodeSubtitleBytes(utf8Bom))

        val utf16Le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Sub".toByteArray(Charsets.UTF_16LE)
        assertEquals("Sub", SafSubtitleRepository.decodeSubtitleBytes(utf16Le))

        // Invalid UTF-8 sequence (0xE9 = 'é' in Windows-1252) falls back cleanly instead of throwing
        val win1252 = byteArrayOf('C'.code.toByte(), 'a'.code.toByte(), 'f'.code.toByte(), 0xE9.toByte())
        assertEquals("Café", SafSubtitleRepository.decodeSubtitleBytes(win1252))
    }
}
