package com.filome.app.storage

import android.content.ContentResolver
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.filome.server.streaming.AudioPcmStreamHandle
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

class AndroidAudioDecoderHandle private constructor(
    private val pfd: ParcelFileDescriptor,
    private val extractor: MediaExtractor,
    private val codec: MediaCodec,
    override val sampleRate: Int,
    initialSourceChannels: Int,
    override val estimatedDurationMs: Long,
    private val startUs: Long,
) : AudioPcmStreamHandle {

    override val channels: Int = 2 // Always output stereo 16-bit PCM for universal browser WAV playback

    private val closed = AtomicBoolean(false)
    private val bufferInfo = MediaCodec.BufferInfo()
    private var sourceChannels = initialSourceChannels.coerceAtLeast(1)
    private var inputEos = false
    private var outputEos = false

    private var pendingPcm = ByteArray(0)
    private var pendingPos = 0
    private var pendingLen = 0
    private var emittedFirstFrame = false

    override fun readPcm(buffer: ByteArray, offset: Int, length: Int): Int {
        if (closed.get() || length <= 0) return -1

        while (true) {
            val available = pendingLen - pendingPos
            if (available > 0) {
                val count = minOf(available, length)
                System.arraycopy(pendingPcm, pendingPos, buffer, offset, count)
                pendingPos += count
                if (pendingPos >= pendingLen) {
                    pendingPos = 0
                    pendingLen = 0
                }
                return count
            }

            if (outputEos) return -1

            // Feed compressed audio packets into MediaCodec
            if (!inputEos) {
                val inIdx = codec.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
                if (inIdx >= 0) {
                    val inputBuf = codec.getInputBuffer(inIdx)
                    if (inputBuf != null) {
                        inputBuf.clear()
                        val sampleSize = extractor.readSampleData(inputBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputEos = true
                        } else {
                            val pts = extractor.sampleTime.coerceAtLeast(0L)
                            codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                            extractor.advance()
                        }
                    }
                }
            }

            // Drain decoded PCM frames from MediaCodec
            val outIdx = codec.dequeueOutputBuffer(bufferInfo, DEQUEUE_TIMEOUT_US)
            when {
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val outFmt = codec.outputFormat
                    if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        sourceChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                    }
                }

                outIdx >= 0 -> {
                    try {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        val frameSize = bufferInfo.size
                        val ptsUs = bufferInfo.presentationTimeUs

                        if (outBuf != null && frameSize > 0) {
                            val bytesPerFrame = sourceChannels * 2
                            val frameDurationUs = if (sampleRate > 0 && bytesPerFrame > 0) {
                                ((frameSize / bytesPerFrame).toLong() * 1_000_000L) / sampleRate.toLong()
                            } else {
                                0L
                            }

                            // Sample-accurate alignment to startUs so seeking never shifts audio ahead or behind
                            if (ptsUs + frameDurationUs > startUs) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + frameSize)
                                val stereo = convertToStereoPcm16(outBuf, frameSize, sourceChannels)
                                val aligned = PcmTimelineAligner.alignStereoBuffer(
                                    stereoPcm = stereo,
                                    ptsUs = ptsUs,
                                    startUs = startUs,
                                    sampleRate = sampleRate,
                                    isFirstEmittedBuffer = !emittedFirstFrame,
                                )
                                if (aligned.isNotEmpty()) {
                                    emittedFirstFrame = true
                                    pendingPcm = aligned
                                    pendingPos = 0
                                    pendingLen = aligned.size
                                }
                            }
                        }

                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputEos = true
                        }
                    } finally {
                        codec.releaseOutputBuffer(outIdx, false)
                    }
                }
            }
        }
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { extractor.release() }
            runCatching { pfd.close() }
        }
    }

    companion object {
        private const val DEQUEUE_TIMEOUT_US = 10_000L
        private const val SQRT_HALF = 0.70710677f

        fun open(
            contentResolver: ContentResolver,
            uri: Uri,
            startMs: Long,
        ): AndroidAudioDecoderHandle? {
            val pfd = runCatching { contentResolver.openFileDescriptor(uri, "r") }.getOrNull() ?: return null
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null

            return try {
                extractor.setDataSource(pfd.fileDescriptor)
                var audioIndex = -1
                var audioFormat: MediaFormat? = null
                var audioMime: String? = null

                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME)?.lowercase(Locale.US) ?: continue
                    if (mime.startsWith("audio/")) {
                        audioIndex = i
                        audioFormat = fmt
                        audioMime = mime
                        break
                    }
                }

                if (audioIndex < 0 || audioFormat == null || audioMime == null) {
                    extractor.release()
                    pfd.close()
                    return null
                }

                extractor.selectTrack(audioIndex)
                val startUs = startMs.coerceAtLeast(0L) * 1_000L
                if (startUs > 0L) {
                    extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                }

                val sampleRate = if (audioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else {
                    48_000
                }
                val srcChannels = if (audioFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else {
                    2
                }
                val totalDurationMs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                    audioFormat.getLong(MediaFormat.KEY_DURATION) / 1_000L
                } else {
                    0L
                }
                val remainingDurationMs = if (totalDurationMs > startMs) totalDurationMs - startMs else 0L

                codec = MediaCodec.createDecoderByType(audioMime)
                codec.configure(audioFormat, null, null, 0)
                codec.start()

                AndroidAudioDecoderHandle(
                    pfd = pfd,
                    extractor = extractor,
                    codec = codec,
                    sampleRate = sampleRate,
                    initialSourceChannels = srcChannels,
                    estimatedDurationMs = remainingDurationMs,
                    startUs = startUs,
                )
            } catch (_: Throwable) {
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                runCatching { extractor.release() }
                runCatching { pfd.close() }
                null
            }
        }

        internal fun convertToStereoPcm16(
            srcBuffer: ByteBuffer,
            byteCount: Int,
            srcChannels: Int,
        ): ByteArray {
            val raw = ByteArray(byteCount)
            srcBuffer.get(raw)
            if (srcChannels == 2) return raw

            val inShorts = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val sampleFrames = (byteCount / 2) / srcChannels
            val outBytes = ByteArray(sampleFrames * 4)
            val outShorts = ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()

            when (srcChannels) {
                1 -> {
                    for (i in 0 until sampleFrames) {
                        val s = inShorts.get(i)
                        outShorts.put(s)
                        outShorts.put(s)
                    }
                }

                6 -> {
                    // ITU-R BS.775 5.1 (FL, FR, FC, LFE, BL, BR) -> Stereo downmix with headroom
                    for (i in 0 until sampleFrames) {
                        val base = i * 6
                        val fl = inShorts.get(base).toFloat()
                        val fr = inShorts.get(base + 1).toFloat()
                        val fc = inShorts.get(base + 2).toFloat()
                        val bl = inShorts.get(base + 4).toFloat()
                        val br = inShorts.get(base + 5).toFloat()
                        val left = (fl + SQRT_HALF * fc + SQRT_HALF * bl) * SQRT_HALF
                        val right = (fr + SQRT_HALF * fc + SQRT_HALF * br) * SQRT_HALF
                        outShorts.put(clampPcm16(left))
                        outShorts.put(clampPcm16(right))
                    }
                }

                else -> {
                    for (i in 0 until sampleFrames) {
                        val base = i * srcChannels
                        val fl = inShorts.get(base).toFloat()
                        val fr = inShorts.get(base + 1).toFloat()
                        val fc = if (srcChannels >= 3) inShorts.get(base + 2).toFloat() else 0f
                        val left = (fl + SQRT_HALF * fc) * SQRT_HALF
                        val right = (fr + SQRT_HALF * fc) * SQRT_HALF
                        outShorts.put(clampPcm16(left))
                        outShorts.put(clampPcm16(right))
                    }
                }
            }

            return outBytes
        }

        private fun clampPcm16(value: Float): Short =
            value.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }
}

internal object PcmTimelineAligner {
    private const val STEREO_BYTES_PER_FRAME = 4
    private const val MIN_GAP_PAD_US = 20_000L
    private const val MAX_SILENCE_PAD_SECONDS = 2L

    /**
     * Aligns a decoded stereo 16-bit PCM buffer to [startUs] down to exact sample frames:
     * - Trims leading pre-roll samples when the packet starts before [startUs].
     * - Prepends exact silence frames on the first buffer if audio starts late after a seek cluster.
     */
    fun alignStereoBuffer(
        stereoPcm: ByteArray,
        ptsUs: Long,
        startUs: Long,
        sampleRate: Int,
        isFirstEmittedBuffer: Boolean,
    ): ByteArray {
        if (stereoPcm.isEmpty() || sampleRate <= 0) return stereoPcm

        if (ptsUs < startUs) {
            val deltaUs = startUs - ptsUs
            val skipFrames = (deltaUs * sampleRate.toLong()) / 1_000_000L
            val skipBytes = (skipFrames * STEREO_BYTES_PER_FRAME).toInt()
            if (skipBytes >= stereoPcm.size) return ByteArray(0)
            if (skipBytes > 0) {
                return stereoPcm.copyOfRange(skipBytes, stereoPcm.size)
            }
        }

        if (isFirstEmittedBuffer && ptsUs > startUs + MIN_GAP_PAD_US) {
            val gapUs = ptsUs - startUs
            val maxGapFrames = sampleRate.toLong() * MAX_SILENCE_PAD_SECONDS
            val gapFrames = ((gapUs * sampleRate.toLong()) / 1_000_000L).coerceAtMost(maxGapFrames)
            val padBytes = (gapFrames * STEREO_BYTES_PER_FRAME).toInt()
            if (padBytes > 0) {
                val out = ByteArray(padBytes + stereoPcm.size)
                System.arraycopy(stereoPcm, 0, out, padBytes, stereoPcm.size)
                return out
            }
        }

        return stereoPcm
    }
}
