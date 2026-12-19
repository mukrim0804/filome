package com.filome.app.storage

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

class MediaThumbnailExtractor(
    context: Context,
) {
    private val contentResolver: ContentResolver = context.applicationContext.contentResolver
    private val cacheDir = File(context.applicationContext.cacheDir, "filome-thumbs")
    private val locks = ConcurrentHashMap<String, Any>()

    fun getOrGenerateThumbnailFile(
        mediaId: String,
        uri: Uri,
        onDurationDetected: (Long) -> Unit = {},
    ): File? {
        val target = File(cacheDir, "$mediaId.jpg")
        if (target.isFile && target.length() > 100L) {
            return target
        }

        val lock = locks.computeIfAbsent(mediaId) { Any() }
        synchronized(lock) {
            if (target.isFile && target.length() > 100L) {
                return target
            }

            val pfd = runCatching { contentResolver.openFileDescriptor(uri, "r") }.getOrNull() ?: return null
            val retriever = MediaMetadataRetriever()
            var rawBitmap: Bitmap? = null
            var scaledBitmap: Bitmap? = null
            return try {
                retriever.setDataSource(pfd.fileDescriptor)
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?.coerceAtLeast(0L)
                    ?: 0L
                if (durationMs > 0L) {
                    onDurationDetected(durationMs)
                }

                val targetTimeUs = when {
                    durationMs > 20_000L -> minOf((durationMs * 100L), 30_000_000L) // ~10% capped at 30s
                    durationMs > 2_000L -> (durationMs * 500L) // midpoint for short clips
                    else -> 0L
                }

                rawBitmap = retriever.getFrameAtTime(targetTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: return null

                val finalBitmap = scaleBitmap(rawBitmap, MAX_THUMB_WIDTH)
                if (finalBitmap !== rawBitmap) {
                    scaledBitmap = finalBitmap
                }

                cacheDir.mkdirs()
                val tmpFile = File(cacheDir, "$mediaId.tmp")
                FileOutputStream(tmpFile).use { out ->
                    finalBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                }
                if (!tmpFile.renameTo(target)) {
                    tmpFile.copyTo(target, overwrite = true)
                    tmpFile.delete()
                }
                if (target.isFile && target.length() > 100L) target else null
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { scaledBitmap?.recycle() }
                runCatching { rawBitmap?.recycle() }
                runCatching { retriever.release() }
                runCatching { pfd.close() }
            }
        }
    }

    fun loadThumbnailBytes(
        mediaId: String,
        uri: Uri,
        onDurationDetected: (Long) -> Unit = {},
    ): ByteArray? = getOrGenerateThumbnailFile(mediaId, uri, onDurationDetected)?.let { file ->
        runCatching { file.readBytes() }.getOrNull()
    }

    private fun scaleBitmap(src: Bitmap, maxWidth: Int): Bitmap {
        if (src.width <= maxWidth || src.width <= 0 || src.height <= 0) return src
        val ratio = maxWidth.toFloat() / src.width.toFloat()
        val targetH = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, maxWidth, targetH, true)
    }

    companion object {
        private const val MAX_THUMB_WIDTH = 480
        private const val JPEG_QUALITY = 82
    }
}
