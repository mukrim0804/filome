package com.filome.server.media

import com.filome.server.model.MediaCodecInfo
import com.filome.server.model.MediaItem
import com.filome.server.streaming.AudioPcmStreamHandle
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.concurrent.atomic.AtomicBoolean

interface MediaStreamHandle : Closeable {
    fun seek(position: Long)
    fun read(buffer: ByteArray, offset: Int = 0, length: Int = buffer.size): Int
}

interface MediaRepository {
    fun listMedia(): List<MediaItem>
    fun getMedia(id: String): MediaItem?
    fun openStream(id: String): MediaStreamHandle?
    fun getCodecInfo(id: String): MediaCodecInfo? = null
    fun openAudioPcmStream(id: String, startMs: Long): AudioPcmStreamHandle? = null
    fun loadThumbnailJpeg(id: String): ByteArray? = null
    fun updateMedia(
        id: String,
        title: String? = null,
        seriesName: String? = null,
        clearSeries: Boolean = false,
        sortOrder: Int? = null,
    ): MediaItem? = null

    fun deleteMedia(id: String): Boolean = false

    fun listVirtualFolders(): List<String> = emptyList()

    fun createFolder(path: String): String? = null

    fun renameFolder(
        oldName: String?,
        newName: String,
        isMoviesBucket: Boolean = false,
    ): Int = 0

    fun deleteFolder(
        folderName: String?,
        isMoviesBucket: Boolean = false,
    ): Int = 0
}

object EmptyMediaRepository : MediaRepository {
    override fun listMedia(): List<MediaItem> = emptyList()
    override fun getMedia(id: String): MediaItem? = null
    override fun openStream(id: String): MediaStreamHandle? = null
}

object MediaIdValidator {
    private val SAFE_ID_PATTERN = Regex("^[A-Za-z0-9_-]{1,128}$")

    fun isValid(id: String): Boolean = SAFE_ID_PATTERN.matches(id)
}

class FileMediaStreamHandle(
    file: File,
) : MediaStreamHandle {
    private val channel: FileChannel = FileChannel.open(file.toPath(), StandardOpenOption.READ)
    private val closed = AtomicBoolean(false)

    override fun seek(position: Long) {
        require(position >= 0L) { "Seek position must be non-negative: $position" }
        channel.position(position)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length <= 0) return 0
        return channel.read(ByteBuffer.wrap(buffer, offset, length))
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            channel.close()
        }
    }
}
