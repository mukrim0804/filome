package com.filome.app.ui.screens

import com.filome.server.model.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResumeContextFilterTest {

    private fun item(id: String, seriesName: String?): MediaItem = MediaItem(
        id = id,
        title = id,
        fileName = "$id.mkv",
        mimeType = "video/x-matroska",
        fileSize = 1_000L,
        seriesName = seriesName,
    )

    @Test
    fun `root returns global items, movies returns movies bucket, and folder filters strictly to subtree`() {
        val movie1 = item("m1", null)
        val s1ep1 = item("s1e1", "Documentary Series / S1")
        val s2ep1 = item("s2e1", "Documentary Series / S2")
        val other = item("o1", "Travel Vlog")
        val all = listOf(movie1, s1ep1, s2ep1, other)
        val movies = listOf(movie1)

        // Root (null) -> global across all folders
        assertEquals(listOf("m1", "s1e1", "s2e1", "o1"), filterItemsForResumeContext(all, movies, null).map { it.id })

        // Movies bucket -> only movies
        assertEquals(listOf("m1"), filterItemsForResumeContext(all, movies, MOVIES_BUCKET_KEY).map { it.id })

        // Parent folder -> includes nested subfolders, excludes unrelated folders
        assertEquals(
            listOf("s1e1", "s2e1"),
            filterItemsForResumeContext(all, movies, "Documentary Series").map { it.id },
        )

        // Specific leaf folder -> strictly scoped to that folder
        assertEquals(
            listOf("s2e1"),
            filterItemsForResumeContext(all, movies, "Documentary Series / S2").map { it.id },
        )

        // Empty folder -> returns empty list so Last Play hides
        assertTrue(filterItemsForResumeContext(all, movies, "Empty Folder").isEmpty())
    }
}
