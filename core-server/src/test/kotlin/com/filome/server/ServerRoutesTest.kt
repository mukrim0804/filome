package com.filome.server

import com.filome.server.api.configureFilomeServer
import com.filome.server.model.ApiErrorResponse
import com.filome.server.model.HealthResponse
import com.filome.server.model.ServerInfoResponse
import com.filome.server.model.ServerStatusResponse
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerRoutesTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `health endpoint returns ok status`() = testApplication {
        application {
            configureFilomeServer(ServerConfig(deviceName = "Pixel Test"))
        }

        val response = client.get("/health")
        assertEquals(HttpStatusCode.OK, response.status)

        val payload = json.decodeFromString<HealthResponse>(response.bodyAsText())
        assertEquals("ok", payload.status)
        assertEquals("filome", payload.service)
        assertTrue(payload.uptimeMs >= 0L)
    }

    @Test
    fun `server status endpoint returns online state`() = testApplication {
        application {
            configureFilomeServer(ServerConfig(deviceName = "Pixel Test"))
        }

        val response = client.get("/api/server/status")
        assertEquals(HttpStatusCode.OK, response.status)

        val payload = json.decodeFromString<ServerStatusResponse>(response.bodyAsText())
        assertEquals("online", payload.status)
        assertTrue(payload.running)
        assertEquals(0, payload.activeSessions)
        assertEquals(0, payload.pairedClients)
    }

    @Test
    fun `server info endpoint returns filome metadata and direct play capabilities`() = testApplication {
        application {
            configureFilomeServer(
                ServerConfig(
                    deviceName = "Galaxy S24",
                    appVersion = "0.1.0-alpha",
                ),
            )
        }

        val response = client.get("/api/server/info")
        assertEquals(HttpStatusCode.OK, response.status)

        val payload = json.decodeFromString<ServerInfoResponse>(response.bodyAsText())
        assertEquals("FILOME", payload.name)
        assertEquals("0.1.0-alpha", payload.version)
        assertEquals("Galaxy S24", payload.deviceName)
        assertTrue(payload.capabilities.directPlay)
        assertTrue(payload.capabilities.httpRange)
        assertTrue(payload.capabilities.subtitlesWebVtt)
        assertFalse(payload.capabilities.transcoding)
    }

    @Test
    fun `head request succeeds with empty body`() = testApplication {
        application {
            configureFilomeServer(ServerConfig())
        }

        val response = client.head("/api/server/status")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("", response.bodyAsText())
    }

    @Test
    fun `unknown route returns json 404`() = testApplication {
        application {
            configureFilomeServer(ServerConfig())
        }

        val response = client.get("/api/does-not-exist")
        assertEquals(HttpStatusCode.NotFound, response.status)

        val payload = json.decodeFromString<ApiErrorResponse>(response.bodyAsText())
        assertEquals("not_found", payload.error)
    }
}
