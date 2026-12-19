package com.filome.app.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.filome.app.QrScannerActivity
import com.filome.app.service.FilomeServerService
import com.filome.app.service.ServerServiceUiState
import com.filome.app.ui.components.CalBadgePill
import com.filome.app.ui.components.CalCircularIconButton
import com.filome.app.ui.components.CalHairlineDivider
import com.filome.app.ui.components.CalIcons
import com.filome.app.ui.components.CalNavPillGroup
import com.filome.app.ui.components.CalPrimaryButton
import com.filome.app.ui.components.CalSecondaryButton
import com.filome.app.ui.settings.LocalAppStrings
import com.filome.app.ui.theme.CalMediaColors
import com.filome.app.ui.theme.CalMediaTextStyles
import com.filome.app.ui.theme.LocalCalPalette
import com.filome.app.util.NetworkKind
import com.filome.server.FilomeServerState
import com.filome.server.auth.AuthManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun ServerTabScreen(
    uiState: ServerServiceUiState,
    isDarkTheme: Boolean,
    onToggleTheme: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = LocalCalPalette.current
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val uiScope = rememberCoroutineScope()

    var copiedUrl by remember { mutableStateOf<String?>(null) }
    var scanStatusMessage by remember { mutableStateOf<String?>(null) }

    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }
    val isBatteryUnrestricted = powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: true

    val qrScannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val payload = result.data?.getStringExtra(QrScannerActivity.EXTRA_QR_PAYLOAD)
            if (payload != null) {
                uiScope.launch(Dispatchers.IO) {
                    val approved = FilomeServerService.approvePairRequest(context, payload)
                    scanStatusMessage = if (approved) {
                        "Laptop paired! Browser will connect automatically."
                    } else {
                        "QR expired or invalid. Refresh the laptop page and scan again."
                    }
                }
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            qrScannerLauncher.launch(Intent(context, QrScannerActivity::class.java))
        } else {
            scanStatusMessage = "Camera permission denied — use 6-digit PIN or 1-Tap Approve below."
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        FilomeServerService.start(context)
    }

    val isRunning = uiState.serverState is FilomeServerState.Running
    val isStarting = uiState.serverState is FilomeServerState.Starting
    val errorMsg = (uiState.serverState as? FilomeServerState.Error)?.message

    Column(modifier = Modifier.fillMaxSize().background(palette.canvas)) {
        // Top App Bar (56dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(s.navServer, style = CalMediaTextStyles.TitleLg, color = palette.ink)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CalNavPillGroup(
                    options = listOf(false to s.themeLight, true to s.themeDark),
                    selected = isDarkTheme,
                    onSelect = onToggleTheme,
                )
                CalCircularIconButton(onClick = onOpenSettings) {
                    Icon(CalIcons.Settings, contentDescription = s.settings, tint = palette.ink, modifier = Modifier.size(18.dp))
                }
            }
        }
        CalHairlineDivider(soft = true)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Wi-Fi / Hotspot LAN Server Card
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.canvas,
                border = BorderStroke(1.dp, palette.hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Wi-Fi Streaming Server", style = CalMediaTextStyles.TitleMd, color = palette.ink)
                        CalBadgePill(
                            text = when (uiState.serverState) {
                                is FilomeServerState.Running -> "● ONLINE"
                                is FilomeServerState.Starting -> "STARTING"
                                is FilomeServerState.Error -> "ERROR"
                                FilomeServerState.Stopped -> "OFFLINE"
                            },
                            containerColor = when (uiState.serverState) {
                                is FilomeServerState.Running -> Color(0x1F10B981)
                                is FilomeServerState.Error -> Color(0x1FEF4444)
                                else -> palette.surfaceCard
                            },
                            contentColor = when (uiState.serverState) {
                                is FilomeServerState.Running -> CalMediaColors.Success
                                is FilomeServerState.Error -> CalMediaColors.Error
                                else -> palette.muted
                            },
                        )
                    }

                    val activeUrls = uiState.serverUrls
                    if (activeUrls.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            activeUrls.forEach { (endpoint, url) ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = palette.surfaceCard,
                                    border = BorderStroke(1.dp, palette.hairline),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${endpoint.kind.label} · ${endpoint.interfaceName}",
                                                style = CalMediaTextStyles.Caption,
                                                color = if (endpoint.kind == NetworkKind.HOTSPOT) {
                                                    CalMediaColors.Warning
                                                } else {
                                                    CalMediaColors.BrandAccent
                                                },
                                            )
                                            Text(
                                                text = url,
                                                style = CalMediaTextStyles.MonoTime,
                                                fontSize = 14.sp,
                                                color = palette.ink,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        TextButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(url))
                                                copiedUrl = url
                                            },
                                        ) {
                                            Text(
                                                text = if (copiedUrl == url) "Copied" else "Copy",
                                                style = CalMediaTextStyles.Caption,
                                                color = palette.ink,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (uiState.mdnsServiceName != null) {
                            Text(
                                text = "● LAN Discovery active (mDNS: ${uiState.mdnsServiceName})",
                                style = CalMediaTextStyles.Caption,
                                color = CalMediaColors.Success,
                            )
                        }

                        Text(
                            text = "Buka URL di browser laptop (tanpa kabel/ADB). Pastikan Wi-Fi sama, atau nyalakan Hotspot HP (tanpa perlu kuota data) jika router memblokir (AP Isolation).",
                            style = CalMediaTextStyles.BodySm,
                            color = palette.muted,
                        )
                    } else if (isRunning) {
                        Text(
                            text = "Server aktif di port ${uiState.port}, nyalakan Wi-Fi atau Hotspot HP.",
                            style = CalMediaTextStyles.BodySm,
                            color = CalMediaColors.Warning,
                        )
                    } else {
                        val detectedSummary = uiState.endpoints.joinToString(" · ") {
                            "${it.kind.label}: ${it.ipAddress}"
                        }
                        Text(
                            text = if (detectedSummary.isNotBlank()) {
                                "Detected: $detectedSummary (port ${uiState.port})"
                            } else {
                                "Connect to Wi-Fi or enable Hotspot HP to stream directly without cables or ADB."
                            },
                            style = CalMediaTextStyles.BodySm,
                            color = palette.muted,
                        )
                    }

                    if (errorMsg != null) {
                        Text(errorMsg, style = CalMediaTextStyles.BodySm, color = CalMediaColors.Error)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CalSecondaryButton(
                            text = "Wi-Fi",
                            onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) } },
                            modifier = Modifier.weight(1f),
                        )
                        CalSecondaryButton(
                            text = "Hotspot HP",
                            onClick = { openHotspotSettings(context) },
                            modifier = Modifier.weight(1f),
                        )
                        CalSecondaryButton(
                            text = "Refresh",
                            onClick = { FilomeServerService.refreshNetworkIp() },
                        )
                    }

                    if (!isBatteryUnrestricted) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = palette.surfaceSoft,
                            border = BorderStroke(1.dp, palette.hairline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Keep Wi-Fi alive when screen locks (Unrestricted battery).",
                                    style = CalMediaTextStyles.Caption,
                                    color = palette.body,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                        }
                                    },
                                ) {
                                    Text("Keep Alive", style = CalMediaTextStyles.Caption, color = palette.ink)
                                }
                            }
                        }
                    }

                    CalPrimaryButton(
                        text = when {
                            isRunning -> "Stop Local Server"
                            isStarting -> "Starting..."
                            else -> "Start Local Server"
                        },
                        enabled = !isStarting,
                        danger = isRunning,
                        onClick = {
                            copiedUrl = null
                            scanStatusMessage = null
                            if (isRunning) {
                                FilomeServerService.stop(context)
                            } else if (
                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS,
                                ) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                FilomeServerService.start(context)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Pairing Card (Reverse QR + 6-Digit PIN + Pending 1-Tap Approve)
            if (isRunning) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.canvas,
                    border = BorderStroke(1.dp, palette.hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Pair Laptop / TV", style = CalMediaTextStyles.TitleMd, color = palette.ink)
                            TextButton(
                                onClick = {
                                    scanStatusMessage = null
                                    uiScope.launch(Dispatchers.IO) {
                                        FilomeServerService.regeneratePairingCode(context)
                                    }
                                },
                            ) {
                                Text("New PIN", style = CalMediaTextStyles.Caption, color = palette.ink)
                            }
                        }

                        CalPrimaryButton(
                            text = "Scan QR from Laptop",
                            onClick = {
                                scanStatusMessage = null
                                if (ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA,
                                    ) == PackageManager.PERMISSION_GRANTED
                                ) {
                                    qrScannerLauncher.launch(Intent(context, QrScannerActivity::class.java))
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (scanStatusMessage != null) {
                            Text(
                                text = scanStatusMessage!!,
                                style = CalMediaTextStyles.BodySm,
                                color = if (scanStatusMessage!!.startsWith("Laptop paired")) {
                                    CalMediaColors.Success
                                } else {
                                    CalMediaColors.Warning
                                },
                            )
                        }

                        if (uiState.pendingRequests.isNotEmpty()) {
                            CalHairlineDivider(soft = true)
                            Text("Waiting Approval", style = CalMediaTextStyles.Caption, color = palette.muted)
                            uiState.pendingRequests.forEach { req ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = palette.surfaceCard,
                                    border = BorderStroke(1.dp, palette.hairline),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(req.deviceName, style = CalMediaTextStyles.TitleSm, color = palette.ink)
                                            Text(req.deviceType.uppercase(), style = CalMediaTextStyles.Caption, color = palette.muted)
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            TextButton(
                                                onClick = {
                                                    uiScope.launch(Dispatchers.IO) {
                                                        FilomeServerService.rejectPairRequest(context, req.requestId)
                                                    }
                                                },
                                            ) {
                                                Text("Reject", color = CalMediaColors.Error)
                                            }
                                            CalPrimaryButton(
                                                text = "Approve",
                                                onClick = {
                                                    uiScope.launch(Dispatchers.IO) {
                                                        FilomeServerService.approvePairRequest(context, req.requestId)
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        val pin = uiState.pairingPin
                        if (pin != null) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = palette.surfaceSoft,
                                border = BorderStroke(1.dp, palette.hairline),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text("OR TYPE 6-DIGIT PIN ON LAPTOP", style = CalMediaTextStyles.Micro, color = palette.muted)
                                    Text(
                                        text = AuthManager.formatPinDisplay(pin),
                                        style = CalMediaTextStyles.MonoHud,
                                        fontSize = 28.sp,
                                        letterSpacing = 5.sp,
                                        color = palette.ink,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Paired Devices Card
            if (uiState.pairedDevices.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.canvas,
                    border = BorderStroke(1.dp, palette.hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Paired Devices (${uiState.pairedDevices.size})",
                            style = CalMediaTextStyles.TitleMd,
                            color = palette.ink,
                        )
                        uiState.pairedDevices.forEach { device ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(device.deviceName, style = CalMediaTextStyles.TitleSm, color = palette.ink)
                                    Text(
                                        text = "${device.deviceType.uppercase()} · ${device.id}",
                                        style = CalMediaTextStyles.MonoTime,
                                        color = palette.muted,
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        uiScope.launch(Dispatchers.IO) {
                                            FilomeServerService.revokeDevice(context, device.id)
                                        }
                                    },
                                ) {
                                    Text("Revoke", color = CalMediaColors.Error, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun openHotspotSettings(context: Context) {
    val tetherIntent = Intent(Intent.ACTION_MAIN).apply {
        component = ComponentName("com.android.settings", "com.android.settings.TetherSettings")
    }
    val opened = runCatching { context.startActivity(tetherIntent) }.isSuccess
    if (!opened) {
        runCatching { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
            .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } }
    }
}
