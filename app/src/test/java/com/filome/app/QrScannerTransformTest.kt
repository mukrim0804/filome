package com.filome.app

import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Test

class QrScannerTransformTest {

    @Test
    fun `portrait FILL_CENTER transform eliminates stretch on 20_9 screen with 16_9 preview`() {
        // 1080x2400 portrait screen, back camera sensor=90, 1280x720 buffer -> upright 720x1280
        val t = QrScannerActivity.computeCenterCropTransform(
            viewWidth = 1080,
            viewHeight = 2400,
            bufferWidth = 1280,
            bufferHeight = 720,
            sensorOrientation = 90,
            displayRotation = Surface.ROTATION_0,
        )

        assertEquals(0f, t.rotationDegrees, 0.0001f)
        assertEquals(1.25f, t.scaleX, 0.0001f)
        assertEquals(1.0f, t.scaleY, 0.0001f)

        // Displayed aspect ratio must exactly match upright 720/1280 = 0.5625 (zero distortion)
        val displayedW = 1080f * t.scaleX
        val displayedH = 2400f * t.scaleY
        assertEquals(720f / 1280f, displayedW / displayedH, 0.0001f)
    }

    @Test
    fun `portrait FILL_CENTER transform eliminates stretch on 20_9 screen with 4_3 buffer`() {
        val t = QrScannerActivity.computeCenterCropTransform(
            viewWidth = 1080,
            viewHeight = 2400,
            bufferWidth = 640,
            bufferHeight = 480,
            sensorOrientation = 90,
            displayRotation = Surface.ROTATION_0,
        )

        assertEquals(0f, t.rotationDegrees, 0.0001f)
        val displayedW = 1080f * t.scaleX
        val displayedH = 2400f * t.scaleY
        assertEquals(480f / 640f, displayedW / displayedH, 0.0001f)
        assertEquals(1.0f, t.scaleY, 0.0001f)
    }

    @Test
    fun `landscape rotation keeps exact 16_9 aspect ratio and applies rotation`() {
        val t = QrScannerActivity.computeCenterCropTransform(
            viewWidth = 2400,
            viewHeight = 1080,
            bufferWidth = 1280,
            bufferHeight = 720,
            sensorOrientation = 90,
            displayRotation = Surface.ROTATION_90,
        )

        assertEquals(-90f, t.rotationDegrees, 0.0001f)
        // After -90deg rotation: viewX becomes displayed height, viewY becomes displayed width
        val displayedH = 2400f * t.scaleX
        val displayedW = 1080f * t.scaleY
        assertEquals(1280f / 720f, displayedW / displayedH, 0.0001f)
    }

    @Test
    fun `chooseOptimalSize prefers closest viewport aspect ratio over 4_3 fallback`() {
        val sizes = listOf(
            640 to 480,
            1280 to 960,
            1280 to 720,
            1920 to 1080,
            3840 to 2160,
        )
        val chosen = QrScannerActivity.chooseOptimalSize(
            availableSizes = sizes,
            viewWidth = 1080,
            viewHeight = 2400,
            sensorOrientation = 90,
            displayRotation = Surface.ROTATION_0,
            maxWidth = 1920,
            maxHeight = 1080,
            fallbackWidth = 1280,
            fallbackHeight = 720,
        )
        assertEquals(1920 to 1080, chosen)
    }
}
