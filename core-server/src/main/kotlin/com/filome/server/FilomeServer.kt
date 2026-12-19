package com.filome.server

import com.filome.server.api.configureFilomeServer
import com.filome.server.auth.AuthManager
import com.filome.server.media.EmptyMediaRepository
import com.filome.server.media.MediaRepository
import com.filome.server.playback.InMemoryPlaybackStore
import com.filome.server.playback.PlaybackStore
import com.filome.server.subtitle.EmptySubtitleRepository
import com.filome.server.subtitle.SubtitleRepository
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ServerRuntimeState(
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val activeSessionsProvider: () -> Int = { 0 },
    private val pairedClientsProvider: () -> Int = { 0 },
) {
    private val startedAtMs = clockMs()

    fun uptimeMs(): Long = (clockMs() - startedAtMs).coerceAtLeast(0L)
    fun activeSessionsCount(): Int = activeSessionsProvider()
    fun pairedClientsCount(): Int = pairedClientsProvider()
}

sealed interface FilomeServerState {
    data object Stopped : FilomeServerState
    data object Starting : FilomeServerState
    data class Running(val port: Int, val startedAtMs: Long) : FilomeServerState
    data class Error(val message: String) : FilomeServerState
}

class FilomeServer(
    private val config: ServerConfig = ServerConfig(),
    private val mediaRepository: MediaRepository = EmptyMediaRepository,
    val authManager: AuthManager = AuthManager(),
    private val playbackStore: PlaybackStore = InMemoryPlaybackStore(),
    private val subtitleRepository: SubtitleRepository = EmptySubtitleRepository,
) {
    private val lock = Any()
    private var engine: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    private val _state = MutableStateFlow<FilomeServerState>(FilomeServerState.Stopped)
    val state: StateFlow<FilomeServerState> = _state.asStateFlow()

    fun start(): Boolean {
        synchronized(lock) {
            if (engine != null) return true
            _state.value = FilomeServerState.Starting
            return try {
                val startedAt = System.currentTimeMillis()
                val runtimeState = ServerRuntimeState(
                    activeSessionsProvider = { playbackStore.countActiveSessions() },
                    pairedClientsProvider = { authManager.countDevices() },
                )
                val server = embeddedServer(
                    factory = CIO,
                    host = config.host,
                    port = config.port,
                ) {
                    configureFilomeServer(
                        config = config,
                        runtimeState = runtimeState,
                        mediaRepository = mediaRepository,
                        authManager = authManager,
                        playbackStore = playbackStore,
                        subtitleRepository = subtitleRepository,
                    )
                }
                server.start(wait = false)
                engine = server
                _state.value = FilomeServerState.Running(
                    port = config.port,
                    startedAtMs = startedAt,
                )
                true
            } catch (t: Throwable) {
                engine = null
                _state.value = FilomeServerState.Error(t.message ?: "Failed to start server")
                false
            }
        }
    }

    fun stop(
        gracePeriodMillis: Long = 1_000L,
        timeoutMillis: Long = 2_000L,
    ) {
        val current = synchronized(lock) {
            val existing = engine
            engine = null
            existing
        }
        try {
            current?.stop(gracePeriodMillis, timeoutMillis)
        } finally {
            _state.value = FilomeServerState.Stopped
        }
    }
}
