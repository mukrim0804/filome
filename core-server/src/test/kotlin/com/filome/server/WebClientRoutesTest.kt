package com.filome.server

import com.filome.server.api.configureFilomeServer
import com.filome.server.model.ApiErrorResponse
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WebClientRoutesTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `root serves bundled React Vite SPA and hashed JS CSS assets with immutable cache headers`() = testApplication {
        application {
            configureFilomeServer(ServerConfig(requireAuth = true))
        }

        // Root SPA HTML must be public (even when requireAuth=true) so browsers can load pairing UI
        val indexResp = client.get("/")
        assertEquals(HttpStatusCode.OK, indexResp.status)
        assertTrue(indexResp.headers[HttpHeaders.ContentType].orEmpty().startsWith("text/html"))
        assertEquals("no-cache", indexResp.headers[HttpHeaders.CacheControl])
        val html = indexResp.bodyAsText()
        assertTrue(html.contains("<div id=\"root\">"), "Expected bundled React mount element")

        val jsMatch = Regex("""/assets/([A-Za-z0-9._-]+\.js)""").find(html)
        val cssMatch = Regex("""/assets/([A-Za-z0-9._-]+\.css)""").find(html)
        assertNotNull(jsMatch, "Expected bundled JS asset reference in index.html")
        assertNotNull(cssMatch, "Expected bundled CSS asset reference in index.html")

        val jsResp = client.get("/assets/${jsMatch.groupValues[1]}")
        assertEquals(HttpStatusCode.OK, jsResp.status)
        assertTrue(jsResp.headers[HttpHeaders.ContentType].orEmpty().contains("javascript"))
        assertTrue(jsResp.headers[HttpHeaders.CacheControl].orEmpty().contains("immutable"))
        assertTrue(jsResp.bodyAsText().length > 1000)

        val cssResp = client.get("/assets/${cssMatch.groupValues[1]}")
        assertEquals(HttpStatusCode.OK, cssResp.status)
        assertTrue(cssResp.headers[HttpHeaders.ContentType].orEmpty().startsWith("text/css"))
        assertTrue(cssResp.headers[HttpHeaders.CacheControl].orEmpty().contains("immutable"))
    }

    @Test
    fun `static asset route rejects traversal attempts and returns 404 JSON for missing files`() = testApplication {
        application {
            configureFilomeServer(ServerConfig(requireAuth = true))
        }

        for (bad in listOf("..%2Findex.html", "foo..bar.js", "bad%20name.js")) {
            val resp = client.get("/assets/$bad")
            assertEquals(HttpStatusCode.BadRequest, resp.status, "Expected 400 for asset: $bad")
            val err = json.decodeFromString<ApiErrorResponse>(resp.bodyAsText())
            assertEquals("invalid_asset_name", err.error)
        }

        val missing = client.get("/assets/does-not-exist.js")
        assertEquals(HttpStatusCode.NotFound, missing.status)
        val err = json.decodeFromString<ApiErrorResponse>(missing.bodyAsText())
        assertEquals("asset_not_found", err.error)
    }

    @Test
    fun `root brand icon and webmanifest routes serve bundled web assets publicly`() = testApplication {
        application {
            configureFilomeServer(ServerConfig(requireAuth = true))
        }

        val faviconSvg = client.get("/favicon.svg")
        assertEquals(HttpStatusCode.OK, faviconSvg.status)
        assertTrue(faviconSvg.headers[HttpHeaders.ContentType].orEmpty().startsWith("image/svg+xml"))
        assertTrue(faviconSvg.bodyAsText().contains("<svg"))

        val faviconIco = client.get("/favicon.ico")
        assertEquals(HttpStatusCode.OK, faviconIco.status)
        assertTrue(faviconIco.headers[HttpHeaders.ContentType].orEmpty().startsWith("image/x-icon"))
        assertTrue(faviconIco.bodyAsBytes().isNotEmpty())

        val icon192 = client.get("/icon-192.png")
        assertEquals(HttpStatusCode.OK, icon192.status)
        assertTrue(icon192.headers[HttpHeaders.ContentType].orEmpty().startsWith("image/png"))
        assertTrue(icon192.bodyAsBytes().size > 100)

        val manifest = client.get("/site.webmanifest")
        assertEquals(HttpStatusCode.OK, manifest.status)
        assertTrue(manifest.headers[HttpHeaders.ContentType].orEmpty().startsWith("application/manifest+json"))
        assertTrue(manifest.bodyAsText().contains("\"FILOME\""))
    }
}
