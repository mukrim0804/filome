package com.filome.server.streaming

import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

interface AudioPcmStreamHandle : Closeable {
    val sampleRate: Int
    val channels: Int
    val bitsPerSample: Int
        get() = 16
    val estimatedDurationMs: Long

    fun readPcm(buffer: ByteArray, offset: Int = 0, length: Int = buffer.size): Int
}

object WavHeaderBuilder {
    const val HEADER_SIZE = 44
    private const val MAX_RIFF_DATA_BYTES = 0x7FFF_FF00L

    fun build(
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int = 16,
        estimatedDurationMs: Long = 0L,
    ): ByteArray {
        val safeRate = sampleRate.coerceAtLeast(8_000)
        val safeChannels = channels.coerceIn(1, 2)
        val byteRate = safeRate.toLong() * safeChannels.toLong() * (bitsPerSample / 8).toLong()
        val blockAlign = (safeChannels * (bitsPerSample / 8)).toShort()

        val dataSizeLong = if (estimatedDurationMs > 0L) {
            // Pad slightly so browsers never truncate streaming audio early before EOF.
            val raw = ((estimatedDurationMs + 10_000L) * byteRate) / 1_000L
            val aligned = raw - (raw % blockAlign.toLong())
            aligned.coerceIn(blockAlign.toLong(), MAX_RIFF_DATA_BYTES)
        } else {
            MAX_RIFF_DATA_BYTES
        }
        val dataSize = dataSizeLong.toInt()
        val riffChunkSize = dataSize + 36

        val buf = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(riffChunkSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16) // PCM fmt chunk size
        buf.putShort(1) // PCM linear quantization
        buf.putShort(safeChannels.toShort())
        buf.putInt(safeRate)
        buf.putInt(byteRate.toInt())
        buf.putShort(blockAlign)
        buf.putShort(bitsPerSample.toShort())
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataSize)
        return buf.array()
    }
}

class WavAudioStreamContent(
    private val handle: AudioPcmStreamHandle,
    private val bufferSize: Int = 32 * 1024,
) : OutgoingContent.WriteChannelContent() {

    override val status: HttpStatusCode = HttpStatusCode.OK
    override val contentType: ContentType = ContentType("audio", "wav")
    override val headers: Headers = Headers.build {
        append(HttpHeaders.CacheControl, "no-store")
    }

    override suspend fun writeTo(channel: ByteWriteChannel) {
        withContext(Dispatchers.IO) {
            handle.use { stream ->
                val wavHeader = WavHeaderBuilder.build(
                    sampleRate = stream.sampleRate,
                    channels = stream.channels,
                    bitsPerSample = stream.bitsPerSample,
                    estimatedDurationMs = stream.estimatedDurationMs,
                )
                channel.writeFully(wavHeader, 0, wavHeader.size)
                channel.flush()

                val buffer = ByteArray(bufferSize)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = stream.readPcm(buffer, 0, buffer.size)
                    if (read < 0) break
                    if (read == 0) continue
                    channel.writeFully(buffer, 0, read)
                    channel.flush()
                }
            }
        }
    }
}
