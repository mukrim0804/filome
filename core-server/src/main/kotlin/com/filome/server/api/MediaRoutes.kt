package com.filome.server.api

import com.filome.server.ServerConfig
import com.filome.server.auth.AuthManager
import com.filome.server.media.MediaFolderIndexer
import com.filome.server.media.MediaIdValidator
import com.filome.server.media.MediaRepository
import com.filome.server.model.CreateFolderRequest
import com.filome.server.model.DeleteMediaResponse
import com.filome.server.model.FolderMutationResponse
import com.filome.server.model.RenameFolderRequest
import com.filome.server.model.SubtitleListResponse
import com.filome.server.model.UpdateMediaRequest
import com.filome.server.streaming.ByteRangeParser
import com.filome.server.streaming.RangeParseResult
import com.filome.server.streaming.RangeStreamContent
import com.filome.server.streaming.WavAudioStreamContent
import com.filome.server.subtitle.SubtitleRepository
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.withCharset
import io.ktor.server.plugins.origin
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val TEXT_VTT = ContentType("text", "vtt").withCharset(Charsets.UTF_8)
private val AUDIO_M3U = ContentType("audio", "x-mpegurl").withCharset(Charsets.UTF_8)

internal fun Route.registerMediaRoutes(
    config: ServerConfig,
    authManager: AuthManager,
    mediaRepository: MediaRepository,
    subtitleRepository: SubtitleRepository,
) {
    route("/media") {
        get {
            call.requireAuthenticatedCaller(config, authManager) ?: return@get
            val seriesFilter = call.request.queryParameters["series"]
            val (items, virtualFolders) = withContext(Dispatchers.IO) {
                mediaRepository.listMedia() to mediaRepository.listVirtualFolders()
            }
            call.respond(MediaFolderIndexer.buildCatalogResponse(items, seriesFilter, virtualFolders))
        }

        route("/folders") {
            post {
                call.requireAuthenticatedCaller(config, authManager) ?: return@post
                val request = runCatching { call.receive<CreateFolderRequest>() }.getOrNull()
                if (request == null) {
                    call.respondApiError(
                        status = HttpStatusCode.BadRequest,
                        error = "invalid_folder_create",
                        message = "Valid JSON create folder payload is required",
                    )
                    return@post
                }

                val cleanPath = MediaFolderIndexer.normalizeFolderPath(request.path)
                if (cleanPath == null) {
                    call.respondApiError(
                        status = HttpStatusCode.BadRequest,
                        error = "invalid_folder_name",
                        message = "Folder path must not be blank",
                    )
                    return@post
                }

                val created = withContext(Dispatchers.IO) { mediaRepository.createFolder(cleanPath) }
                if (created == null) {
                    call.respondApiError(
                        status = HttpStatusCode.BadRequest,
                        error = "folder_create_failed",
                        message = "Unable to create virtual folder",
                    )
                    return@post
                }

                call.respond(FolderMutationResponse(folderName = created, affectedCount = 1))
            }

            put {
                call.requireAuthenticatedCaller(config, authManager) ?: return@put
                val request = runCatching { call.receive<RenameFolderRequest>() }.getOrNull()
                if (request == null) {
                    call.respondApiError(
                        status = HttpStatusCode.BadRequest,
                        error = "invalid_folder_update",
                        message = "Valid JSON rename payload is required",
                    )
                    return@put
                }

                val cleanNewName = MediaFolderIndexer.normalizeFolderPath(request.newName)
                if (cleanNewName == null) {
                    call.respondApiError(
                        status = HttpStatusCode.BadRequest,
                        error = "invalid_folder_name",
                        message = "New folder name must not be blank",
                    )
                    return@put
                }

                val cleanOldName = MediaFolderIndexer.normalizeFolderPath(request.oldName)
                if (!request.isMoviesBucket && cleanOldName == null) {
                    call.respondApiError(
                        status = HttpStatusCode.BadRequest,
                        error = "invalid_folder_name",
                        message = "Source folder name is required",
                    )
                    return@put
                }

                val affected = mediaRepository.renameFolder(
                    oldName = cleanOldName,
                    newName = cleanNewName,
                    isMoviesBucket = request.isMoviesBucket,
                )
                if (affected <= 0) {
                    call.respondApiError(
                        status = HttpStatusCode.NotFound,
                        error = "folder_not_found",
                        message = "Folder not found or empty",
                    )
                    return@put
                }

                call.respond(FolderMutationResponse(folderName = cleanNewName, affectedCount = affected))
            }

            delete {
                call.requireAuthenticatedCaller(config, authManager) ?: return@delete
                val isMovies = call.request.queryParameters["movies"].equals("true", ignoreCase = true)
                val cleanName = MediaFolderIndexer.normalizeFolderPath(call.request.queryParameters["name"])

                if (!isMovies && cleanName == null) {
                    call.respondApiError(
                        status = HttpStatusCode.BadRequest,
                        error = "invalid_folder_name",
                        message = "Folder name or movies=true is required",
                    )
                    return@delete
                }

                val affected = mediaRepository.deleteFolder(
                    folderName = cleanName,
                    isMoviesBucket = isMovies,
                )
                if (affected <= 0) {
                    call.respondApiError(
                        status = HttpStatusCode.NotFound,
                        error = "folder_not_found",
                        message = "Folder not found or empty",
                    )
                    return@delete
                }

                call.respond(
                    FolderMutationResponse(
                        folderName = cleanName ?: "Movies & Videos",
                        affectedCount = affected,
                    ),
                )
            }
        }

        get("/{id}") {
            call.requireAuthenticatedCaller(config, authManager) ?: return@get
            val id = call.parameters["id"].orEmpty()
            if (!MediaIdValidator.isValid(id)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_media_id",
                    message = "Invalid media identifier",
                )
                return@get
            }

            val media = withContext(Dispatchers.IO) { mediaRepository.getMedia(id) }
            if (media == null) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "media_not_found",
                    message = "Media item not found",
                )
                return@get
            }

            val enriched = if (media.codecInfo != null) {
                media
            } else {
                val codec = withContext(Dispatchers.IO) { mediaRepository.getCodecInfo(media.id) }
                media.copy(codecInfo = codec)
            }
            call.respond(enriched)
        }

        put("/{id}") {
            call.requireAuthenticatedCaller(config, authManager) ?: return@put
            val id = call.parameters["id"].orEmpty()
            if (!MediaIdValidator.isValid(id)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_media_id",
                    message = "Invalid media identifier",
                )
                return@put
            }

            val request = runCatching { call.receive<UpdateMediaRequest>() }.getOrNull()
            if (request == null) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_media_update",
                    message = "Valid JSON update payload is required",
                )
                return@put
            }

            val cleanTitle = request.title
                ?.filter { !it.isISOControl() }
                ?.trim()
                ?.take(200)
                ?.takeIf { it.isNotEmpty() }
            if (request.title != null && cleanTitle == null) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_title",
                    message = "Title must not be blank",
                )
                return@put
            }

            val cleanSeries = MediaFolderIndexer.normalizeFolderPath(request.seriesName)

            val updated = mediaRepository.updateMedia(
                id = id,
                title = cleanTitle,
                seriesName = cleanSeries,
                clearSeries = request.clearSeries,
                sortOrder = request.sortOrder,
            )
            if (updated == null) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "media_not_found",
                    message = "Media item not found",
                )
                return@put
            }

            call.respond(updated)
        }

        delete("/{id}") {
            call.requireAuthenticatedCaller(config, authManager) ?: return@delete
            val id = call.parameters["id"].orEmpty()
            if (!MediaIdValidator.isValid(id)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_media_id",
                    message = "Invalid media identifier",
                )
                return@delete
            }

            val deleted = mediaRepository.deleteMedia(id)
            if (!deleted) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "media_not_found",
                    message = "Media item not found",
                )
                return@delete
            }

            call.respond(DeleteMediaResponse(id = id, deleted = true))
        }

        get("/{id}/thumbnail") {
            call.requireAuthenticatedCaller(config, authManager) ?: return@get
            val id = call.parameters["id"].orEmpty()
            if (!MediaIdValidator.isValid(id)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_media_id",
                    message = "Invalid media identifier",
                )
                return@get
            }

            val mediaExists = withContext(Dispatchers.IO) { mediaRepository.getMedia(id) != null }
            if (!mediaExists) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "media_not_found",
                    message = "Media item not found",
                )
                return@get
            }

            val jpeg = withContext(Dispatchers.IO) { mediaRepository.loadThumbnailJpeg(id) }
            if (jpeg == null || jpeg.isEmpty()) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "thumbnail_unavailable",
                    message = "Thumbnail could not be generated for this media item",
                )
                return@get
            }

            call.response.header(HttpHeaders.CacheControl, "private, max-age=86400")
            call.respondBytes(
                bytes = jpeg,
                contentType = ContentType.Image.JPEG,
                status = HttpStatusCode.OK,
            )
        }

        get("/{id}/subtitles") {
            call.requireAuthenticatedCaller(config, authManager) ?: return@get
            val id = call.parameters["id"].orEmpty()
            if (!MediaIdValidator.isValid(id)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_media_id",
                    message = "Invalid media identifier",
                )
                return@get
            }

            val mediaExists = withContext(Dispatchers.IO) { mediaRepository.getMedia(id) != null }
            if (!mediaExists) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "media_not_found",
                    message = "Media item not found",
                )
                return@get
            }

            val tracks = withContext(Dispatchers.IO) {
                subtitleRepository.listSubtitles(id).map { track ->
                    track.copy(url = "/api/media/$id/subtitles/${track.id}.vtt")
                }
            }
            call.respond(SubtitleListResponse(mediaId = id, tracks = tracks))
        }

        get("/{id}/subtitles/{trackFile}") {
            val id = call.parameters["id"].orEmpty()
            if (!MediaIdValidator.isValid(id)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_media_id",
                    message = "Invalid media identifier",
                )
                return@get
            }

            call.requireAuthenticatedCaller(config, authManager, allowStreamTicketForMediaId = id) ?: return@get

            val mediaExists = withContext(Dispatchers.IO) { mediaRepository.getMedia(id) != null }
            if (!mediaExists) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "media_not_found",
                    message = "Media item not found",
                )
                return@get
            }

            val trackFile = call.parameters["trackFile"].orEmpty()
            val trackId = trackFile.removeSuffix(".vtt")
            if (!MediaIdValidator.isValid(trackId)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_subtitle_id",
                    message = "Invalid subtitle track identifier",
                )
                return@get
            }

            val vtt = withContext(Dispatchers.IO) {
                subtitleRepository.loadSubtitleWebVtt(id, trackId)
            }
            if (vtt == null) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "subtitle_not_found",
                    message = "Subtitle track not found",
                )
                return@get
            }

            call.respondText(text = vtt, contentType = TEXT_VTT, status = HttpStatusCode.OK)
        }

        get("/{id}/playlist.m3u") {
            val caller = call.requireAuthenticatedCaller(config, authManager) ?: return@get
            val id = call.parameters["id"].orEmpty()
            if (!MediaIdValidator.isValid(id)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_media_id",
                    message = "Invalid media identifier",
                )
                return@get
            }

            val media = mediaRepository.getMedia(id)
            if (media == null) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "media_not_found",
                    message = "Media item not found",
                )
                return@get
            }

            val hostHeader = call.request.headers[HttpHeaders.Host]
                ?.filter { !it.isISOControl() }
                ?.takeIf { it.isNotBlank() }
                ?: "${call.request.origin.serverHost}:${call.request.origin.serverPort}"
            val scheme = call.request.origin.scheme

            val querySuffix = if (config.requireAuth && caller is AuthenticatedCaller.Paired) {
                val ticket = authManager.issueStreamTicket(caller.device.id, media.id)
                "?ticket=$ticket"
            } else {
                ""
            }

            val safeTitle = media.title.replace("\r", " ").replace("\n", " ").trim().ifEmpty { media.id }
            val streamUrl = "$scheme://$hostHeader/api/media/${media.id}/stream$querySuffix"
            val m3u = "#EXTM3U\n#EXTINF:-1,$safeTitle\n$streamUrl\n"

            call.response.header(
                HttpHeaders.ContentDisposition,
                "attachment; filename=\"filome-${media.id}.m3u\"",
            )
            call.respondText(text = m3u, contentType = AUDIO_M3U, status = HttpStatusCode.OK)
        }

        get("/{id}/audio.wav") {
            val id = call.parameters["id"].orEmpty()
            if (!MediaIdValidator.isValid(id)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_media_id",
                    message = "Invalid media identifier",
                )
                return@get
            }

            call.requireAuthenticatedCaller(config, authManager, allowStreamTicketForMediaId = id) ?: return@get

            val mediaExists = withContext(Dispatchers.IO) { mediaRepository.getMedia(id) != null }
            if (!mediaExists) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "media_not_found",
                    message = "Media item not found",
                )
                return@get
            }

            val startMs = call.request.queryParameters["startMs"]?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val audioHandle = withContext(Dispatchers.IO) { mediaRepository.openAudioPcmStream(id, startMs) }
            if (audioHandle == null) {
                call.respondApiError(
                    status = HttpStatusCode.UnsupportedMediaType,
                    error = "audio_decode_unavailable",
                    message = "No native audio decoder available on host device for this track",
                )
                return@get
            }

            try {
                call.respond(WavAudioStreamContent(audioHandle))
            } catch (t: Throwable) {
                runCatching { audioHandle.close() }
                throw t
            }
        }

        get("/{id}/stream") {
            val id = call.parameters["id"].orEmpty()
            if (!MediaIdValidator.isValid(id)) {
                call.respondApiError(
                    status = HttpStatusCode.BadRequest,
                    error = "invalid_media_id",
                    message = "Invalid media identifier",
                )
                return@get
            }

            call.requireAuthenticatedCaller(config, authManager, allowStreamTicketForMediaId = id) ?: return@get

            val media = mediaRepository.getMedia(id)
            if (media == null) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "media_not_found",
                    message = "Media item not found",
                )
                return@get
            }

            val rangeHeader = call.request.headers[HttpHeaders.Range]
            when (val parsed = ByteRangeParser.parse(rangeHeader, media.fileSize)) {
                RangeParseResult.Unsatisfiable -> {
                    call.response.header(HttpHeaders.AcceptRanges, "bytes")
                    call.response.header(HttpHeaders.ContentRange, "bytes */${media.fileSize}")
                    call.respondApiError(
                        status = HttpStatusCode.RequestedRangeNotSatisfiable,
                        error = "range_not_satisfiable",
                        message = "Requested byte range is not satisfiable",
                    )
                }

                RangeParseResult.NoRange -> {
                    call.respond(
                        RangeStreamContent(
                            media = media,
                            range = null,
                            isPartial = false,
                            openStream = { mediaRepository.openStream(media.id) },
                        ),
                    )
                }

                is RangeParseResult.Satisfiable -> {
                    call.respond(
                        RangeStreamContent(
                            media = media,
                            range = parsed.range,
                            isPartial = true,
                            openStream = { mediaRepository.openStream(media.id) },
                        ),
                    )
                }
            }
        }
    }
}
