package com.filome.app

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Typeface
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.TypedValue
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.filome.app.storage.SafMediaRepository
import com.filome.app.storage.SafSubtitleRepository
import com.filome.app.storage.SidecarSubtitleEntry
import com.filome.app.ui.components.CalIcons
import com.filome.app.ui.screens.extensionLabel
import com.filome.app.ui.screens.formatSize
import com.filome.app.ui.theme.CalMediaColors
import com.filome.app.ui.theme.CalMediaTextStyles
import com.filome.app.ui.theme.CalMediaTheme
import com.filome.server.model.MediaItem
import com.filome.server.subtitle.SrtToWebVttConverter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class PlayerPanel { SPEED, AUDIO, SUBTITLE, ASPECT, SLEEP, MORE }

@OptIn(UnstableApi::class)
private enum class PlayerAspectMode(val label: String, val resizeMode: Int) {
    FIT("Fit (Default)", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    CROP("Crop / Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    STRETCH("Stretch / Fill", AspectRatioFrameLayout.RESIZE_MODE_FILL),
    FIXED_WIDTH("Fit Width", AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH),
    FIXED_HEIGHT("Fit Height", AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT),
}

private data class SelectableTrack(
    val id: String,
    val label: String,
    val subLabel: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val selected: Boolean,
)

private data class OsDisplay(
    val label: String,
    val progress: Float? = null,
)

private data class LocalSubCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

private data class LoadedMediaPayload(
    val item: MediaItem,
    val uri: Uri,
    val progress: com.filome.server.playback.WatchProgressRecord?,
    val sidecars: List<SidecarSubtitleEntry>,
    val autoSidecar: SidecarSubtitleEntry?,
    val autoCues: List<LocalSubCue>,
)

private val VTT_CUE_TIME_REGEX = Regex(
    """^(?:(\d{1,2}):)?(\d{2}):(\d{2})[.,](\d{1,3})\s*-->\s*(?:(\d{1,2}):)?(\d{2}):(\d{2})[.,](\d{1,3})""",
)
private val VTT_TAG_STRIP = Regex("""<[^>]+>""")

private fun parseVttCues(vtt: String): List<LocalSubCue> {
    val lines = vtt.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val out = ArrayList<LocalSubCue>()
    var i = 0
    while (i < lines.size) {
        val m = VTT_CUE_TIME_REGEX.find(lines[i].trim())
        if (m == null) {
            i++
            continue
        }
        val startMs = vttGroupsToMs(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4])
        val endMs = vttGroupsToMs(m.groupValues[5], m.groupValues[6], m.groupValues[7], m.groupValues[8])
        i++
        val buf = mutableListOf<String>()
        while (i < lines.size && lines[i].trim().isNotEmpty()) {
            val clean = lines[i].replace(VTT_TAG_STRIP, "").trim()
            if (clean.isNotEmpty()) buf.add(clean)
            i++
        }
        if (buf.isNotEmpty() && endMs > startMs) {
            out.add(LocalSubCue(startMs, endMs, buf.joinToString("\n")))
        }
    }
    return out
}

private fun vttGroupsToMs(h: String, m: String, s: String, ms: String): Long {
    val hours = h.toLongOrNull() ?: 0L
    val mins = m.toLongOrNull() ?: 0L
    val secs = s.toLongOrNull() ?: 0L
    val millis = ms.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
    return (hours * 3600L + mins * 60L + secs) * 1000L + millis
}

class LocalPlayerActivity : ComponentActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var repository: SafMediaRepository
    private lateinit var playerPrefs: SharedPreferences
    private var exoPlayer: ExoPlayer? = null
    private var heartbeatJob: Job? = null
    private var positionTickerJob: Job? = null
    private var hideControlsJob: Job? = null
    private var osdHideJob: Job? = null
    private var sleepTimerJob: Job? = null

    private var playlistIds: List<String> = emptyList()
    private var currentMediaId: String = ""
    private var currentMediaItem by mutableStateOf<MediaItem?>(null)
    private var lastLoadedExoItem: ExoMediaItem? = null
    private var attemptedResumeMs: Long = 0L
    private var retriedFromZero: Boolean = false
    private var appliedAutoOrientationForMedia: Boolean = false

    private var isMediaLoaded: Boolean = false
    private var wasPlaying: Boolean = false
    private var hasUnsavedPlaybackChange: Boolean = false
    private var ignoreNextSeekEvent: Boolean = false
    private var lastKnownSyncUpdatedAt: Long = 0L

    // UI State (Always Dark Stage per DESIGN.md)
    private var currentTitle by mutableStateOf("Loading...")
    private var syncStatusText by mutableStateOf("Syncing...")
    private var errorText by mutableStateOf<String?>(null)
    private var videoResolutionText by mutableStateOf<String?>(null)
    private var hasPrev by mutableStateOf(false)
    private var hasNext by mutableStateOf(false)

    private var isPlaying by mutableStateOf(false)
    private var positionMs by mutableLongStateOf(0L)
    private var durationMs by mutableLongStateOf(0L)
    private var bufferedMs by mutableLongStateOf(0L)
    private var showRemaining by mutableStateOf(false)

    private var controlsVisible by mutableStateOf(true)
    private var isLocked by mutableStateOf(false)
    private var showUnlockPill by mutableStateOf(false)
    private var activePanel by mutableStateOf<PlayerPanel?>(null)
    private var osd by mutableStateOf<OsDisplay?>(null)
    private var speedBoostActive by mutableStateOf(false)

    private var playbackSpeed by mutableFloatStateOf(1.0f)
    private var seekStepSec by mutableIntStateOf(10)
    private var autoPlayNextEnabled by mutableStateOf(true)
    private var resumeLastPositionEnabled by mutableStateOf(true)
    private var isLooping by mutableStateOf(false)
    private var isMuted by mutableStateOf(false)
    private var appVolume by mutableFloatStateOf(1.0f)
    private var aspectMode by mutableStateOf(PlayerAspectMode.FIT)
    private var autoOrientationEnabled by mutableStateOf(true)

    private var audioTracks by mutableStateOf<List<SelectableTrack>>(emptyList())
    private var subtitleTracks by mutableStateOf<List<SelectableTrack>>(emptyList())
    private var autoSidecars by mutableStateOf<List<SidecarSubtitleEntry>>(emptyList())
    private var activeSidecarTrackId by mutableStateOf<String?>(null)
    private var subtitlesDisabled by mutableStateOf(false)

    // Manual Imported Subtitle & Full Subtitle Studio Customization
    private var importedSubName by mutableStateOf<String?>(null)
    private var importedSubCues by mutableStateOf<List<LocalSubCue>>(emptyList())
    private var usingImportedSub by mutableStateOf(false)
    private var subDelaySec by mutableFloatStateOf(0f)
    private var subSpeedFactor by mutableFloatStateOf(1.0f)
    private var subFontSizeSp by mutableFloatStateOf(18f)
    private var subVerticalOffsetDp by mutableFloatStateOf(0f)
    private var subTextColorArgb by mutableIntStateOf(0xFFFFFFFF.toInt())
    private var subBgColorArgb by mutableIntStateOf(0xFF101010.toInt())
    private var subBgOpacity by mutableFloatStateOf(0.78f)
    private var subOutlineEnabled by mutableStateOf(true)

    private var sleepDigits by mutableStateOf("")
    private var sleepFinishVideo by mutableStateOf(false)
    private var sleepRemainingSec by mutableStateOf<Int?>(null)
    private var clockBatteryText by mutableStateOf("")

    private var lastDoubleTapDir by mutableIntStateOf(0)
    private var lastDoubleTapAtMs by mutableLongStateOf(0L)
    private var doubleTapAccumSec by mutableIntStateOf(0)

    private val importSubtitleLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            importSubtitleFromSafUri(uri)
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        repository = SafMediaRepository.getInstance(applicationContext)
        playerPrefs = getSharedPreferences(PLAYER_PREFS_NAME, Context.MODE_PRIVATE)
        loadSavedPlayerPrefs()

        val initialId = intent.getStringExtra(EXTRA_MEDIA_ID)
        if (initialId.isNullOrBlank()) {
            finish()
            return
        }
        playlistIds = intent.getStringArrayListExtra(EXTRA_PLAYLIST_IDS)?.takeIf { it.isNotEmpty() }
            ?: listOf(initialId)

        // Keyframe-aligned seeking prevents HEVC + AC-3 audio/video desync on rapid skip
        val player = ExoPlayer.Builder(this)
            .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            .build()
            .also { instance ->
                instance.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(playing: Boolean) {
                        isPlaying = playing
                        if (playing) {
                            wasPlaying = true
                            hasUnsavedPlaybackChange = true
                            scheduleControlsAutoHide()
                        } else if (wasPlaying) {
                            wasPlaying = false
                            hasUnsavedPlaybackChange = true
                            saveCurrentProgressNow()
                            controlsVisible = true
                        }
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_READY) {
                            errorText = null
                            val d = instance.duration
                            if (d != C.TIME_UNSET && d > 0L) durationMs = d
                        }
                        if (playbackState == Player.STATE_ENDED) {
                            wasPlaying = false
                            hasUnsavedPlaybackChange = true
                            saveCurrentProgressNow(forceEnded = true)
                            controlsVisible = true
                            if (sleepRemainingSec != null && sleepRemainingSec!! <= 0 && sleepFinishVideo) {
                                sleepRemainingSec = null
                                showOsd("Sleep timer ended")
                            } else if (autoPlayNextEnabled && hasNext && !isLooping) {
                                stepEpisode(1)
                            }
                        }
                    }

                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        if (videoSize.width > 0 && videoSize.height > 0) {
                            videoResolutionText = "${videoSize.width}×${videoSize.height}"
                            if (autoOrientationEnabled && !appliedAutoOrientationForMedia) {
                                appliedAutoOrientationForMedia = true
                                requestedOrientation = if (videoSize.width >= videoSize.height) {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                } else {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                                }
                            }
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        // Auto-fallback to 00:00 if resume timestamp caused decoder/seek failure (prevents blank screen)
                        val exoItem = lastLoadedExoItem
                        if (attemptedResumeMs > 0L && !retriedFromZero && exoItem != null) {
                            retriedFromZero = true
                            attemptedResumeMs = 0L
                            ignoreNextSeekEvent = true
                            positionMs = 0L
                            syncStatusText = "Restarted at 0:00"
                            showOsd("Resume failed — starting from 0:00")
                            instance.setMediaItem(exoItem, 0L)
                            instance.prepare()
                            instance.playWhenReady = true
                        } else {
                            errorText = "Playback error (${error.errorCodeName}). Tap Retry from 0:00."
                            controlsVisible = true
                        }
                    }

                    override fun onTracksChanged(tracks: Tracks) {
                        refreshSelectableTracks(tracks)
                    }

                    override fun onPositionDiscontinuity(
                        oldPosition: Player.PositionInfo,
                        newPosition: Player.PositionInfo,
                        reason: Int,
                    ) {
                        if (reason == Player.DISCONTINUITY_REASON_SEEK && isMediaLoaded) {
                            if (ignoreNextSeekEvent) {
                                ignoreNextSeekEvent = false
                                return
                            }
                            positionMs = instance.currentPosition.coerceAtLeast(0L)
                            hasUnsavedPlaybackChange = true
                            saveCurrentProgressNow()
                        }
                    }
                })
            }
        exoPlayer = player

        setContent {
            CalMediaTheme(darkTheme = true) {
                PlayerFiveLayerScreen(player = player)
            }
        }

        loadMedia(initialId)
        startHeartbeatLoop()
        startPositionTicker()
        startClockTicker()
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveFullscreen()
        val player = exoPlayer ?: return
        val mediaId = currentMediaId.ifBlank { return }
        if (!isMediaLoaded || player.isPlaying || hasUnsavedPlaybackChange) return

        scope.launch {
            val latest = withContext(Dispatchers.IO) {
                repository.playbackStore.getProgress(mediaId)
            } ?: return@launch
            if (latest.updatedAt > lastKnownSyncUpdatedAt) {
                lastKnownSyncUpdatedAt = latest.updatedAt
                if (!latest.completed && latest.positionMs > 0L && abs(player.currentPosition - latest.positionMs) > 2_000L) {
                    ignoreNextSeekEvent = true
                    player.seekTo(latest.positionMs)
                    positionMs = latest.positionMs
                    syncStatusText = "Synced ${formatDuration(latest.positionMs)}"
                } else if (latest.completed) {
                    syncStatusText = "Watched (${formatDuration(latest.positionMs)})"
                }
            }
        }
    }

    override fun onPause() {
        if (exoPlayer?.isPlaying == true) {
            hasUnsavedPlaybackChange = true
        }
        saveCurrentProgressNow()
        wasPlaying = false
        exoPlayer?.pause()
        super.onPause()
    }

    override fun onDestroy() {
        if (exoPlayer?.isPlaying == true) {
            hasUnsavedPlaybackChange = true
        }
        saveCurrentProgressNow()
        heartbeatJob?.cancel()
        positionTickerJob?.cancel()
        hideControlsJob?.cancel()
        osdHideJob?.cancel()
        sleepTimerJob?.cancel()
        exoPlayer?.release()
        exoPlayer = null
        scope.cancel()
        super.onDestroy()
    }

    private fun loadSavedPlayerPrefs() {
        playbackSpeed = playerPrefs.getFloat("default_speed", 1.0f).coerceIn(0.5f, 2.0f)
        seekStepSec = playerPrefs.getInt("seek_step_sec", 10).coerceIn(5, 60)
        autoPlayNextEnabled = playerPrefs.getBoolean("auto_play_next", true)
        resumeLastPositionEnabled = playerPrefs.getBoolean("resume_last_position", true)
        autoOrientationEnabled = playerPrefs.getBoolean("auto_orientation", true)
        val aspectKey = playerPrefs.getString("default_aspect", "FIT") ?: "FIT"
        aspectMode = PlayerAspectMode.entries.firstOrNull { it.name == aspectKey } ?: PlayerAspectMode.FIT
        subFontSizeSp = playerPrefs.getFloat("sub_font_sp", 18f).coerceIn(12f, 34f)
        subVerticalOffsetDp = playerPrefs.getFloat("sub_v_offset_dp", 0f).coerceIn(0f, 160f)
        subTextColorArgb = playerPrefs.getInt("sub_text_color", 0xFFFFFFFF.toInt())
        subBgColorArgb = playerPrefs.getInt("sub_bg_color", 0xFF101010.toInt())
        subBgOpacity = playerPrefs.getFloat("sub_bg_opacity", 0.78f).coerceIn(0f, 1f)
        subOutlineEnabled = playerPrefs.getBoolean("sub_outline", true)
    }

    private fun persistPlayerPrefs() {
        playerPrefs.edit()
            .putBoolean("auto_orientation", autoOrientationEnabled)
            .putFloat("sub_font_sp", subFontSizeSp)
            .putFloat("sub_v_offset_dp", subVerticalOffsetDp)
            .putInt("sub_text_color", subTextColorArgb)
            .putInt("sub_bg_color", subBgColorArgb)
            .putFloat("sub_bg_opacity", subBgOpacity)
            .putBoolean("sub_outline", subOutlineEnabled)
            .apply()
    }

    private fun importSubtitleFromSafUri(uri: Uri) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val displayName = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                        ?: uri.lastPathSegment
                        ?: "subtitle.srt"
                    val rawBytes = contentResolver.openInputStream(uri)?.use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (total < MAX_IMPORTED_SUB_BYTES) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            val take = minOf(n, MAX_IMPORTED_SUB_BYTES - total)
                            out.write(buf, 0, take)
                            total += take
                        }
                        out.toByteArray()
                    } ?: return@runCatching null

                    val text = SafSubtitleRepository.decodeSubtitleBytes(rawBytes)
                    val ext = displayName.substringAfterLast('.', "srt").lowercase(Locale.US)
                    val vtt = SrtToWebVttConverter.convert(text, ext)
                    val cues = parseVttCues(vtt)
                    displayName to cues
                }.getOrNull()
            }

            if (result != null && result.second.isNotEmpty()) {
                activeSidecarTrackId = null
                importedSubName = result.first
                importedSubCues = result.second
                usingImportedSub = true
                subtitlesDisabled = false
                // Disable ExoPlayer built-in text rendering while showing custom imported subtitle
                exoPlayer?.let { p ->
                    p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                }
                showOsd("Loaded ${result.first} (${result.second.size})")
            } else {
                showOsd("Could not parse subtitle file")
            }
        }
    }

    private fun selectSidecarSubtitle(entry: SidecarSubtitleEntry) {
        scope.launch {
            val cues = withContext(Dispatchers.IO) {
                val vtt = repository.subtitleRepository.loadSidecarWebVtt(entry) ?: return@withContext emptyList()
                parseVttCues(vtt)
            }
            if (cues.isNotEmpty()) {
                activeSidecarTrackId = entry.trackId
                importedSubName = entry.fileName
                importedSubCues = cues
                usingImportedSub = true
                subtitlesDisabled = false
                exoPlayer?.let { p ->
                    p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                }
                showOsd("Subtitle: ${entry.label}")
            } else {
                showOsd("Subtitle file could not be parsed")
            }
        }
    }

    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun showOsd(label: String, progress: Float? = null, durationMs: Long = 1_100L) {
        osd = OsDisplay(label, progress)
        osdHideJob?.cancel()
        osdHideJob = scope.launch {
            delay(durationMs)
            osd = null
        }
    }

    private fun scheduleControlsAutoHide() {
        hideControlsJob?.cancel()
        hideControlsJob = scope.launch {
            delay(3_600L)
            if (exoPlayer?.isPlaying == true && activePanel == null) {
                controlsVisible = false
            }
        }
    }

    private fun revealControls() {
        controlsVisible = true
        scheduleControlsAutoHide()
    }

    private fun togglePlayPause() {
        val player = exoPlayer ?: return
        if (player.isPlaying) {
            player.pause()
            showOsd("Pause")
            controlsVisible = true
        } else {
            player.play()
            showOsd("Play")
            scheduleControlsAutoHide()
        }
    }

    private fun seekByDeltaMs(deltaMs: Long, accumulateTap: Boolean = false) {
        val player = exoPlayer ?: return
        val maxDur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: durationMs
        val target = (player.currentPosition + deltaMs).coerceIn(0L, maxDur.coerceAtLeast(1L))
        player.seekTo(target)
        positionMs = target
        val deltaSec = (deltaMs / 1000L).toInt()
        val shownSec = if (accumulateTap) {
            val now = System.currentTimeMillis()
            val dir = if (deltaSec < 0) -1 else 1
            if (dir == lastDoubleTapDir && now - lastDoubleTapAtMs < 1_000L) {
                doubleTapAccumSec += abs(deltaSec)
            } else {
                doubleTapAccumSec = abs(deltaSec)
            }
            lastDoubleTapDir = dir
            lastDoubleTapAtMs = now
            dir * doubleTapAccumSec
        } else {
            deltaSec
        }
        val sign = if (shownSec > 0) "+" else ""
        showOsd("${sign}${shownSec}s · ${formatDuration(target)}")
    }

    private fun applyPlaybackSpeed(speed: Float, showToast: Boolean = true) {
        val clamped = ((speed * 20f).roundToInt() / 20f).coerceIn(0.25f, 4.0f)
        playbackSpeed = clamped
        exoPlayer?.setPlaybackSpeed(clamped)
        if (showToast) showOsd("${"%.2f".format(Locale.US, clamped).removeSuffix("0")}x")
    }

    private fun toggleOrientation() {
        val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        requestedOrientation = if (isLand) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    // Window-scoped brightness only (never mutates Settings.System.SCREEN_BRIGHTNESS)
    private fun readCurrentBrightnessFraction(): Float {
        val cur = window.attributes.screenBrightness
        return if (cur < 0f) 0.5f else cur.coerceIn(0.0f, 1.0f)
    }

    private fun applyBrightnessFraction(fraction: Float) {
        val next = fraction.coerceIn(0.0f, 1.0f)
        val lp = window.attributes
        lp.screenBrightness = next
        window.attributes = lp
        showOsd("Brightness ${(next * 100).roundToInt()}%", progress = next)
    }

    // App-internal player volume only (never mutates global AudioManager stream volume)
    private fun readCurrentVolumeFraction(): Float =
        if (isMuted) 0f else appVolume.coerceIn(0f, 1f)

    private fun applyVolumeFraction(fraction: Float) {
        val nextFrac = fraction.coerceIn(0f, 1f)
        appVolume = nextFrac
        isMuted = nextFrac <= 0.001f
        exoPlayer?.volume = if (isMuted) 0f else nextFrac
        showOsd("Volume ${(nextFrac * 100).roundToInt()}%", progress = nextFrac)
    }

    private fun refreshSelectableTracks(tracks: Tracks) {
        val audioList = mutableListOf<SelectableTrack>()
        val subList = mutableListOf<SelectableTrack>()
        tracks.groups.forEachIndexed { groupIdx, group ->
            when (group.type) {
                C.TRACK_TYPE_AUDIO -> {
                    for (i in 0 until group.length) {
                        val fmt = group.getTrackFormat(i)
                        val label = fmt.label ?: fmt.language?.uppercase() ?: "Audio ${audioList.size + 1}"
                        val sub = listOfNotNull(
                            fmt.sampleMimeType?.substringAfter('/'),
                            fmt.channelCount.takeIf { it > 0 }?.let { "${it}ch" },
                        ).joinToString(" · ")
                        audioList.add(
                            SelectableTrack(
                                id = "a_${groupIdx}_$i",
                                label = label,
                                subLabel = sub,
                                groupIndex = groupIdx,
                                trackIndex = i,
                                selected = group.isTrackSelected(i),
                            ),
                        )
                    }
                }
                C.TRACK_TYPE_TEXT -> {
                    for (i in 0 until group.length) {
                        val fmt = group.getTrackFormat(i)
                        val label = fmt.label ?: fmt.language?.uppercase() ?: "Subtitle ${subList.size + 1}"
                        val sub = fmt.sampleMimeType?.substringAfter('/') ?: "text"
                        subList.add(
                            SelectableTrack(
                                id = "s_${groupIdx}_$i",
                                label = label,
                                subLabel = sub,
                                groupIndex = groupIdx,
                                trackIndex = i,
                                selected = group.isTrackSelected(i),
                            ),
                        )
                    }
                }
            }
        }
        audioTracks = audioList
        subtitleTracks = subList
    }

    private fun selectTrack(type: Int, track: SelectableTrack?) {
        val player = exoPlayer ?: return
        val builder = player.trackSelectionParameters.buildUpon()
        if (type == C.TRACK_TYPE_TEXT) {
            usingImportedSub = false
            activeSidecarTrackId = null
        }
        if (track == null && type == C.TRACK_TYPE_TEXT) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            subtitlesDisabled = true
        } else if (track != null) {
            val group = player.currentTracks.groups.getOrNull(track.groupIndex) ?: return
            builder.setTrackTypeDisabled(type, false)
            builder.clearOverridesOfType(type)
            builder.addOverride(TrackSelectionOverride(group.mediaTrackGroup, track.trackIndex))
            if (type == C.TRACK_TYPE_TEXT) subtitlesDisabled = false
        }
        player.trackSelectionParameters = builder.build()
    }

    private fun startSleepCountdown() {
        val padded = sleepDigits.padStart(4, '0').takeLast(4)
        val hrs = padded.substring(0, 2).toIntOrNull() ?: 0
        val mins = padded.substring(2, 4).toIntOrNull() ?: 0
        val totalSec = hrs * 3600 + mins * 60
        if (totalSec <= 0) return

        sleepRemainingSec = totalSec
        activePanel = null
        showOsd("Sleep ${hrs}h ${"%02d".format(mins)}m")
        sleepTimerJob?.cancel()
        sleepTimerJob = scope.launch {
            while (isActive && (sleepRemainingSec ?: 0) > 0) {
                delay(1_000L)
                sleepRemainingSec = (sleepRemainingSec ?: 1) - 1
            }
            if (sleepRemainingSec == 0 && !sleepFinishVideo) {
                exoPlayer?.pause()
                saveCurrentProgressNow()
                sleepRemainingSec = null
                showOsd("Sleep timer paused")
            }
        }
    }

    private fun stepEpisode(delta: Int) {
        val idx = playlistIds.indexOf(currentMediaId)
        val target = idx + delta
        if (idx >= 0 && target in playlistIds.indices) {
            saveCurrentProgressNow()
            loadMedia(playlistIds[target])
        }
    }

    private fun restartCurrentFromZero() {
        val player = exoPlayer ?: return
        val exoItem = lastLoadedExoItem ?: return
        errorText = null
        retriedFromZero = true
        attemptedResumeMs = 0L
        ignoreNextSeekEvent = true
        positionMs = 0L
        player.setMediaItem(exoItem, 0L)
        player.prepare()
        player.playWhenReady = true
        syncStatusText = "Restarted at 0:00"
        showOsd("Restarted at 0:00")
    }

    private fun loadMedia(mediaId: String) {
        isMediaLoaded = false
        wasPlaying = false
        hasUnsavedPlaybackChange = false
        ignoreNextSeekEvent = false
        lastKnownSyncUpdatedAt = 0L
        attemptedResumeMs = 0L
        retriedFromZero = false
        appliedAutoOrientationForMedia = false
        videoResolutionText = null
        usingImportedSub = false
        activeSidecarTrackId = null
        autoSidecars = emptyList()
        importedSubName = null
        importedSubCues = emptyList()
        subDelaySec = 0f
        subSpeedFactor = 1.0f

        exoPlayer?.stop()
        currentMediaId = mediaId
        errorText = null
        syncStatusText = "Loading..."
        positionMs = 0L
        durationMs = 0L
        bufferedMs = 0L

        val idx = playlistIds.indexOf(mediaId)
        hasPrev = idx > 0
        hasNext = idx >= 0 && idx < playlistIds.lastIndex

        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val item = repository.getMedia(mediaId) ?: return@withContext null
                val uri = repository.resolveAuthorizedDocumentUri(mediaId) ?: return@withContext null
                val progress = repository.playbackStore.getProgress(mediaId)
                val sidecars = repository.subtitleRepository.resolveSidecarsForMedia(mediaId)

                var firstLoadedEntry: SidecarSubtitleEntry? = null
                var firstLoadedCues: List<LocalSubCue> = emptyList()
                for (candidate in sidecars) {
                    val vtt = repository.subtitleRepository.loadSidecarWebVtt(candidate) ?: continue
                    val parsed = parseVttCues(vtt)
                    if (parsed.isNotEmpty()) {
                        firstLoadedEntry = candidate
                        firstLoadedCues = parsed
                        break
                    }
                }

                LoadedMediaPayload(
                    item = item,
                    uri = uri,
                    progress = progress,
                    sidecars = sidecars,
                    autoSidecar = firstLoadedEntry,
                    autoCues = firstLoadedCues,
                )
            }

            if (loaded == null) {
                errorText = "Unable to open SAF media file. Please re-grant folder permission."
                return@launch
            }

            val item = loaded.item
            val uri = loaded.uri
            val progress = loaded.progress
            currentMediaItem = item
            currentTitle = item.title
            val knownDur = progress?.durationMs?.takeIf { it > 0L } ?: item.durationMs
            durationMs = knownDur
            lastKnownSyncUpdatedAt = progress?.updatedAt ?: 0L
            autoSidecars = loaded.sidecars

            val exoItem = ExoMediaItem.Builder()
                .setUri(uri)
                .build()
            lastLoadedExoItem = exoItem

            val player = exoPlayer ?: return@launch
            // Safe resume clamp: never seek to corrupt/near-EOF position that triggers blank video
            val resumeMs = if (
                resumeLastPositionEnabled &&
                progress != null &&
                progress.positionMs > 3_000L &&
                !progress.completed &&
                (knownDur <= 0L || progress.positionMs < knownDur - 3_000L)
            ) {
                progress.positionMs
            } else {
                0L
            }
            attemptedResumeMs = resumeMs
            positionMs = resumeMs
            if (resumeMs > 0L) {
                player.setMediaItem(exoItem, resumeMs)
                syncStatusText = "Resumed ${formatDuration(resumeMs)}"
            } else {
                player.setMediaItem(exoItem, 0L)
                syncStatusText = if (progress?.completed == true) "Watched" else "Synced"
            }

            if (loaded.autoSidecar != null && loaded.autoCues.isNotEmpty()) {
                activeSidecarTrackId = loaded.autoSidecar.trackId
                importedSubName = loaded.autoSidecar.fileName
                importedSubCues = loaded.autoCues
                usingImportedSub = true
                subtitlesDisabled = false
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            } else {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .build()
                subtitlesDisabled = false
            }

            player.setPlaybackSpeed(playbackSpeed)
            player.repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            player.volume = if (isMuted) 0f else appVolume
            player.prepare()
            isMediaLoaded = true
            player.playWhenReady = true
        }
    }

    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(5_000L)
                if (exoPlayer?.isPlaying == true) {
                    hasUnsavedPlaybackChange = true
                    saveCurrentProgressNow()
                }
            }
        }
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = scope.launch {
            while (isActive) {
                val player = exoPlayer
                if (player != null && isMediaLoaded) {
                    positionMs = player.currentPosition.coerceAtLeast(0L)
                    bufferedMs = player.bufferedPosition.coerceAtLeast(0L)
                    val d = player.duration
                    if (d != C.TIME_UNSET && d > 0L) durationMs = d
                }
                delay(if (usingImportedSub) 120L else 350L)
            }
        }
    }

    private fun startClockTicker() {
        scope.launch {
            val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
            val bm = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            while (isActive) {
                val time = fmt.format(Date())
                val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
                clockBatteryText = if (pct != null) "$time · $pct%" else time
                delay(30_000L)
            }
        }
    }

    private fun saveCurrentProgressNow(forceEnded: Boolean = false) {
        if (!isMediaLoaded) return
        val player = exoPlayer ?: return
        val mediaId = currentMediaId.ifBlank { return }
        if (!forceEnded && !hasUnsavedPlaybackChange && !player.isPlaying) return

        val rawDuration = player.duration
        val resolvedDur = if (rawDuration != C.TIME_UNSET && rawDuration > 0L) rawDuration else durationMs
        val pos = if (forceEnded && resolvedDur > 0L) resolvedDur else player.currentPosition.coerceAtLeast(0L)
        if (pos == 0L && resolvedDur == 0L) return

        hasUnsavedPlaybackChange = false
        val now = System.currentTimeMillis()
        CoroutineScope(Dispatchers.IO).launch {
            val res = runCatching {
                repository.playbackStore.upsertProgressLww(
                    mediaId = mediaId,
                    positionMs = pos,
                    durationMs = resolvedDur,
                    incomingUpdatedAt = now,
                )
            }.getOrNull()
            if (res != null && !isDestroyed && !isFinishing) {
                scope.launch {
                    lastKnownSyncUpdatedAt = maxOf(lastKnownSyncUpdatedAt, res.record.updatedAt)
                    syncStatusText = if (res.record.completed) {
                        "Watched (${formatDuration(res.record.positionMs)})"
                    } else {
                        "Synced ${formatDuration(res.record.positionMs)}"
                    }
                }
            }
        }
    }

    @OptIn(UnstableApi::class)
    @Composable
    private fun PlayerFiveLayerScreen(player: ExoPlayer) {
        val config = LocalConfiguration.current
        val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
        var viewportWidthPx by remember { mutableIntStateOf(1) }
        var viewportHeightPx by remember { mutableIntStateOf(1) }
        var seekBarScrubMs by remember { mutableStateOf<Long?>(null) }
        val displayedPositionMs = seekBarScrubMs ?: positionMs

        val baseLiftDp by animateDpAsState(
            targetValue = when {
                !isLocked && activePanel == PlayerPanel.SPEED -> 264.dp
                !isLocked && (controlsVisible || activePanel != null) -> 144.dp
                else -> 20.dp
            },
            animationSpec = tween(180),
            label = "subtitleLift",
        )
        val totalSubtitleBottomDp = baseLiftDp + subVerticalOffsetDp.dp
        val subtitleBottomPx = with(LocalDensity.current) { totalSubtitleBottomDp.roundToPx() }

        val resolvedBgColor = remember(subBgColorArgb, subBgOpacity) {
            if (subBgColorArgb == 0 || subBgOpacity <= 0.01f) {
                Color.Transparent
            } else {
                Color(subBgColorArgb).copy(alpha = subBgOpacity)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CalMediaColors.PlayerCanvas)
                .onSizeChanged {
                    viewportWidthPx = it.width.coerceAtLeast(1)
                    viewportHeightPx = it.height.coerceAtLeast(1)
                },
        ) {
            // Layer 0 + Native Layer 1: Video Surface & Styled ExoPlayer SubtitleView
            if (errorText != null) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = errorText!!,
                        color = CalMediaColors.Error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                    Surface(
                        onClick = { restartCurrentFromZero() },
                        shape = RoundedCornerShape(8.dp),
                        color = Color.White,
                    ) {
                        Text(
                            text = "Retry from 0:00",
                            style = CalMediaTextStyles.Button,
                            color = Color(0xFF111111),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            } else {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = player
                            useController = false
                            keepScreenOn = true
                            resizeMode = aspectMode.resizeMode
                        }
                    },
                    update = { view ->
                        view.resizeMode = aspectMode.resizeMode
                        view.subtitleView?.let { subView ->
                            val edgeType = if (subOutlineEnabled) {
                                CaptionStyleCompat.EDGE_TYPE_OUTLINE
                            } else {
                                CaptionStyleCompat.EDGE_TYPE_NONE
                            }
                            subView.setStyle(
                                CaptionStyleCompat(
                                    subTextColorArgb,
                                    resolvedBgColor.toArgb(),
                                    android.graphics.Color.TRANSPARENT,
                                    edgeType,
                                    android.graphics.Color.BLACK,
                                    Typeface.DEFAULT,
                                ),
                            )
                            subView.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subFontSizeSp)
                            if (subView.paddingBottom != subtitleBottomPx) {
                                subView.setPadding(0, 0, 0, subtitleBottomPx)
                                subView.invalidate()
                            }
                        }
                    },
                )
            }

            // Custom Layer 1 Subtitle Overlay (for manually imported .srt/.vtt/.ass with Delay & Speed sync)
            if (usingImportedSub && !subtitlesDisabled && importedSubCues.isNotEmpty()) {
                val effectiveMs = (positionMs * subSpeedFactor).toLong() - (subDelaySec * 1000f).toLong()
                val activeLines = remember(effectiveMs, importedSubCues) {
                    importedSubCues.filter { effectiveMs in it.startMs..it.endMs }.map { it.text }
                }
                if (activeLines.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 24.dp)
                            .padding(bottom = totalSubtitleBottomDp),
                    ) {
                        Text(
                            text = activeLines.joinToString("\n"),
                            color = Color(subTextColorArgb),
                            fontSize = subFontSizeSp.sp,
                            lineHeight = (subFontSizeSp * 1.35f).sp,
                            textAlign = TextAlign.Center,
                            style = CalMediaTextStyles.BodyMd.copy(
                                fontWeight = FontWeight.Medium,
                                shadow = if (subOutlineEnabled) {
                                    Shadow(
                                        color = Color.Black,
                                        offset = Offset(1.5f, 1.5f),
                                        blurRadius = 4f,
                                    )
                                } else {
                                    null
                                },
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(resolvedBgColor)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // Layer 4: Touch Gesture Surface (25/50/25 Double-Tap, Long-Press 2.0x, Brightness/Volume/Scrub)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isLocked) {
                        detectTapGestures(
                            onTap = {
                                if (isLocked) {
                                    showUnlockPill = true
                                    scope.launch {
                                        delay(2_600L)
                                        showUnlockPill = false
                                    }
                                } else if (activePanel != null) {
                                    activePanel = null
                                } else {
                                    controlsVisible = !controlsVisible
                                    if (controlsVisible) scheduleControlsAutoHide()
                                }
                            },
                            onDoubleTap = { offset ->
                                if (isLocked) return@detectTapGestures
                                val xRatio = offset.x / viewportWidthPx.toFloat()
                                when {
                                    xRatio < 0.25f -> seekByDeltaMs(-seekStepSec * 1_000L, accumulateTap = true)
                                    xRatio > 0.75f -> seekByDeltaMs(seekStepSec * 1_000L, accumulateTap = true)
                                    else -> togglePlayPause()
                                }
                            },
                            onLongPress = {
                                if (isLocked) return@detectTapGestures
                                speedBoostActive = true
                                exoPlayer?.setPlaybackSpeed(2.0f)
                            },
                            onPress = {
                                tryAwaitRelease()
                                if (speedBoostActive) {
                                    speedBoostActive = false
                                    exoPlayer?.setPlaybackSpeed(playbackSpeed)
                                }
                            },
                        )
                    }
                    .pointerInput(isLocked, viewportWidthPx, viewportHeightPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (isLocked) return@awaitEachGesture
                            val startX = down.position.x
                            val startY = down.position.y
                            var mode = 0
                            var scrubStartPos = player.currentPosition.coerceAtLeast(0L)
                            var scrubTargetPos = scrubStartPos
                            var brightnessDragFrac = 0.5f
                            var volumeDragFrac = 0.5f
                            var lastY = startY

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (mode == 1) {
                                        player.seekTo(scrubTargetPos)
                                        positionMs = scrubTargetPos
                                        hasUnsavedPlaybackChange = true
                                        saveCurrentProgressNow()
                                    }
                                    break
                                }
                                val dxTotal = change.position.x - startX
                                val dyTotal = change.position.y - startY

                                if (mode == 0) {
                                    val slop = 28f
                                    if (abs(dxTotal) > slop && abs(dxTotal) > abs(dyTotal)) {
                                        mode = 1
                                        scrubStartPos = player.currentPosition.coerceAtLeast(0L)
                                        scrubTargetPos = scrubStartPos
                                    } else if (abs(dyTotal) > slop && abs(dyTotal) > abs(dxTotal)) {
                                        mode = if (startX < viewportWidthPx * 0.5f) 2 else 3
                                        if (mode == 2) {
                                            brightnessDragFrac = readCurrentBrightnessFraction()
                                        } else {
                                            volumeDragFrac = readCurrentVolumeFraction()
                                        }
                                        lastY = change.position.y
                                    }
                                }

                                when (mode) {
                                    1 -> {
                                        change.consume()
                                        val deltaMs = ((dxTotal / viewportWidthPx.toFloat()) * 120_000f).toLong()
                                        val maxDur = durationMs.coerceAtLeast(1L)
                                        scrubTargetPos = (scrubStartPos + deltaMs).coerceIn(0L, maxDur)
                                        val secDiff = ((scrubTargetPos - scrubStartPos) / 1000L).toInt()
                                        val sign = if (secDiff >= 0) "+" else ""
                                        showOsd("${formatDuration(scrubTargetPos)} (${sign}${secDiff}s)")
                                    }
                                    2 -> {
                                        change.consume()
                                        val dy = lastY - change.position.y
                                        lastY = change.position.y
                                        brightnessDragFrac = (brightnessDragFrac + dy / (viewportHeightPx * 0.65f)).coerceIn(0.0f, 1.0f)
                                        applyBrightnessFraction(brightnessDragFrac)
                                    }
                                    3 -> {
                                        change.consume()
                                        val dy = lastY - change.position.y
                                        lastY = change.position.y
                                        volumeDragFrac = (volumeDragFrac + dy / (viewportHeightPx * 0.65f)).coerceIn(0f, 1f)
                                        applyVolumeFraction(volumeDragFrac)
                                    }
                                }
                            }
                        }
                    },
            )

            // Temporary 2.0x Speed Boost Pill
            if (speedBoostActive) {
                Surface(
                    shape = RoundedCornerShape(9999.dp),
                    color = CalMediaColors.PlayerPanelBg,
                    border = BorderStroke(1.dp, CalMediaColors.PlayerHairline),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 14.dp),
                ) {
                    Text(
                        text = "2.0x ▶▶",
                        style = CalMediaTextStyles.MonoTime,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }

            // Center OSD Feedback Pill
            osd?.let { indicator ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xEB101010),
                    border = BorderStroke(1.dp, CalMediaColors.PlayerHairline),
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(indicator.label, style = CalMediaTextStyles.MonoHud, fontSize = 20.sp, color = Color.White)
                        indicator.progress?.let { p ->
                            Box(
                                modifier = Modifier
                                    .width(120.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(9999.dp))
                                    .background(CalMediaColors.PlayerSeekTrack),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(p.coerceIn(0f, 1f))
                                        .height(4.dp)
                                        .background(Color.White),
                                )
                            }
                        }
                    }
                }
            }

            // Unlock Pill when Locked
            if (isLocked && showUnlockPill) {
                Surface(
                    onClick = {
                        isLocked = false
                        showUnlockPill = false
                        revealControls()
                    },
                    shape = RoundedCornerShape(9999.dp),
                    color = CalMediaColors.PlayerPanelBg,
                    border = BorderStroke(1.dp, CalMediaColors.PlayerHairline),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(16.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(CalIcons.Unlock, contentDescription = "Unlock", tint = Color.White, modifier = Modifier.size(16.dp))
                        Text("Unlock", style = CalMediaTextStyles.Caption, color = Color.White)
                    }
                }
            }

            // Layer 2: Top Bar & Horizontal Quick-Shortcuts Strip
            AnimatedVisibility(
                visible = !isLocked && (controlsVisible || activePanel != null),
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(CalMediaColors.PlayerScrimTop, Color.Transparent),
                            ),
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        PlayerCircleBtn(onClick = {
                            saveCurrentProgressNow()
                            finish()
                        }) {
                            Icon(CalIcons.Back, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(20.dp))
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentTitle,
                                style = CalMediaTextStyles.TitleMd,
                                fontSize = 16.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = syncStatusText,
                                style = CalMediaTextStyles.MonoTime,
                                fontSize = 11.sp,
                                color = Color(0xFFA1A1AA),
                                maxLines = 1,
                            )
                        }

                        if (clockBatteryText.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(CalMediaColors.PlayerBadgeBg)
                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                            ) {
                                Text(clockBatteryText, style = CalMediaTextStyles.MonoTime, fontSize = 11.sp, color = Color.White)
                            }
                        }

                        PlayerCircleBtn(
                            active = activePanel == PlayerPanel.AUDIO,
                            onClick = { activePanel = if (activePanel == PlayerPanel.AUDIO) null else PlayerPanel.AUDIO },
                        ) {
                            Icon(
                                CalIcons.AudioTrack,
                                contentDescription = "Audio Track",
                                tint = if (activePanel == PlayerPanel.AUDIO) Color(0xFF111111) else Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        PlayerCircleBtn(
                            active = activePanel == PlayerPanel.SUBTITLE,
                            onClick = { activePanel = if (activePanel == PlayerPanel.SUBTITLE) null else PlayerPanel.SUBTITLE },
                        ) {
                            Icon(
                                CalIcons.Subtitles,
                                contentDescription = "Subtitle Studio",
                                tint = if (activePanel == PlayerPanel.SUBTITLE) Color(0xFF111111) else Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        // Overflow Menu (⋮) per PRD Section 3
                        PlayerCircleBtn(
                            active = activePanel == PlayerPanel.MORE,
                            onClick = { activePanel = if (activePanel == PlayerPanel.MORE) null else PlayerPanel.MORE },
                        ) {
                            Icon(
                                CalIcons.MoreVert,
                                contentDescription = "Overflow menu",
                                tint = if (activePanel == PlayerPanel.MORE) Color(0xFF111111) else Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    // Horizontal Quick-Shortcuts Strip (44dp)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp),
                    ) {
                        item {
                            ShortcutDarkPill(label = "Rotate", active = false, onClick = { toggleOrientation() })
                        }
                        item {
                            ShortcutDarkPill(
                                label = "${"%.2f".format(Locale.US, playbackSpeed).removeSuffix("0")}x",
                                active = activePanel == PlayerPanel.SPEED || playbackSpeed != 1.0f,
                                mono = true,
                                onClick = { activePanel = if (activePanel == PlayerPanel.SPEED) null else PlayerPanel.SPEED },
                            )
                        }
                        item {
                            ShortcutDarkPill(
                                label = "Loop",
                                active = isLooping,
                                onClick = {
                                    isLooping = !isLooping
                                    exoPlayer?.repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                                    showOsd(if (isLooping) "Loop On" else "Loop Off")
                                },
                            )
                        }
                        item {
                            ShortcutDarkPill(
                                label = if (isMuted) "Muted" else "Mute",
                                active = isMuted,
                                onClick = {
                                    if (isMuted) {
                                        isMuted = false
                                        if (appVolume <= 0.01f) appVolume = 1.0f
                                        exoPlayer?.volume = appVolume
                                        showOsd("Volume ${(appVolume * 100).roundToInt()}%", progress = appVolume)
                                    } else {
                                        isMuted = true
                                        exoPlayer?.volume = 0f
                                        showOsd("Muted", progress = 0f)
                                    }
                                },
                            )
                        }
                        item {
                            ShortcutDarkPill(
                                label = aspectMode.label,
                                active = aspectMode != PlayerAspectMode.FIT,
                                onClick = { activePanel = if (activePanel == PlayerPanel.ASPECT) null else PlayerPanel.ASPECT },
                            )
                        }
                        item {
                            val sleepLabel = sleepRemainingSec?.let { formatDuration(it.coerceAtLeast(0) * 1000L) } ?: "Sleep"
                            ShortcutDarkPill(
                                label = sleepLabel,
                                active = sleepRemainingSec != null,
                                mono = sleepRemainingSec != null,
                                onClick = { activePanel = if (activePanel == PlayerPanel.SLEEP) null else PlayerPanel.SLEEP },
                            )
                        }
                    }
                }
            }

            // Layer 3: Bottom Playback Controller
            AnimatedVisibility(
                visible = !isLocked && (controlsVisible || activePanel != null),
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, CalMediaColors.PlayerScrimBottom),
                            ),
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(formatDuration(displayedPositionMs), style = CalMediaTextStyles.MonoTime, color = Color.White)
                        BookmarkSeekBarCompose(
                            positionMs = positionMs,
                            bufferedMs = bufferedMs,
                            durationMs = durationMs,
                            onScrubChange = { previewMs ->
                                seekBarScrubMs = previewMs
                                if (previewMs != null) {
                                    hideControlsJob?.cancel()
                                } else {
                                    scheduleControlsAutoHide()
                                }
                            },
                            onSeek = { targetMs ->
                                player.seekTo(targetMs)
                                positionMs = targetMs
                                hasUnsavedPlaybackChange = true
                                saveCurrentProgressNow()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = if (showRemaining && durationMs > 0L) {
                                "-${formatDuration((durationMs - displayedPositionMs).coerceAtLeast(0L))}"
                            } else {
                                formatDuration(durationMs)
                            },
                            style = CalMediaTextStyles.MonoTime,
                            color = Color(0xFFA1A1AA),
                            modifier = Modifier.clickable { showRemaining = !showRemaining },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlayerCircleBtn(
                            onClick = {
                                isLocked = true
                                activePanel = null
                                showUnlockPill = true
                                scope.launch {
                                    delay(1_800L)
                                    showUnlockPill = false
                                }
                            },
                        ) {
                            Icon(CalIcons.Lock, contentDescription = "Lock screen", tint = Color.White, modifier = Modifier.size(18.dp))
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PlayerCircleBtn(onClick = { seekByDeltaMs(-seekStepSec * 1_000L) }) {
                                Text("-$seekStepSec", style = CalMediaTextStyles.MonoTime, color = Color.White)
                            }
                            PlayerCircleBtn(enabled = hasPrev, onClick = { stepEpisode(-1) }) {
                                Icon(
                                    CalIcons.Prev,
                                    contentDescription = "Previous",
                                    tint = if (hasPrev) Color.White else Color(0x55FFFFFF),
                                    modifier = Modifier.size(19.dp),
                                )
                            }

                            Surface(
                                onClick = { togglePlayPause() },
                                shape = CircleShape,
                                color = Color.White,
                                modifier = Modifier.size(52.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isPlaying) CalIcons.Pause else CalIcons.Play,
                                        contentDescription = if (isPlaying) "Pause" else "Play",
                                        tint = Color(0xFF111111),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }

                            PlayerCircleBtn(enabled = hasNext, onClick = { stepEpisode(1) }) {
                                Icon(
                                    CalIcons.Next,
                                    contentDescription = "Next",
                                    tint = if (hasNext) Color.White else Color(0x55FFFFFF),
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                            PlayerCircleBtn(onClick = { seekByDeltaMs(seekStepSec * 1_000L) }) {
                                Text("+$seekStepSec", style = CalMediaTextStyles.MonoTime, color = Color.White)
                            }
                        }

                        PlayerCircleBtn(
                            onClick = {
                                val next = PlayerAspectMode.entries[(aspectMode.ordinal + 1) % PlayerAspectMode.entries.size]
                                aspectMode = next
                                showOsd(next.label)
                            },
                        ) {
                            Icon(CalIcons.Aspect, contentDescription = "Cycle Aspect Ratio", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Screen 4: Floating Speed Pill Card
            if (activePanel == PlayerPanel.SPEED) {
                FloatingSpeedCard(
                    speed = playbackSpeed,
                    onSpeedChange = { applyPlaybackSpeed(it, showToast = false) },
                    onDismiss = { activePanel = null },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 104.dp),
                )
            }

            // Screen 4: Adaptive Slide-In Panel (Right in Landscape, Bottom in Portrait)
            val panel = activePanel
            if (panel != null && panel != PlayerPanel.SPEED) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x59000000))
                        .clickable { activePanel = null },
                )

                val panelModifier = if (isLandscape) {
                    Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(330.dp)
                        .background(CalMediaColors.PlayerPanelBg)
                        .border(BorderStroke(1.dp, CalMediaColors.PlayerHairline))
                } else {
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .heightIn(max = (config.screenHeightDp * 0.86f).dp)
                        .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                        .background(CalMediaColors.PlayerPanelBg)
                        .border(
                            BorderStroke(1.dp, CalMediaColors.PlayerHairline),
                            RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                        )
                }

                Column(
                    modifier = panelModifier
                        .clickable(enabled = false) {}
                        .navigationBarsPadding()
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = when (panel) {
                                PlayerPanel.AUDIO -> "Audio Track"
                                PlayerPanel.SUBTITLE -> "Subtitle Studio"
                                PlayerPanel.ASPECT -> "Orientation & Aspect"
                                PlayerPanel.SLEEP -> "Sleep Timer"
                                PlayerPanel.MORE -> "Player Options"
                                PlayerPanel.SPEED -> "Speed"
                            },
                            style = CalMediaTextStyles.TitleMd,
                            color = Color.White,
                        )
                        PlayerCircleBtn(onClick = { activePanel = null }) {
                            Icon(CalIcons.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }

                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(CalMediaColors.PlayerHairline))

                    when (panel) {
                        PlayerPanel.MORE -> {
                            DarkPanelOptionRow(
                                title = "Subtitle & Impor .srt / .vtt / .ass",
                                subtitle = importedSubName ?: "${autoSidecars.size + subtitleTracks.size} tracks detected",
                                selected = false,
                                onClick = { activePanel = PlayerPanel.SUBTITLE },
                            )
                            DarkPanelOptionRow(
                                title = "Orientation & Aspect Ratio",
                                subtitle = "${aspectMode.label} · Auto-Rotate ${if (autoOrientationEnabled) "ON" else "OFF"}",
                                selected = false,
                                onClick = { activePanel = PlayerPanel.ASPECT },
                            )
                            DarkPanelOptionRow(
                                title = "Audio Track",
                                subtitle = "${audioTracks.size.coerceAtLeast(1)} track(s)",
                                selected = false,
                                onClick = { activePanel = PlayerPanel.AUDIO },
                            )
                            DarkPanelOptionRow(
                                title = "Sleep Timer",
                                subtitle = sleepRemainingSec?.let { formatDuration(it * 1000L) } ?: "Off",
                                selected = false,
                                onClick = { activePanel = PlayerPanel.SLEEP },
                            )
                            DarkPanelOptionRow(
                                title = "Reset Posisi Video Ini (0:00)",
                                subtitle = "Clear resume timestamp & start from beginning",
                                selected = false,
                                onClick = {
                                    activePanel = null
                                    val id = currentMediaId
                                    CoroutineScope(Dispatchers.IO).launch { repository.resetMediaProgress(id) }
                                    restartCurrentFromZero()
                                },
                            )

                            currentMediaItem?.let { item ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = CalMediaColors.PlayerPanelCard,
                                    border = BorderStroke(1.dp, CalMediaColors.PlayerHairline),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("FILE DETAILS", style = CalMediaTextStyles.Micro, color = Color(0xFFA1A1AA))
                                        Text(item.fileName, style = CalMediaTextStyles.MonoTime, color = Color.White)
                                        Text(
                                            text = listOfNotNull(
                                                extensionLabel(item.fileName, item.mimeType),
                                                formatSize(item.fileSize),
                                                videoResolutionText,
                                            ).joinToString(" · "),
                                            style = CalMediaTextStyles.Caption,
                                            color = Color(0xFFD4D4D8),
                                        )
                                    }
                                }
                            }
                        }

                        PlayerPanel.AUDIO -> {
                            if (audioTracks.isEmpty()) {
                                Text("Default audio track active.", style = CalMediaTextStyles.BodySm, color = Color(0xFFA1A1AA))
                            } else {
                                audioTracks.forEach { track ->
                                    DarkPanelOptionRow(
                                        title = track.label,
                                        subtitle = track.subLabel,
                                        selected = track.selected,
                                        onClick = { selectTrack(C.TRACK_TYPE_AUDIO, track) },
                                    )
                                }
                            }
                        }

                        PlayerPanel.SUBTITLE -> {
                            Surface(
                                onClick = { importSubtitleLauncher.launch(arrayOf("*/*")) },
                                shape = RoundedCornerShape(8.dp),
                                color = Color.White,
                                modifier = Modifier.fillMaxWidth().height(42.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "+ Import File Subtitle (.srt / .vtt / .ass)",
                                        style = CalMediaTextStyles.Button,
                                        color = Color(0xFF111111),
                                    )
                                }
                            }

                            DarkPanelOptionRow(
                                title = "Off",
                                subtitle = null,
                                selected = subtitlesDisabled || (!usingImportedSub && subtitleTracks.none { it.selected }),
                                onClick = { selectTrack(C.TRACK_TYPE_TEXT, null) },
                            )

                            autoSidecars.forEach { side ->
                                val isSelectedSidecar = usingImportedSub && !subtitlesDisabled && activeSidecarTrackId == side.trackId
                                DarkPanelOptionRow(
                                    title = side.fileName,
                                    subtitle = if (isSelectedSidecar) {
                                        "Auto-loaded ${side.format.uppercase(Locale.US)} (${importedSubCues.size} cues)"
                                    } else {
                                        "Sidecar ${side.label}"
                                    },
                                    selected = isSelectedSidecar,
                                    onClick = { selectSidecarSubtitle(side) },
                                )
                            }

                            if (activeSidecarTrackId == null) {
                                importedSubName?.let { name ->
                                    DarkPanelOptionRow(
                                        title = name,
                                        subtitle = "Imported UTF-8 (${importedSubCues.size} cues)",
                                        selected = usingImportedSub && !subtitlesDisabled,
                                        onClick = {
                                            usingImportedSub = true
                                            subtitlesDisabled = false
                                            exoPlayer?.let { p ->
                                                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                                    .build()
                                            }
                                        },
                                    )
                                }
                            }

                            subtitleTracks.forEach { track ->
                                DarkPanelOptionRow(
                                    title = track.label,
                                    subtitle = track.subLabel,
                                    selected = !usingImportedSub && !subtitlesDisabled && track.selected,
                                    onClick = { selectTrack(C.TRACK_TYPE_TEXT, track) },
                                )
                            }

                            // Delay & Speed Sync (active for imported UTF-8 .srt/.vtt/.ass tracks)
                            if (usingImportedSub) {
                                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(CalMediaColors.PlayerHairline))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Delay / Sync", style = CalMediaTextStyles.Caption, color = Color(0xFFA1A1AA))
                                    Text(
                                        text = if (subDelaySec >= 0f) "+%.1fs".format(Locale.US, subDelaySec) else "%.1fs".format(Locale.US, subDelaySec),
                                        style = CalMediaTextStyles.MonoTime,
                                        color = Color.White,
                                    )
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ShortcutDarkPill("-0.5s", false, true) { subDelaySec = ((subDelaySec - 0.5f) * 10f).roundToInt() / 10f }
                                    ShortcutDarkPill("-0.1s", false, true) { subDelaySec = ((subDelaySec - 0.1f) * 10f).roundToInt() / 10f }
                                    ShortcutDarkPill("0s", false, true) { subDelaySec = 0f }
                                    ShortcutDarkPill("+0.1s", false, true) { subDelaySec = ((subDelaySec + 0.1f) * 10f).roundToInt() / 10f }
                                    ShortcutDarkPill("+0.5s", false, true) { subDelaySec = ((subDelaySec + 0.5f) * 10f).roundToInt() / 10f }
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Subtitle Speed", style = CalMediaTextStyles.Caption, color = Color(0xFFA1A1AA))
                                    Text("%.2fx".format(Locale.US, subSpeedFactor), style = CalMediaTextStyles.MonoTime, color = Color.White)
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ShortcutDarkPill("-1%", false, true) {
                                        subSpeedFactor = (subSpeedFactor - 0.01f).coerceIn(0.85f, 1.15f)
                                    }
                                    ShortcutDarkPill("1.00x", false, true) { subSpeedFactor = 1.0f }
                                    ShortcutDarkPill("+1%", false, true) {
                                        subSpeedFactor = (subSpeedFactor + 0.01f).coerceIn(0.85f, 1.15f)
                                    }
                                }
                            }

                            // Visual Appearance (Font Size, Vertical Position, Text/BG Color, Opacity, Outline)
                            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(CalMediaColors.PlayerHairline))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Font Size", style = CalMediaTextStyles.Caption, color = Color(0xFFA1A1AA))
                                Text("${subFontSizeSp.roundToInt()}sp", style = CalMediaTextStyles.MonoTime, color = Color.White)
                            }
                            Slider(
                                value = subFontSizeSp,
                                onValueChange = {
                                    subFontSizeSp = it
                                    persistPlayerPrefs()
                                },
                                valueRange = 12f..34f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = Color.White,
                                    inactiveTrackColor = CalMediaColors.PlayerSeekTrack,
                                ),
                            )

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Vertical Position (+Lift)", style = CalMediaTextStyles.Caption, color = Color(0xFFA1A1AA))
                                Text("+${subVerticalOffsetDp.roundToInt()}dp", style = CalMediaTextStyles.MonoTime, color = Color.White)
                            }
                            Slider(
                                value = subVerticalOffsetDp,
                                onValueChange = {
                                    subVerticalOffsetDp = it
                                    persistPlayerPrefs()
                                },
                                valueRange = 0f..160f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = Color.White,
                                    inactiveTrackColor = CalMediaColors.PlayerSeekTrack,
                                ),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Text Color", style = CalMediaTextStyles.Caption, color = Color(0xFFA1A1AA))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(0xFFFFFFFF.toInt(), 0xFFFDE047.toInt(), 0xFF38BDF8.toInt(), 0xFF4ADE80.toInt()).forEach { argb ->
                                        ColorSwatchDot(
                                            color = Color(argb),
                                            selected = subTextColorArgb == argb,
                                            onClick = {
                                                subTextColorArgb = argb
                                                persistPlayerPrefs()
                                            },
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Background", style = CalMediaTextStyles.Caption, color = Color(0xFFA1A1AA))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(0xFF101010.toInt(), 0xFF1E293B.toInt(), 0xFF000000.toInt(), 0).forEach { argb ->
                                        ColorSwatchDot(
                                            color = if (argb == 0) Color(0xFF333333) else Color(argb),
                                            selected = subBgColorArgb == argb,
                                            transparentMarker = argb == 0,
                                            onClick = {
                                                subBgColorArgb = argb
                                                persistPlayerPrefs()
                                            },
                                        )
                                    }
                                }
                            }

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("BG Opacity", style = CalMediaTextStyles.Caption, color = Color(0xFFA1A1AA))
                                Text("${(subBgOpacity * 100).roundToInt()}%", style = CalMediaTextStyles.MonoTime, color = Color.White)
                            }
                            Slider(
                                value = subBgOpacity,
                                onValueChange = {
                                    subBgOpacity = it
                                    persistPlayerPrefs()
                                },
                                valueRange = 0f..1f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = Color.White,
                                    inactiveTrackColor = CalMediaColors.PlayerSeekTrack,
                                ),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Text Outline / Shadow", style = CalMediaTextStyles.BodySm, color = Color(0xFFD4D4D8))
                                Switch(
                                    checked = subOutlineEnabled,
                                    onCheckedChange = {
                                        subOutlineEnabled = it
                                        persistPlayerPrefs()
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color(0xFF111111),
                                        checkedTrackColor = Color.White,
                                    ),
                                )
                            }
                        }

                        PlayerPanel.ASPECT -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Auto-Orientation", style = CalMediaTextStyles.BodyMd, color = Color.White)
                                    Text(
                                        text = "Match landscape/portrait to video dimensions",
                                        style = CalMediaTextStyles.Micro,
                                        color = Color(0xFFA1A1AA),
                                    )
                                }
                                Switch(
                                    checked = autoOrientationEnabled,
                                    onCheckedChange = {
                                        autoOrientationEnabled = it
                                        persistPlayerPrefs()
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color(0xFF111111),
                                        checkedTrackColor = Color.White,
                                    ),
                                )
                            }
                            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(CalMediaColors.PlayerHairline))
                            PlayerAspectMode.entries.forEach { mode ->
                                DarkPanelOptionRow(
                                    title = mode.label,
                                    subtitle = null,
                                    selected = aspectMode == mode,
                                    onClick = {
                                        aspectMode = mode
                                        showOsd(mode.label)
                                    },
                                )
                            }
                        }

                        PlayerPanel.SLEEP -> {
                            val padded = sleepDigits.padStart(4, '0').takeLast(4)
                            val displayReadout = sleepRemainingSec?.let { formatDuration(it.coerceAtLeast(0) * 1000L) }
                                ?: "${padded.substring(0, 2).toInt()}h ${padded.substring(2, 4)}m"
                            Text(
                                text = displayReadout,
                                style = CalMediaTextStyles.MonoHud,
                                fontSize = 34.sp,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            )

                            val rows = listOf(
                                listOf("1", "2", "3"),
                                listOf("4", "5", "6"),
                                listOf("7", "8", "9"),
                                listOf("Clear", "0", "⌫"),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                rows.forEach { rowKeys ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        rowKeys.forEach { key ->
                                            Surface(
                                                onClick = {
                                                    when (key) {
                                                        "Clear" -> sleepDigits = ""
                                                        "⌫" -> sleepDigits = sleepDigits.dropLast(1)
                                                        else -> sleepDigits = (sleepDigits + key).takeLast(4)
                                                    }
                                                },
                                                shape = RoundedCornerShape(8.dp),
                                                color = CalMediaColors.PlayerPanelCard,
                                                border = BorderStroke(1.dp, CalMediaColors.PlayerHairline),
                                                modifier = Modifier.weight(1f).height(46.dp),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(key, style = CalMediaTextStyles.MonoTime, fontSize = 15.sp, color = Color.White)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { sleepFinishVideo = !sleepFinishVideo },
                            ) {
                                Checkbox(
                                    checked = sleepFinishVideo,
                                    onCheckedChange = { sleepFinishVideo = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = Color.White,
                                        checkmarkColor = Color(0xFF111111),
                                        uncheckedColor = Color(0xFFA1A1AA),
                                    ),
                                )
                                Text("Finish current video", style = CalMediaTextStyles.BodySm, color = Color(0xFFD4D4D8))
                            }

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    onClick = {
                                        sleepTimerJob?.cancel()
                                        sleepRemainingSec = null
                                        sleepDigits = ""
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = CalMediaColors.PlayerPanelCard,
                                    border = BorderStroke(1.dp, CalMediaColors.PlayerHairline),
                                    modifier = Modifier.weight(1f).height(42.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("Stop", style = CalMediaTextStyles.Button, color = Color.White)
                                    }
                                }
                                Surface(
                                    onClick = { startSleepCountdown() },
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White,
                                    modifier = Modifier.weight(1f).height(42.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("Start", style = CalMediaTextStyles.Button, color = Color(0xFF111111))
                                    }
                                }
                            }
                        }

                        PlayerPanel.SPEED -> Unit
                    }
                }
            }
        }
    }

    companion object {
        private const val EXTRA_MEDIA_ID = "extra_media_id"
        private const val EXTRA_PLAYLIST_IDS = "extra_playlist_ids"
        private const val PLAYER_PREFS_NAME = "filome_player_prefs"
        private const val MAX_IMPORTED_SUB_BYTES = 4 * 1024 * 1024

        fun createIntent(
            context: Context,
            mediaId: String,
            playlistIds: List<String> = listOf(mediaId),
        ): Intent = Intent(context, LocalPlayerActivity::class.java).apply {
            putExtra(EXTRA_MEDIA_ID, mediaId)
            putStringArrayListExtra(EXTRA_PLAYLIST_IDS, ArrayList(playlistIds))
        }

        fun formatDuration(ms: Long): String {
            if (ms <= 0L) return "0:00"
            val totalSec = ms / 1000L
            val h = totalSec / 3600L
            val m = (totalSec % 3600L) / 60L
            val s = totalSec % 60L
            return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
        }
    }
}

@Composable
private fun ColorSwatchDot(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    transparentMarker: Boolean = false,
) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(color)
            .border(if (selected) 2.5.dp else 1.dp, if (selected) Color.White else Color(0x66FFFFFF), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (transparentMarker) {
            Text("Ø", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PlayerCircleBtn(
    onClick: () -> Unit,
    enabled: Boolean = true,
    active: Boolean = false,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (active) Color.White else Color.Transparent,
        modifier = Modifier.size(44.dp),
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun ShortcutDarkPill(
    label: String,
    active: Boolean,
    mono: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(9999.dp),
        color = if (active) Color.White else CalMediaColors.PlayerControlBg,
        border = BorderStroke(1.dp, if (active) Color.White else CalMediaColors.PlayerHairline),
        modifier = Modifier.height(34.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp),
        ) {
            Text(
                text = label,
                style = if (mono) CalMediaTextStyles.MonoTime else CalMediaTextStyles.Caption,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                color = if (active) Color(0xFF111111) else Color.White,
            )
        }
    }
}

@Composable
private fun BookmarkSeekBarCompose(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    onScrubChange: (Long?) -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var widthPx by remember { mutableIntStateOf(1) }
    var tooltipWidthPx by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val latestDurationMs by rememberUpdatedState(durationMs)
    val latestOnSeek by rememberUpdatedState(onSeek)
    val latestOnScrubChange by rememberUpdatedState(onScrubChange)

    val progressFraction = if (dragging) {
        dragFraction
    } else if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val bufferedFraction = if (durationMs > 0L) {
        (bufferedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val density = LocalDensity.current
    val tooltipLiftPx = with(density) { 36.dp.roundToPx() }
    val thumbSize = if (dragging) 16.dp else 14.dp
    val thumbRadiusPx = with(density) { (thumbSize / 2f).toPx() }

    Box(
        modifier = modifier
            .height(28.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val totalDur = latestDurationMs
                    if (totalDur <= 0L) return@awaitEachGesture
                    down.consume()

                    var latestFrac = (down.position.x / widthPx.toFloat()).coerceIn(0f, 1f)
                    dragging = true
                    dragFraction = latestFrac
                    latestOnScrubChange((latestFrac * totalDur).toLong())

                    var committed = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            committed = change.changedToUpIgnoreConsumed()
                            if (committed) {
                                latestFrac = (change.position.x / widthPx.toFloat()).coerceIn(0f, 1f)
                                dragFraction = latestFrac
                            }
                            change.consume()
                            break
                        }
                        change.consume()
                        latestFrac = (change.position.x / widthPx.toFloat()).coerceIn(0f, 1f)
                        dragFraction = latestFrac
                        latestOnScrubChange((latestFrac * totalDur).toLong())
                    }

                    dragging = false
                    latestOnScrubChange(null)
                    if (committed && latestDurationMs > 0L) {
                        latestOnSeek((latestFrac * latestDurationMs).toLong().coerceIn(0L, latestDurationMs))
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val trackHeight = if (dragging) 6.dp else 4.dp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(9999.dp))
                .background(CalMediaColors.PlayerSeekTrack),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(bufferedFraction)
                    .height(trackHeight)
                    .background(CalMediaColors.PlayerSeekBuffered),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(progressFraction)
                    .height(trackHeight)
                    .background(CalMediaColors.PlayerSeekProgress),
            )
        }

        Box(
            modifier = Modifier
                .offset {
                    val maxOffset = (widthPx - thumbRadiusPx * 2f).roundToInt().coerceAtLeast(0)
                    IntOffset((progressFraction * widthPx - thumbRadiusPx).roundToInt().coerceIn(0, maxOffset), 0)
                }
                .size(thumbSize)
                .clip(CircleShape)
                .background(Color.White),
        )

        if (dragging && durationMs > 0L) {
            val previewMs = (dragFraction * durationMs).toLong().coerceIn(0L, durationMs)
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xF2101010),
                border = BorderStroke(1.dp, Color(0x47FFFFFF)),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .onSizeChanged { tooltipWidthPx = it.width }
                    .offset {
                        val half = tooltipWidthPx / 2f
                        val maxX = (widthPx - tooltipWidthPx).coerceAtLeast(0)
                        val x = (progressFraction * widthPx - half).roundToInt().coerceIn(0, maxX)
                        IntOffset(x, -tooltipLiftPx)
                    },
            ) {
                Text(
                    text = LocalPlayerActivity.formatDuration(previewMs),
                    style = CalMediaTextStyles.MonoTime,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FloatingSpeedCard(
    speed: Float,
    onSpeedChange: (Float) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val presets = listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = CalMediaColors.PlayerPanelCard,
        border = BorderStroke(1.dp, CalMediaColors.PlayerHairline),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = { onSpeedChange(speed - 0.1f) },
                    shape = CircleShape,
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, CalMediaColors.PlayerHairline),
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) { Text("−", color = Color.White, fontSize = 18.sp) }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${"%.2f".format(Locale.US, speed)}x", style = CalMediaTextStyles.MonoHud, color = Color.White)
                    Text("Playback Speed", style = CalMediaTextStyles.Micro, color = Color(0xFFA1A1AA))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = { onSpeedChange(speed + 0.1f) },
                        shape = CircleShape,
                        color = Color.Transparent,
                        border = BorderStroke(1.dp, CalMediaColors.PlayerHairline),
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) { Text("+", color = Color.White, fontSize = 18.sp) }
                    }
                    ShortcutDarkPill(label = "Reset", active = false, onClick = { onSpeedChange(1.0f) })
                    PlayerCircleBtn(onClick = onDismiss) {
                        Icon(CalIcons.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }

            Slider(
                value = speed,
                onValueChange = onSpeedChange,
                valueRange = 0.25f..4.0f,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = CalMediaColors.PlayerSeekTrack,
                ),
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                presets.forEach { preset ->
                    ShortcutDarkPill(
                        label = "${preset}x",
                        active = abs(speed - preset) < 0.02f,
                        mono = true,
                        onClick = { onSpeedChange(preset) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkPanelOptionRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) Color.White else CalMediaColors.PlayerPanelCard,
        border = BorderStroke(1.dp, if (selected) Color.White else CalMediaColors.PlayerHairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = CalMediaTextStyles.BodyMd,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) Color(0xFF111111) else Color(0xFFD4D4D8),
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = CalMediaTextStyles.Micro,
                        color = if (selected) Color(0xFF374151) else Color(0xFFA1A1AA),
                    )
                }
            }
            if (selected) {
                Icon(CalIcons.Check, contentDescription = null, tint = Color(0xFF111111), modifier = Modifier.size(16.dp))
            }
        }
    }
}
