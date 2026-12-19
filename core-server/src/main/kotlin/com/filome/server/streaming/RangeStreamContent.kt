package com.filome.server.streaming

import com.filome.server.media.MediaStreamHandle
import com.filome.server.model.MediaItem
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
import java.io.IOException

class RangeStreamContent(
    private val media: MediaItem,
    private val range: ByteRange?,
    private val isPartial: Boolean,
    private val openStream: () -> MediaStreamHandle?,
    private val bufferSize: Int = DEFAULT_BUFFER_SIZE,
) : OutgoingContent.WriteChannelContent() {

    private val startOffset: Long = range?.start ?: 0L
    private val bytesToSend: Long = range?.length ?: media.fileSize

    override val status: HttpStatusCode =
        if (isPartial) HttpStatusCode.PartialContent else HttpStatusCode.OK

    override val contentType: ContentType =
        runCatching { ContentType.parse(media.mimeType) }
            .getOrDefault(ContentType.Application.OctetStream)

    override val contentLength: Long = bytesToSend

    override val headers: Headers = Headers.build {
        append(HttpHeaders.AcceptRanges, "bytes")
        append(HttpHeaders.ETag, "\"${media.id}-${media.fileSize}-${media.lastModifiedMs}\"")
        if (isPartial && range != null) {
            append(HttpHeaders.ContentRange, "bytes ${range.start}-${range.end}/${media.fileSize}")
        }
    }

    override suspend fun writeTo(channel: ByteWriteChannel) {
        if (bytesToSend <= 0L) return

        // Open lazily inside writeTo so HEAD (AutoHeadResponse) never opens an OS file descriptor.
        withContext(Dispatchers.IO) {
            val handle = openStream()
                ?: throw IOException("Media stream unavailable for id=${media.id}")
            handle.use { stream ->
                if (startOffset > 0L) {
                    stream.seek(startOffset)
                }
                val buffer = ByteArray(bufferSize)
                var remaining = bytesToSend
                while (remaining > 0L) {
                    currentCoroutineContext().ensureActive()
                    val toRead = minOf(remaining, buffer.size.toLong()).toInt()
                    val read = stream.read(buffer, 0, toRead)
                    if (read <= 0) break
                    channel.writeFully(buffer, 0, read)
                    remaining -= read.toLong()
                }
                channel.flush()
            }
        }
    }

    companion object {
        const val DEFAULT_BUFFER_SIZE = 64 * 1024
    }
}
