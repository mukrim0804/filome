package com.filome.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.filome.app.service.FilomeServerService
import com.filome.app.storage.SafMediaRepository
import com.filome.app.ui.components.CalHairlineDivider
import com.filome.app.ui.components.CalIcons
import com.filome.app.ui.screens.AndroidBrowserPrefs
import com.filome.app.ui.screens.HistoryScreen
import com.filome.app.ui.screens.MediaBrowserScreen
import com.filome.app.ui.screens.ServerTabScreen
import com.filome.app.ui.screens.SettingsSheet
import com.filome.app.ui.settings.FilomeAppSettings
import com.filome.app.ui.settings.FilomeSettingsStore
import com.filome.app.ui.settings.LocalAppStrings
import com.filome.app.ui.settings.stringsFor
import com.filome.app.ui.theme.CalMediaColors
import com.filome.app.ui.theme.CalMediaTextStyles
import com.filome.app.ui.theme.CalMediaTheme
import com.filome.app.ui.theme.LocalCalPalette
import com.filome.server.FilomeServerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialSettings = FilomeSettingsStore.load(this)

        setContent {
            var appSettings by remember { mutableStateOf(initialSettings) }
            val strings = remember(appSettings.language) { stringsFor(appSettings.language) }

            CompositionLocalProvider(LocalAppStrings provides strings) {
                CalMediaTheme(darkTheme = appSettings.isDarkTheme) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = LocalCalPalette.current.canvas,
                    ) {
                        FilomeAppRoot(
                            settings = appSettings,
                            onSettingsChange = { next ->
                                appSettings = next
                                FilomeSettingsStore.save(this, next)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilomeAppRoot(
    settings: FilomeAppSettings,
    onSettingsChange: (FilomeAppSettings) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = LocalCalPalette.current
    val s = LocalAppStrings.current
    val uiScope = rememberCoroutineScope()

    val mediaRepository = remember(context) { SafMediaRepository.getInstance(context) }
    val library by mediaRepository.libraryState.collectAsState()
    val serverUiState by FilomeServerService.uiState.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var browserPrefs by remember { mutableStateOf(AndroidBrowserPrefs()) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = showSettingsSheet || selectedTab != 0) {
        if (showSettingsSheet) showSettingsSheet = false
        else selectedTab = 0
    }

    LaunchedEffect(Unit) {
        FilomeServerService.refreshNetworkIp()
        withContext(Dispatchers.IO) {
            mediaRepository.loadCachedSnapshot()
            FilomeServerService.refreshPairingState(context)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                uiScope.launch(Dispatchers.IO) {
                    mediaRepository.refreshProgressSnapshot()
                    FilomeServerService.refreshPairingState(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isServerOnline = serverUiState.serverState is FilomeServerState.Running

    Scaffold(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        containerColor = palette.canvas,
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.canvas)
                    .navigationBarsPadding(),
            ) {
                CalHairlineDivider(soft = false)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CalBottomNavItem(
                        label = s.navVideos,
                        icon = CalIcons.Video,
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.weight(1f),
                    )
                    CalBottomNavItem(
                        label = s.navHistory,
                        icon = CalIcons.History,
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier.weight(1f),
                    )
                    CalBottomNavItem(
                        label = s.navServer,
                        icon = CalIcons.Server,
                        selected = selectedTab == 2,
                        badgeOnline = isServerOnline,
                        onClick = { selectedTab = 2 },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            when (selectedTab) {
                0 -> MediaBrowserScreen(
                    library = library,
                    mediaRepository = mediaRepository,
                    prefs = browserPrefs,
                    onPrefsChange = { browserPrefs = it },
                    onPlay = { item, playlistIds ->
                        context.startActivity(
                            LocalPlayerActivity.createIntent(context, item.id, playlistIds),
                        )
                    },
                    onOpenHistoryTab = { selectedTab = 1 },
                    onOpenSettings = { showSettingsSheet = true },
                )
                1 -> HistoryScreen(
                    library = library,
                    mediaRepository = mediaRepository,
                    onPlay = { item, playlistIds ->
                        context.startActivity(
                            LocalPlayerActivity.createIntent(context, item.id, playlistIds),
                        )
                    },
                    onOpenSettings = { showSettingsSheet = true },
                )
                else -> ServerTabScreen(
                    uiState = serverUiState,
                    isDarkTheme = settings.isDarkTheme,
                    onToggleTheme = { dark -> onSettingsChange(settings.copy(isDarkTheme = dark)) },
                    onOpenSettings = { showSettingsSheet = true },
                )
            }
        }
    }

    if (showSettingsSheet) {
        SettingsSheet(
            settings = settings,
            onSettingsChange = onSettingsChange,
            onResetWatchHistory = {
                uiScope.launch(Dispatchers.IO) { mediaRepository.resetAllWatchHistory() }
            },
            onDismiss = { showSettingsSheet = false },
        )
    }
}

@Composable
private fun CalBottomNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeOnline: Boolean = false,
) {
    val palette = LocalCalPalette.current
    val tint = if (selected) palette.ink else palette.muted

    Column(
        modifier = modifier
            .height(56.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(21.dp))
            if (badgeOnline) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .align(Alignment.TopEnd)
                        .clip(CircleShape)
                        .background(CalMediaColors.Success),
                )
            }
        }
        Text(
            text = label,
            style = CalMediaTextStyles.Micro,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = tint,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}
