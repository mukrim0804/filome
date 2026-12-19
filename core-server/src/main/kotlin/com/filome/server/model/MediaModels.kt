package com.filome.server.model

import kotlinx.serialization.Serializable

@Serializable
data class MediaCodecInfo(
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val audioChannels: Int = 0,
    val browserVideoLikelySupported: Boolean = true,
    val browserAudioLikelySupported: Boolean = true,
    val embeddedSubtitleCount: Int = 0,
    val note: String? = null,
)

@Serializable
data class MediaItem(
    val id: String,
    val title: String,
    val fileName: String,
    val fileSize: Long,
    val mimeType: String,
    val lastModifiedMs: Long = 0L,
    val durationMs: Long = 0L,
    val seriesName: String? = null,
    val codecInfo: MediaCodecInfo? = null,
    val sortOrder: Int = 0,
)

@Serializable
data class UpdateMediaRequest(
    val title: String? = null,
    val seriesName: String? = null,
    val clearSeries: Boolean = false,
    val sortOrder: Int? = null,
)

@Serializable
data class DeleteMediaResponse(
    val id: String,
    val deleted: Boolean,
)

@Serializable
data class CreateFolderRequest(
    val path: String,
)

@Serializable
data class RenameFolderRequest(
    val oldName: String? = null,
    val newName: String,
    val isMoviesBucket: Boolean = false,
)

@Serializable
data class FolderMutationResponse(
    val folderName: String,
    val affectedCount: Int,
)

@Serializable
data class SeriesGroup(
    val name: String,
    val episodeCount: Int,
    val episodes: List<MediaItem>,
)

@Serializable
data class MediaListResponse(
    val items: List<MediaItem>,
    val total: Int,
    val series: List<SeriesGroup> = emptyList(),
    val movies: List<MediaItem> = emptyList(),
    val folders: List<String> = emptyList(),
)

@Serializable
data class SubtitleTrackInfo(
    val id: String,
    val label: String,
    val language: String = "und",
    val format: String = "vtt",
    val source: String = "sidecar",
    val url: String = "",
)

@Serializable
data class SubtitleListResponse(
    val mediaId: String,
    val tracks: List<SubtitleTrackInfo>,
)
