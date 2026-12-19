package com.filome.app.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmTimelineAlignerTest {

    @Test
    fun `trims exact pre-roll frames when packet straddles seek timestamp`() {
        // 48 kHz stereo 16-bit = 4 bytes/frame -> 10ms = 480 frames = 1920 bytes
        val buffer = ByteArray(1920) { idx -> ((idx % 127) + 1).toByte() }
        // Packet starts 5ms before startUs -> should drop first 240 frames (960 bytes)
        val aligned = PcmTimelineAligner.alignStereoBuffer(
            stereoPcm = buffer,
            ptsUs = 995_000L,
            startUs = 1_000_000L,
            sampleRate = 48_000,
            isFirstEmittedBuffer = true,
        )

        assertEquals(960, aligned.size)
        assertEquals(buffer[960], aligned[0])
    }

    @Test
    fun `drops entire buffer when pre-roll ends before startUs`() {
        val buffer = ByteArray(1920) { 1 }
        val aligned = PcmTimelineAligner.alignStereoBuffer(
            stereoPcm = buffer,
            ptsUs = 900_000L,
            startUs = 1_000_000L,
            sampleRate = 48_000,
            isFirstEmittedBuffer = true,
        )

        assertTrue(aligned.isEmpty())
    }

    @Test
    fun `prepends exact silence padding when first audio packet starts late after seek`() {
        val buffer = ByteArray(400) { 42 }
        // First packet starts 50ms late at 48 kHz -> 2400 frames = 9600 zero bytes prepended
        val aligned = PcmTimelineAligner.alignStereoBuffer(
            stereoPcm = buffer,
            ptsUs = 1_050_000L,
            startUs = 1_000_000L,
            sampleRate = 48_000,
            isFirstEmittedBuffer = true,
        )

        assertEquals(9600 + 400, aligned.size)
        assertEquals(0.toByte(), aligned[0])
        assertEquals(0.toByte(), aligned[9599])
        assertEquals(42.toByte(), aligned[9600])
    }
}
