package com.filome.app.storage

import android.content.ContentResolver
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.filome.server.model.MediaCodecInfo
import com.filome.server.subtitle.CodecCompatibility
import com.filome.server.subtitle.SrtToWebVttConverter
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale

data class EmbeddedSubtitleTrack(
    val trackIndex: Int,
    val mimeType: String,
    val language: String,
    val format: String,
)

data class ProbedMediaMetadata(
    val codecInfo: MediaCodecInfo,
    val durationMs: Long,
    val embeddedSubtitles: List<EmbeddedSubtitleTrack>,
)

object MediaCodecProbe {
    private const val MAX_EXTRACTED_CUES = 10_000
    private const val SUBTITLE_SAMPLE_BUFFER_BYTES = 64 * 1024

    fun probe(
        contentResolver: ContentResolver,
        uri: Uri,
        containerMime: String,
    ): ProbedMediaMetadata? {
        val pfd = runCatching { contentResolver.openFileDescriptor(uri, "r") }.getOrNull() ?: return null
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(pfd.fileDescriptor)
            var videoMime: String? = null
            var audioMime: String? = null
            var audioChannels = 0
            var maxDurationMs = 0L
            val embeddedSubs = mutableListOf<EmbeddedSubtitleTrack>()

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME)?.lowercase(Locale.US) ?: continue
                if (format.containsKey(MediaFormat.KEY_DURATION)) {
                    val durMs = format.getLong(MediaFormat.KEY_DURATION) / 1_000L
                    if (durMs > maxDurationMs) maxDurationMs = durMs
                }

                when {
                    mime.startsWith("video/") && videoMime == null -> videoMime = mime
                    mime.startsWith("audio/") && audioMime == null -> {
                        audioMime = mime
                        if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            audioChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    mime == MediaFormat.MIMETYPE_TEXT_SUBRIP ||
                        mime == MediaFormat.MIMETYPE_TEXT_VTT ||
                        mime == "text/x-ssa" ||
                        mime == "text/x-ass" -> {
                        val lang = if (format.containsKey(MediaFormat.KEY_LANGUAGE)) {
                            format.getString(MediaFormat.KEY_LANGUAGE)?.trim()?.ifEmpty { "und" } ?: "und"
                        } else {
                            "und"
                        }
                        val subFmt = when (mime) {
                            MediaFormat.MIMETYPE_TEXT_VTT -> "vtt"
                            "text/x-ssa", "text/x-ass" -> "ass"
                            else -> "srt"
                        }
                        embeddedSubs.add(
                            EmbeddedSubtitleTrack(
                                trackIndex = i,
                                mimeType = mime,
                                language = lang,
                                format = subFmt,
                            ),
                        )
                    }
                }
            }

            ProbedMediaMetadata(
                codecInfo = CodecCompatibility.evaluate(
                    containerMime = containerMime,
                    videoMime = videoMime,
                    audioMime = audioMime,
                    audioChannels = audioChannels,
                    embeddedSubtitleCount = embeddedSubs.size,
                ),
                durationMs = maxDurationMs,
                embeddedSubtitles = embeddedSubs,
            )
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { extractor.release() }
            runCatching { pfd.close() }
        }
    }

    fun extractEmbeddedSubtitleToVtt(
        contentResolver: ContentResolver,
        uri: Uri,
        trackIndex: Int,
        cacheFile: File,
        shouldCancel: () -> Boolean = { false },
    ): String? {
        if (cacheFile.isFile && cacheFile.length() > 6L) {
            return runCatching { cacheFile.readText(Charsets.UTF_8) }.getOrNull()
        }
        if (shouldCancel()) return null

        val pfd = runCatching { contentResolver.openFileDescriptor(uri, "r") }.getOrNull() ?: return null
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(pfd.fileDescriptor)
            if (shouldCancel()) return null
            if (trackIndex !in 0 until extractor.trackCount) return null
            extractor.selectTrack(trackIndex)

            val buffer = ByteBuffer.allocate(SUBTITLE_SAMPLE_BUFFER_BYTES)
            val srtBuilder = StringBuilder()
            var cueNumber = 0
            var stepCounter = 0

            while (cueNumber < MAX_EXTRACTED_CUES) {
                if ((stepCounter++ and 15) == 0 && (Thread.currentThread().isInterrupted || shouldCancel())) {
                    return null
                }
                buffer.clear()
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                val startUs = extractor.sampleTime.coerceAtLeast(0L)
                val bytes = ByteArray(sampleSize)
                buffer.get(bytes, 0, sampleSize)
                val rawText = String(bytes, Charsets.UTF_8).trim()

                extractor.advance()
                val nextStartUs = extractor.sampleTime
                // shortcut: MediaExtractor does not expose MKV BlockDuration; default 4s capped by next cue start
                val endUs = if (nextStartUs > startUs) {
                    minOf(startUs + 4_000_000L, nextStartUs)
                } else {
                    startUs + 4_000_000L
                }

                if (rawText.isNotEmpty()) {
                    cueNumber++
                    srtBuilder.append(cueNumber).append('\n')
                    srtBuilder.append(formatSrtUs(startUs)).append(" --> ").append(formatSrtUs(endUs)).append('\n')
                    srtBuilder.append(rawText).append("\n\n")
                }
            }

            if (cueNumber == 0 || shouldCancel()) return null
            val vtt = SrtToWebVttConverter.fromSrt(srtBuilder.toString())
            runCatching {
                cacheFile.parentFile?.mkdirs()
                cacheFile.writeText(vtt, Charsets.UTF_8)
            }
            vtt
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { extractor.release() }
            runCatching { pfd.close() }
        }
    }

    private fun formatSrtUs(us: Long): String {
        val totalMs = us / 1_000L
        val ms = totalMs % 1_000L
        val totalSec = totalMs / 1_000L
        val sec = totalSec % 60L
        val totalMin = totalSec / 60L
        val min = totalMin % 60L
        val hours = totalMin / 60L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, min, sec, ms)
    }
}
