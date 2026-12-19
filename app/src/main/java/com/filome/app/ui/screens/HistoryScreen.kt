package com.filome.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.filome.app.storage.LibraryUiSnapshot
import com.filome.app.storage.SafMediaRepository
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import com.filome.app.ui.components.CalCircularIconButton
import com.filome.app.ui.components.CalHairlineDivider
import com.filome.app.ui.components.CalIcons
import com.filome.app.ui.settings.LocalAppStrings
import com.filome.app.ui.theme.CalMediaColors
import com.filome.app.ui.theme.CalMediaTextStyles
import com.filome.app.ui.theme.LocalCalPalette
import com.filome.server.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun HistoryScreen(
    library: LibraryUiSnapshot,
    mediaRepository: SafMediaRepository,
    onPlay: (MediaItem, List<String>) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = LocalCalPalette.current
    val s = LocalAppStrings.current
    val uiScope = rememberCoroutineScope()
    var showResetConfirm by remember { mutableStateOf(false) }

    val historyItems = remember(library.items, library.progressMap) {
        val byId = library.items.associateBy { it.id }
        library.progressMap.values
            .asSequence()
            .filter { it.positionMs > 0L && byId.containsKey(it.mediaId) }
            .sortedByDescending { it.updatedAt }
            .map { byId[it.mediaId]!! to it }
            .toList()
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.canvas)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = s.navHistory,
                style = CalMediaTextStyles.TitleLg,
                color = palette.ink,
                modifier = Modifier.weight(1f),
            )
            if (historyItems.isNotEmpty()) {
                TextButton(onClick = { showResetConfirm = true }) {
                    Text(s.resetAllAction, style = CalMediaTextStyles.Caption, color = CalMediaColors.Error)
                }
            }
            CalCircularIconButton(onClick = onOpenSettings) {
                Icon(CalIcons.Settings, contentDescription = s.settings, tint = palette.ink, modifier = Modifier.size(18.dp))
            }
        }
        CalHairlineDivider(soft = true)

        if (historyItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = "Videos watched on your phone or laptop will sync here automatically.",
                    style = CalMediaTextStyles.BodySm,
                    color = palette.muted,
                )
            }
        } else {
            val defaultPrefs = remember { AndroidBrowserPrefs() }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(historyItems, key = { it.first.id }) { (item, prog) ->
                    val queueIds = item.seriesName?.let { sn ->
                        library.series.firstOrNull { it.name == sn }?.episodes?.map { it.id }
                    } ?: listOf(item.id)

                    VideoListRow(
                        item = item,
                        progress = prog,
                        mediaRepository = mediaRepository,
                        prefs = defaultPrefs,
                        multiSelectActive = false,
                        selected = false,
                        onClick = { onPlay(item, queueIds) },
                        onLongClick = {},
                        onMoreClick = { onPlay(item, queueIds) },
                    )
                    CalHairlineDivider(soft = true)
                }
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = palette.surfaceElevated,
            title = { Text(s.resetHistoryTitle, style = CalMediaTextStyles.TitleMd, color = palette.ink) },
            text = {
                Text(
                    text = s.resetHistoryBody,
                    style = CalMediaTextStyles.BodySm,
                    color = palette.body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        uiScope.launch(Dispatchers.IO) { mediaRepository.resetAllWatchHistory() }
                    },
                ) {
                    Text(s.resetAllAction, color = CalMediaColors.Error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text(s.cancel, color = palette.ink)
                }
            },
        )
    }
}
