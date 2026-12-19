package com.filome.app.storage

import android.os.ParcelFileDescriptor
import com.filome.server.media.MediaStreamHandle
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.atomic.AtomicBoolean

class SafMediaStreamHandle(
    private val parcelFileDescriptor: ParcelFileDescriptor,
) : MediaStreamHandle {

    private val inputStream = FileInputStream(parcelFileDescriptor.fileDescriptor)
    private val fileChannel: FileChannel = inputStream.channel
    private val closed = AtomicBoolean(false)
    private var seekable = true
    private var streamPosition = 0L

    override fun seek(position: Long) {
        require(position >= 0L) { "Seek position must be non-negative: $position" }
        if (seekable) {
            try {
                fileChannel.position(position)
                streamPosition = position
                return
            } catch (_: IOException) {
                // Virtual SAF providers backed by pipes reject lseek(2); fall back to forward skip.
                seekable = false
            }
        }

        if (position < streamPosition) {
            throw IOException("Non-seekable SAF stream cannot seek backwards from $streamPosition to $position")
        }
        var toSkip = position - streamPosition
        val discard = ByteArray(SKIP_BUFFER_SIZE)
        while (toSkip > 0L) {
            val chunk = minOf(toSkip, discard.size.toLong()).toInt()
            val read = inputStream.read(discard, 0, chunk)
            if (read <= 0) break
            toSkip -= read.toLong()
            streamPosition += read.toLong()
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length <= 0) return 0
        val bytesRead = if (seekable) {
            fileChannel.read(ByteBuffer.wrap(buffer, offset, length))
        } else {
            inputStream.read(buffer, offset, length)
        }
        if (bytesRead > 0) {
            streamPosition += bytesRead.toLong()
        }
        return bytesRead
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            runCatching { fileChannel.close() }
            runCatching { inputStream.close() }
            runCatching { parcelFileDescriptor.close() }
        }
    }

    companion object {
        private const val SKIP_BUFFER_SIZE = 64 * 1024
    }
}
