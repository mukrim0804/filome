package com.filome.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filome.app.ui.components.CalBadgePill
import com.filome.app.ui.components.CalNavPillGroup
import com.filome.app.ui.components.CalSecondaryButton
import com.filome.app.ui.settings.AppLanguage
import com.filome.app.ui.settings.FilomeAppSettings
import com.filome.app.ui.settings.LocalAppStrings
import com.filome.app.ui.theme.CalMediaColors
import com.filome.app.ui.theme.CalMediaTextStyles
import com.filome.app.ui.theme.LocalCalPalette
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSheet(
    settings: FilomeAppSettings,
    onSettingsChange: (FilomeAppSettings) -> Unit,
    onResetWatchHistory: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalCalPalette.current
    val s = LocalAppStrings.current
    var showResetConfirm by remember { mutableStateOf(false) }

    val settingsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = settingsSheetState,
        containerColor = palette.surfaceElevated,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(s.settingsTitle, style = CalMediaTextStyles.TitleLg, color = palette.ink)

            // 1. General & Language
            SettingsSectionCard(title = s.settingsGeneralSection) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(s.settingsLanguage, style = CalMediaTextStyles.TitleSm, color = palette.ink)
                    CalNavPillGroup(
                        options = AppLanguage.entries.map { it to it.label },
                        selected = settings.language,
                        onSelect = { onSettingsChange(settings.copy(language = it)) },
                    )
                }
                Text(s.settingsLanguageNote, style = CalMediaTextStyles.Caption, color = palette.muted)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(s.settingsAppearance, style = CalMediaTextStyles.TitleSm, color = palette.ink)
                    CalNavPillGroup(
                        options = listOf(false to s.themeLight, true to s.themeDark),
                        selected = settings.isDarkTheme,
                        onSelect = { onSettingsChange(settings.copy(isDarkTheme = it)) },
                    )
                }
            }

            // 2. Video Player Settings
            SettingsSectionCard(title = s.settingsPlaybackSection) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(s.settingsDefaultSpeed, style = CalMediaTextStyles.Caption, color = palette.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                            SettingsOptionChip(
                                label = "${spd}x",
                                selected = kotlin.math.abs(settings.defaultSpeed - spd) < 0.02f,
                                onClick = { onSettingsChange(settings.copy(defaultSpeed = spd)) },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(s.settingsSeekStep, style = CalMediaTextStyles.Caption, color = palette.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(5, 10, 15, 30).forEach { sec ->
                            SettingsOptionChip(
                                label = "${sec}s",
                                selected = settings.seekStepSec == sec,
                                onClick = { onSettingsChange(settings.copy(seekStepSec = sec)) },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(s.settingsDefaultAspect, style = CalMediaTextStyles.Caption, color = palette.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "FIT" to "Fit",
                            "CROP" to "Fill / Crop",
                            "STRETCH" to "Stretch",
                            "FIXED_WIDTH" to "Fit Width",
                            "FIXED_HEIGHT" to "Fit Height",
                        ).forEach { (key, label) ->
                            SettingsOptionChip(
                                label = label,
                                selected = settings.defaultAspectKey == key,
                                onClick = { onSettingsChange(settings.copy(defaultAspectKey = key)) },
                            )
                        }
                    }
                }

                SettingsToggleRow(
                    title = s.settingsAutoPlayNext,
                    subtitle = s.settingsAutoPlayNextDesc,
                    checked = settings.autoPlayNext,
                    onCheckedChange = { onSettingsChange(settings.copy(autoPlayNext = it)) },
                )
                SettingsToggleRow(
                    title = s.settingsResumePosition,
                    subtitle = s.settingsResumePositionDesc,
                    checked = settings.resumeLastPosition,
                    onCheckedChange = { onSettingsChange(settings.copy(resumeLastPosition = it)) },
                )
                SettingsToggleRow(
                    title = s.settingsAutoOrientation,
                    subtitle = s.settingsAutoOrientationDesc,
                    checked = settings.autoOrientation,
                    onCheckedChange = { onSettingsChange(settings.copy(autoOrientation = it)) },
                )
            }

            // 3. Subtitle Defaults
            SettingsSectionCard(title = s.settingsSubtitleSection) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(s.settingsSubFontSize, style = CalMediaTextStyles.TitleSm, color = palette.ink)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        CalSecondaryButton(
                            text = "A-",
                            onClick = {
                                onSettingsChange(
                                    settings.copy(subFontSizeSp = (settings.subFontSizeSp - 2f).coerceIn(12f, 34f)),
                                )
                            },
                        )
                        CalBadgePill(text = "${settings.subFontSizeSp.roundToInt()}sp", mono = true)
                        CalSecondaryButton(
                            text = "A+",
                            onClick = {
                                onSettingsChange(
                                    settings.copy(subFontSizeSp = (settings.subFontSizeSp + 2f).coerceIn(12f, 34f)),
                                )
                            },
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(s.settingsSubBgOpacity, style = CalMediaTextStyles.Caption, color = palette.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0f to "0%", 0.5f to "50%", 0.78f to "78%", 1f to "100%").forEach { (op, lbl) ->
                            SettingsOptionChip(
                                label = lbl,
                                selected = kotlin.math.abs(settings.subBgOpacity - op) < 0.08f,
                                onClick = { onSettingsChange(settings.copy(subBgOpacity = op)) },
                            )
                        }
                    }
                }

                SettingsToggleRow(
                    title = s.settingsSubOutline,
                    subtitle = null,
                    checked = settings.subOutline,
                    onCheckedChange = { onSettingsChange(settings.copy(subOutline = it)) },
                )
            }

            // 4. Library & History
            SettingsSectionCard(title = s.settingsLibrarySection) {
                Surface(
                    onClick = { showResetConfirm = true },
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0x1AEF4444),
                    border = BorderStroke(1.dp, Color(0x66EF4444)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = s.resetWatchHistory,
                        style = CalMediaTextStyles.Button,
                        color = CalMediaColors.Error,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    )
                }
            }

            // 5. About
            SettingsSectionCard(title = s.settingsAboutSection) {
                Text(s.settingsAboutDesc, style = CalMediaTextStyles.BodySm, color = palette.muted)
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = palette.surfaceElevated,
            title = { Text(s.resetHistoryTitle, style = CalMediaTextStyles.TitleMd, color = palette.ink) },
            text = { Text(s.resetHistoryBody, style = CalMediaTextStyles.BodySm, color = palette.body) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        onResetWatchHistory()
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

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    val palette = LocalCalPalette.current
    val borderColor = if (palette.isDark) Color(0xFF34343A) else palette.hairline
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.surfaceCard,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = CalMediaTextStyles.Micro,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
                color = palette.muted,
            )
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = LocalCalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = CalMediaTextStyles.TitleSm, color = palette.ink)
            if (subtitle != null) {
                Text(subtitle, style = CalMediaTextStyles.Caption, color = palette.muted)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalCalPalette.current
    val borderColor = when {
        selected -> palette.primary
        palette.isDark -> Color(0xFF4B4B52)
        else -> palette.hairline
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) palette.primary else palette.canvas,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Text(
            text = label,
            style = CalMediaTextStyles.Caption,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) palette.onPrimary else palette.ink,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
        )
    }
}
