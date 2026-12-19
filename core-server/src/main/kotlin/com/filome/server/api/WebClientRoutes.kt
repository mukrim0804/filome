package com.filome.server.api

import com.filome.server.ServerConfig
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.withCharset
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

private val SAFE_ASSET_NAME = Regex("^[A-Za-z0-9._-]{1,128}$")
private val ROOT_WEB_BRAND_FILES = setOf(
    "favicon.ico",
    "favicon.svg",
    "favicon-16.png",
    "favicon-32.png",
    "favicon-48.png",
    "apple-touch-icon.png",
    "icon-192.png",
    "icon-512.png",
    "maskable-512.png",
    "site.webmanifest",
)
private val RESOURCE_ANCHOR = ServerConfig::class.java

internal fun Route.registerWebClientRoutes(config: ServerConfig) {
    get("/") {
        val indexBytes = loadClasspathResource("web/index.html")
        if (indexBytes != null) {
            call.response.header(HttpHeaders.CacheControl, "no-cache")
            call.respondBytes(
                bytes = indexBytes,
                contentType = ContentType.Text.Html.withCharset(Charsets.UTF_8),
                status = HttpStatusCode.OK,
            )
        } else {
            call.respondText(
                text = fallbackLandingHtml(config),
                contentType = ContentType.Text.Html.withCharset(Charsets.UTF_8),
            )
        }
    }

    get("/assets/{fileName}") {
        val fileName = call.parameters["fileName"].orEmpty()
        if (!SAFE_ASSET_NAME.matches(fileName) || fileName.contains("..")) {
            call.respondApiError(
                status = HttpStatusCode.BadRequest,
                error = "invalid_asset_name",
                message = "Invalid static asset name",
            )
            return@get
        }

        val assetBytes = loadClasspathResource("web/assets/$fileName")
        if (assetBytes == null) {
            call.respondApiError(
                status = HttpStatusCode.NotFound,
                error = "asset_not_found",
                message = "Static asset not found",
            )
            return@get
        }

        call.response.header(HttpHeaders.CacheControl, "public, max-age=31536000, immutable")
        call.respondBytes(
            bytes = assetBytes,
            contentType = contentTypeForAsset(fileName),
            status = HttpStatusCode.OK,
        )
    }

    for (rootFile in ROOT_WEB_BRAND_FILES) {
        get("/$rootFile") {
            val bytes = loadClasspathResource("web/$rootFile")
            if (bytes == null) {
                call.respondApiError(
                    status = HttpStatusCode.NotFound,
                    error = "asset_not_found",
                    message = "Web icon resource not found",
                )
                return@get
            }
            call.response.header(HttpHeaders.CacheControl, "public, max-age=86400")
            call.respondBytes(
                bytes = bytes,
                contentType = contentTypeForAsset(rootFile),
                status = HttpStatusCode.OK,
            )
        }
    }
}

private fun loadClasspathResource(path: String): ByteArray? =
    RESOURCE_ANCHOR.classLoader?.getResourceAsStream(path)?.use { it.readBytes() }

private fun contentTypeForAsset(fileName: String): ContentType =
    when (fileName.substringAfterLast('.', "").lowercase()) {
        "js", "mjs" -> ContentType.Application.JavaScript.withCharset(Charsets.UTF_8)
        "css" -> ContentType.Text.CSS.withCharset(Charsets.UTF_8)
        "svg" -> ContentType.Image.SVG
        "png" -> ContentType.Image.PNG
        "ico" -> ContentType("image", "x-icon")
        "webp" -> ContentType("image", "webp")
        "webmanifest" -> ContentType("application", "manifest+json").withCharset(Charsets.UTF_8)
        "json" -> ContentType.Application.Json.withCharset(Charsets.UTF_8)
        "woff2" -> ContentType("font", "woff2")
        else -> ContentType.Application.OctetStream
    }

private fun fallbackLandingHtml(config: ServerConfig): String =
    """
    <!DOCTYPE html>
    <html lang="en">
    <head>
        <meta charset="UTF-8" />
        <meta name="viewport" content="width=device-width, initial-scale=1.0" />
        <title>FILOME — Local Media Server</title>
    </head>
    <body>
        <h1>FILOME Server is Online</h1>
        <p>Film Local Time (${config.appVersion}) running on ${config.deviceName}.</p>
    </body>
    </html>
    """.trimIndent()
