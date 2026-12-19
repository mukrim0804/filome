package com.filome.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface as ComposeSurface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.filome.server.auth.AuthManager
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

internal data class CenterCropTransform(
    val scaleX: Float,
    val scaleY: Float,
    val rotationDegrees: Float,
)

class QrScannerActivity : ComponentActivity() {

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private var previewSurface: Surface? = null
    private var previewSize: Size = Size(DEFAULT_PREVIEW_WIDTH, DEFAULT_PREVIEW_HEIGHT)
    private var sensorOrientation: Int = 90

    private val qrReader = QRCodeReader()
    private val decodeHints = mapOf(DecodeHintType.TRY_HARDER to true)
    private val lastDecodeMs = AtomicLong(0L)
    private val foundResult = AtomicBoolean(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ComposeSurface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                TextureView(ctx).apply {
                                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                            openCamera(this@apply, st, w, h)
                                        }

                                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                                            configurePreviewTransform(this@apply, w, h)
                                        }

                                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                            closeCamera()
                                            return true
                                        }

                                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                                    }
                                }
                            },
                        )

                        // Minimal viewfinder frame
                        Box(
                            modifier = Modifier
                                .size(240.dp)
                                .align(Alignment.Center)
                                .border(2.5.dp, Color.White, RoundedCornerShape(18.dp)),
                        )

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = "Point camera at the QR code on your laptop",
                                color = Color.White,
                                fontWeight = FontWeight.Medium,
                            )
                            Button(onClick = {
                                setResult(RESULT_CANCELED)
                                finish()
                            }) {
                                Text("Cancel")
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onPause() {
        closeCamera()
        super.onPause()
    }

    private fun currentDisplayRotation(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display?.rotation ?: Surface.ROTATION_0
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay?.rotation ?: Surface.ROTATION_0
        }

    private fun configurePreviewTransform(textureView: TextureView, viewWidth: Int, viewHeight: Int) {
        if (viewWidth <= 0 || viewHeight <= 0) return
        val params = computeCenterCropTransform(
            viewWidth = viewWidth,
            viewHeight = viewHeight,
            bufferWidth = previewSize.width,
            bufferHeight = previewSize.height,
            sensorOrientation = sensorOrientation,
            displayRotation = currentDisplayRotation(),
        )
        val matrix = Matrix().apply {
            val centerX = viewWidth / 2f
            val centerY = viewHeight / 2f
            postScale(params.scaleX, params.scaleY, centerX, centerY)
            if (params.rotationDegrees != 0f) {
                postRotate(params.rotationDegrees, centerX, centerY)
            }
        }
        textureView.setTransform(matrix)
    }

    private fun openCamera(textureView: TextureView, surfaceTexture: SurfaceTexture, viewWidth: Int, viewHeight: Int) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        val thread = HandlerThread("FilomeQrCamera").also { it.start() }
        val handler = Handler(thread.looper)
        cameraThread = thread
        cameraHandler = handler

        val manager = getSystemService(CAMERA_SERVICE) as CameraManager
        val backCameraId = manager.cameraIdList.firstOrNull { id ->
            manager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: manager.cameraIdList.firstOrNull() ?: return

        val characteristics = manager.getCameraCharacteristics(backCameraId)
        sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        val streamConfigMap = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val displayRotation = currentDisplayRotation()

        val previewChoices = streamConfigMap?.getOutputSizes(SurfaceTexture::class.java)
            ?.map { it.width to it.height }
            .orEmpty()
        val chosenPreview = chooseOptimalSize(
            availableSizes = previewChoices,
            viewWidth = viewWidth,
            viewHeight = viewHeight,
            sensorOrientation = sensorOrientation,
            displayRotation = displayRotation,
            maxWidth = MAX_PREVIEW_WIDTH,
            maxHeight = MAX_PREVIEW_HEIGHT,
            fallbackWidth = DEFAULT_PREVIEW_WIDTH,
            fallbackHeight = DEFAULT_PREVIEW_HEIGHT,
        )
        previewSize = Size(chosenPreview.first, chosenPreview.second)
        surfaceTexture.setDefaultBufferSize(previewSize.width, previewSize.height)
        configurePreviewTransform(textureView, viewWidth, viewHeight)

        val yuvChoices = streamConfigMap?.getOutputSizes(ImageFormat.YUV_420_888)
            ?.map { it.width to it.height }
            .orEmpty()
        val chosenScan = chooseOptimalSize(
            availableSizes = yuvChoices,
            viewWidth = viewWidth,
            viewHeight = viewHeight,
            sensorOrientation = sensorOrientation,
            displayRotation = displayRotation,
            maxWidth = MAX_SCAN_WIDTH,
            maxHeight = MAX_SCAN_HEIGHT,
            fallbackWidth = DEFAULT_SCAN_WIDTH,
            fallbackHeight = DEFAULT_SCAN_HEIGHT,
        )

        val reader = ImageReader.newInstance(chosenScan.first, chosenScan.second, ImageFormat.YUV_420_888, 2)
        reader.setOnImageAvailableListener({ ir ->
            val image = ir.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                if (foundResult.get()) return@setOnImageAvailableListener
                val now = System.currentTimeMillis()
                if (now - lastDecodeMs.get() < DECODE_INTERVAL_MS) return@setOnImageAvailableListener
                lastDecodeMs.set(now)

                val plane = image.planes[0]
                val buffer = plane.buffer
                val yData = ByteArray(buffer.remaining())
                buffer.get(yData)

                val rowStride = plane.rowStride
                val source = PlanarYUVLuminanceSource(
                    yData,
                    rowStride,
                    image.height,
                    0,
                    0,
                    image.width,
                    image.height,
                    false,
                )
                val bitmap = BinaryBitmap(HybridBinarizer(source))
                val decoded = runCatching { qrReader.decode(bitmap, decodeHints) }.getOrNull()
                qrReader.reset()

                val text = decoded?.text?.trim()
                if (text != null && AuthManager.extractRequestId(text) != null && foundResult.compareAndSet(false, true)) {
                    runOnUiThread {
                        setResult(RESULT_OK, Intent().putExtra(EXTRA_QR_PAYLOAD, text))
                        finish()
                    }
                }
            } finally {
                image.close()
            }
        }, handler)
        imageReader = reader
        val surface = Surface(surfaceTexture)
        previewSurface = surface

        runCatching {
            manager.openCamera(
                backCameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        cameraDevice = camera
                        startCaptureSession(camera, surface, reader.surface, handler)
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        camera.close()
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        camera.close()
                        runOnUiThread { finish() }
                    }
                },
                handler,
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun startCaptureSession(
        camera: CameraDevice,
        preview: Surface,
        readerSurface: Surface,
        handler: Handler,
    ) {
        val builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(preview)
            addTarget(readerSurface)
            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
        }
        runCatching {
            camera.createCaptureSession(
                listOf(preview, readerSurface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        captureSession = session
                        runCatching { session.setRepeatingRequest(builder.build(), null, handler) }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        runOnUiThread { finish() }
                    }
                },
                handler,
            )
        }
    }

    private fun closeCamera() {
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { previewSurface?.release() }
        previewSurface = null
        runCatching { cameraThread?.quitSafely() }
        cameraThread = null
        cameraHandler = null
    }

    companion object {
        const val EXTRA_QR_PAYLOAD = "extra_qr_payload"
        private const val DEFAULT_PREVIEW_WIDTH = 1280
        private const val DEFAULT_PREVIEW_HEIGHT = 720
        private const val MAX_PREVIEW_WIDTH = 1920
        private const val MAX_PREVIEW_HEIGHT = 1080
        private const val DEFAULT_SCAN_WIDTH = 640
        private const val DEFAULT_SCAN_HEIGHT = 480
        private const val MAX_SCAN_WIDTH = 1280
        private const val MAX_SCAN_HEIGHT = 720
        private const val DECODE_INTERVAL_MS = 140L

        /**
         * Computes a proportional center-crop (FILL_CENTER) TextureView transform matrix
         * so Camera2 frames keep an exact 1:1 square aspect ratio without stretching.
         */
        internal fun computeCenterCropTransform(
            viewWidth: Int,
            viewHeight: Int,
            bufferWidth: Int,
            bufferHeight: Int,
            sensorOrientation: Int,
            displayRotation: Int,
        ): CenterCropTransform {
            if (viewWidth <= 0 || viewHeight <= 0 || bufferWidth <= 0 || bufferHeight <= 0) {
                return CenterCropTransform(1f, 1f, 0f)
            }
            val sensorSwapped = sensorOrientation == 90 || sensorOrientation == 270
            val baseW = if (sensorSwapped) bufferHeight.toFloat() else bufferWidth.toFloat()
            val baseH = if (sensorSwapped) bufferWidth.toFloat() else bufferHeight.toFloat()

            val isLandscapeDisplay = displayRotation == Surface.ROTATION_90 || displayRotation == Surface.ROTATION_270
            val uprightW = if (isLandscapeDisplay) baseH else baseW
            val uprightH = if (isLandscapeDisplay) baseW else baseH

            val uniformScale = maxOf(viewWidth.toFloat() / uprightW, viewHeight.toFloat() / uprightH)
            val displayedW = uprightW * uniformScale
            val displayedH = uprightH * uniformScale

            val scaleX = if (isLandscapeDisplay) displayedH / viewWidth.toFloat() else displayedW / viewWidth.toFloat()
            val scaleY = if (isLandscapeDisplay) displayedW / viewHeight.toFloat() else displayedH / viewHeight.toFloat()
            val rotationDegrees = when (displayRotation) {
                Surface.ROTATION_90 -> -90f
                Surface.ROTATION_180 -> 180f
                Surface.ROTATION_270 -> 90f
                else -> 0f
            }
            return CenterCropTransform(
                scaleX = scaleX,
                scaleY = scaleY,
                rotationDegrees = rotationDegrees,
            )
        }

        internal fun chooseOptimalSize(
            availableSizes: List<Pair<Int, Int>>,
            viewWidth: Int,
            viewHeight: Int,
            sensorOrientation: Int,
            displayRotation: Int,
            maxWidth: Int,
            maxHeight: Int,
            fallbackWidth: Int,
            fallbackHeight: Int,
        ): Pair<Int, Int> {
            val bounded = availableSizes.filter { (w, h) ->
                w in 320..maxWidth && h in 240..maxHeight
            }
            if (bounded.isEmpty()) return fallbackWidth to fallbackHeight

            val sensorSwapped = sensorOrientation == 90 || sensorOrientation == 270
            val isLandscapeDisplay = displayRotation == Surface.ROTATION_90 || displayRotation == Surface.ROTATION_270
            val swapToMatchView = sensorSwapped != isLandscapeDisplay
            val targetViewRatio = if (viewWidth > 0 && viewHeight > 0) {
                if (swapToMatchView) viewHeight.toFloat() / viewWidth.toFloat() else viewWidth.toFloat() / viewHeight.toFloat()
            } else {
                16f / 9f
            }

            return bounded.minWith(
                compareBy<Pair<Int, Int>>(
                    { (w, h) -> abs((w.toFloat() / h.toFloat()) - targetViewRatio) },
                    { (w, h) -> -(w.toLong() * h.toLong()) },
                ),
            )
        }
    }
}
