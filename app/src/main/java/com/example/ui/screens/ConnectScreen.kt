package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.AppLanguage
import com.example.data.AppStrings
import com.example.data.ConnectionMode
import com.example.data.ConnectionState
import com.example.data.ThemePreference
import com.example.data.TvDevice
import com.example.transport.HidProfileStatus
import com.example.ui.RemoteUiState
import com.example.ui.theme.BluetoothBlue
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.MinisterCrimson
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.WifiEmerald

@Composable
fun ConnectScreen(
    uiState: RemoteUiState,
    strings: AppStrings,
    requiredBtPermissions: Array<String>,
    enableBtIntent: Intent,
    discoverableIntent: Intent,
    onBtPermissionsResult: () -> Unit,
    onSelectMode: (ConnectionMode) -> Unit,
    onToggleWifiScan: () -> Unit,
    onToggleBtScan: () -> Unit,
    onConnectDevice: (TvDevice) -> Unit,
    onConnectManualWifi: (name: String, ip: String, port: String, mac: String) -> Unit,
    onSubmitPin: (String) -> Unit,
    onCancelPairing: () -> Unit,
    onDisconnect: () -> Unit,
    onRemoveSaved: (TvDevice) -> Unit,
    onWakeTv: (String) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeChange: (ThemePreference) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onKeepAwakeChange: (Boolean) -> Unit,
    onSoundChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    var guideExpanded by rememberSaveable { mutableStateOf(false) }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        onBtPermissionsResult()
    }

    val btEnableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onBtPermissionsResult()
    }

    val btDiscoverableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onBtPermissionsResult()
    }

    // Pairing PIN dialog for Android TV Remote v2
    val pairingState = uiState.connectionState as? ConnectionState.PairingRequired
    if (pairingState != null) {
        PairingPinDialog(
            deviceName = pairingState.device.name,
            errorMessage = pairingState.errorMessage,
            strings = strings,
            onConfirm = onSubmitPin,
            onDismiss = onCancelPairing
        )
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
        ) {
            // Hero Banner Card with generated living-room TV artwork
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9.5f)
                ) {
                    val previewPainter = if (LocalInspectionMode.current) {
                        painterResource(R.drawable.img_minister_tv_setup_1798281389074)
                    } else null

                    AsyncImage(
                        model = R.drawable.img_minister_tv_setup_1798281389074,
                        contentDescription = strings.connectTitle,
                        placeholder = previewPainter,
                        error = previewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color(0xE60B0E14),
                                        Color(0x990B0E14),
                                        Color(0x330B0E14)
                                    )
                                )
                            )
                    )
                    Column(
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        Column(modifier = Modifier.widthIn(max = 260.dp)) {
                            Text(
                                text = strings.brandTag,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = DisplayFontFamily,
                                    color = MinisterCrimson,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = strings.connectTitle,
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = strings.connectSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFD0D8E5),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Current connection badge
                        when (val conn = uiState.connectionState) {
                            is ConnectionState.Connected -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = (if (conn.device.mode == ConnectionMode.BLUETOOTH) BluetoothBlue else WifiEmerald).copy(alpha = 0.2f),
                                        border = BorderStroke(
                                            1.dp,
                                            if (conn.device.mode == ConnectionMode.BLUETOOTH) BluetoothBlue else WifiEmerald
                                        )
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Icon(Icons.Rounded.CheckCircle, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "${conn.device.name} • ${strings.connected}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Surface(
                                        onClick = onDisconnect,
                                        shape = RoundedCornerShape(50),
                                        color = Color(0xCC1B2230),
                                        border = BorderStroke(1.dp, MinisterCrimson.copy(alpha = 0.6f)),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("disconnect_button")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 12.dp)
                                        ) {
                                            Icon(Icons.Rounded.LinkOff, null, tint = MinisterCrimson, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = strings.disconnectBtn,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            }
                            is ConnectionState.Connecting -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${strings.connecting} ${conn.deviceName}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White
                                    )
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }

            // Dual Mode Switcher: Wi-Fi vs Bluetooth
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(6.dp)
            ) {
                ConnectionModeSegment(
                    selected = uiState.selectedConnectionMode == ConnectionMode.WIFI,
                    icon = Icons.Rounded.Wifi,
                    label = strings.wifiTab,
                    accent = WifiEmerald,
                    tag = "mode_wifi_tab",
                    onClick = { onSelectMode(ConnectionMode.WIFI) },
                    modifier = Modifier.weight(1f)
                )
                ConnectionModeSegment(
                    selected = uiState.selectedConnectionMode == ConnectionMode.BLUETOOTH,
                    icon = Icons.Rounded.Bluetooth,
                    label = strings.bluetoothTab,
                    accent = BluetoothBlue,
                    tag = "mode_bluetooth_tab",
                    onClick = { onSelectMode(ConnectionMode.BLUETOOTH) },
                    modifier = Modifier.weight(1f)
                )
            }

            // Mode-Specific Content
            AnimatedContent(
                targetState = uiState.selectedConnectionMode,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "connection_mode_panel"
            ) { mode ->
                if (mode == ConnectionMode.WIFI) {
                    WifiConnectionSection(
                        uiState = uiState,
                        strings = strings,
                        onToggleScan = onToggleWifiScan,
                        onConnect = onConnectDevice,
                        onConnectManual = onConnectManualWifi
                    )
                } else {
                    BluetoothConnectionSection(
                        uiState = uiState,
                        strings = strings,
                        onRequestPermission = { btPermissionLauncher.launch(requiredBtPermissions) },
                        onEnableBluetooth = { runCatching { btEnableLauncher.launch(enableBtIntent) } },
                        onMakeDiscoverable = { runCatching { btDiscoverableLauncher.launch(discoverableIntent) } },
                        onToggleScan = onToggleBtScan,
                        onConnect = onConnectDevice
                    )
                }
            }

            // Saved TVs Section
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = strings.savedTvs,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (uiState.savedDevices.isEmpty()) {
                        Text(
                            text = strings.noSavedTvs,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        uiState.savedDevices.forEachIndexed { idx, tv ->
                            DeviceRowCard(
                                device = tv,
                                isConnected = (uiState.connectionState as? ConnectionState.Connected)?.device?.address == tv.address,
                                strings = strings,
                                tagPrefix = "saved_tv_$idx",
                                onConnect = { onConnectDevice(tv) },
                                onDelete = { onRemoveSaved(tv) },
                                onWake = if (tv.macAddress.isNotBlank() && tv.mode == ConnectionMode.WIFI) {
                                    { onWakeTv(tv.macAddress) }
                                } else null
                            )
                        }
                    }
                }
            }

            // Collapsible Setup Guide for Minister Smart Android TV
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .clickable { guideExpanded = !guideExpanded }
                            .padding(horizontal = 16.dp)
                            .testTag("setup_guide_toggle")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.HelpOutline, null, tint = MinisterCrimson, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = strings.setupGuideTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Icon(
                            imageVector = if (guideExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    AnimatedVisibility(visible = guideExpanded) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                        ) {
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(Icons.Rounded.Wifi, null, tint = WifiEmerald, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = strings.wifiGuideBody,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(Icons.Rounded.Bluetooth, null, tint = BluetoothBlue, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = strings.btGuideBody,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Settings Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Settings, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = strings.settingsTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    // Language selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = strings.languageLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppLanguage.entries.forEach { lang ->
                                ChoicePill(
                                    label = lang.label,
                                    selected = uiState.settings.language == lang,
                                    tag = "lang_${lang.code}",
                                    onClick = { onLanguageChange(lang) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // Theme selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = strings.themeLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChoicePill(strings.themeDark, uiState.settings.themePreference == ThemePreference.DARK, "theme_dark", Modifier.weight(1f)) {
                                onThemeChange(ThemePreference.DARK)
                            }
                            ChoicePill(strings.themeLight, uiState.settings.themePreference == ThemePreference.LIGHT, "theme_light", Modifier.weight(1f)) {
                                onThemeChange(ThemePreference.LIGHT)
                            }
                            ChoicePill(strings.themeSystem, uiState.settings.themePreference == ThemePreference.SYSTEM, "theme_system", Modifier.weight(1f)) {
                                onThemeChange(ThemePreference.SYSTEM)
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    SettingToggleRow(strings.hapticsLabel, uiState.settings.hapticsEnabled, "setting_haptics", onHapticsChange)
                    SettingToggleRow(strings.keepAwakeLabel, uiState.settings.keepScreenOn, "setting_keep_awake", onKeepAwakeChange)
                    SettingToggleRow(strings.soundClickLabel, uiState.settings.soundFeedbackEnabled, "setting_sound", onSoundChange)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun WifiConnectionSection(
    uiState: RemoteUiState,
    strings: AppStrings,
    onToggleScan: () -> Unit,
    onConnect: (TvDevice) -> Unit,
    onConnectManual: (String, String, String, String) -> Unit
) {
    var tvName by rememberSaveable { mutableStateOf("Minister Smart TV") }
    var ipAddress by rememberSaveable { mutableStateOf("") }
    var port by rememberSaveable { mutableStateOf("6466") }
    var macAddress by rememberSaveable { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Auto-Discovery Card
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, WifiEmerald.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.discoveredDevices,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val ipText = uiState.localIp?.let { "${strings.localIpLabel}: $it" }
                            ?: strings.wifiNotReady
                        Text(
                            text = ipText,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            color = if (uiState.localIp != null) WifiEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Button(
                        onClick = onToggleScan,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (uiState.wifiScanning) MaterialTheme.colorScheme.surfaceContainerHighest else WifiEmerald
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("wifi_scan_button")
                    ) {
                        if (uiState.wifiScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = WifiEmerald
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.stopScan, color = MaterialTheme.colorScheme.onSurface)
                        } else {
                            Icon(Icons.Rounded.Radar, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.scanDevices)
                        }
                    }
                }

                if (uiState.wifiScanning && uiState.wifiDiscovered.isEmpty()) {
                    Text(
                        text = strings.scanning,
                        style = MaterialTheme.typography.bodySmall,
                        color = WifiEmerald
                    )
                }

                if (uiState.wifiDiscovered.isEmpty() && !uiState.wifiScanning) {
                    Text(
                        text = strings.noWifiFound,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    uiState.wifiDiscovered.forEachIndexed { idx, tv ->
                        DeviceRowCard(
                            device = tv,
                            isConnected = (uiState.connectionState as? ConnectionState.Connected)?.device?.address == tv.address,
                            strings = strings,
                            tagPrefix = "wifi_tv_$idx",
                            onConnect = { onConnect(tv) }
                        )
                    }
                }
            }
        }

        // Manual IP Connect Card
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Router, null, tint = WifiEmerald, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.manualIpTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                OutlinedTextField(
                    value = tvName,
                    onValueChange = { tvName = it },
                    label = { Text(strings.tvNameLabel) },
                    singleLine = true,
                    colors = outlinedFieldColors(WifiEmerald),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_tv_name_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = ipAddress,
                        onValueChange = { ipAddress = it },
                        label = { Text(strings.ipLabel) },
                        placeholder = { Text("192.168.0.105") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = outlinedFieldColors(WifiEmerald),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(2f)
                            .testTag("manual_ip_input")
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter { ch -> ch.isDigit() } },
                        label = { Text(strings.portLabel) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = outlinedFieldColors(WifiEmerald),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("manual_port_input")
                    )
                }

                OutlinedTextField(
                    value = macAddress,
                    onValueChange = { macAddress = it },
                    label = { Text(strings.macLabel) },
                    placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                    singleLine = true,
                    colors = outlinedFieldColors(WifiEmerald),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_mac_input")
                )

                Button(
                    onClick = { onConnectManual(tvName, ipAddress, port, macAddress) },
                    colors = ButtonDefaults.buttonColors(containerColor = WifiEmerald),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("manual_wifi_connect_button")
                ) {
                    Icon(Icons.Rounded.Wifi, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.connectBtn, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun BluetoothConnectionSection(
    uiState: RemoteUiState,
    strings: AppStrings,
    onRequestPermission: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    onToggleScan: () -> Unit,
    onConnect: (TvDevice) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Permission prompt if needed
        if (!uiState.btHasPermissions) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = BluetoothBlue.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, BluetoothBlue.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Security, null, tint = BluetoothBlue, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.btPermissionTitle, style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = strings.btPermissionBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onRequestPermission,
                        colors = ButtonDefaults.buttonColors(containerColor = BluetoothBlue),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("bt_grant_permission_button")
                    ) {
                        Text(strings.grantPermission)
                    }
                }
            }
        } else if (!uiState.btEnabled) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = BluetoothBlue.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, BluetoothBlue.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Bluetooth, null, tint = BluetoothBlue, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.btOffTitle, style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = strings.btOffBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onEnableBluetooth,
                        colors = ButtonDefaults.buttonColors(containerColor = BluetoothBlue),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("bt_enable_button")
                    ) {
                        Text(strings.enableBt)
                    }
                }
            }
        }

        // HID Status & Discoverable Action Card
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, BluetoothBlue.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                val hidText = when (uiState.btHidStatus) {
                    HidProfileStatus.READY -> strings.hidReady
                    HidProfileStatus.INITIALIZING -> strings.hidInitializing
                    HidProfileStatus.UNAVAILABLE -> strings.hidUnavailable
                }
                val hidColor = when (uiState.btHidStatus) {
                    HidProfileStatus.READY -> WifiEmerald
                    HidProfileStatus.INITIALIZING -> Color(0xFFF59E0B)
                    HidProfileStatus.UNAVAILABLE -> MinisterCrimson
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(hidColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = hidText,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onMakeDiscoverable,
                        enabled = uiState.btHasPermissions && uiState.btEnabled,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, BluetoothBlue.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("bt_discoverable_button")
                    ) {
                        Icon(Icons.Rounded.Visibility, null, tint = BluetoothBlue, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.makeDiscoverable,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = onToggleScan,
                        enabled = uiState.btHasPermissions && uiState.btEnabled,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (uiState.btScanning) MaterialTheme.colorScheme.surfaceContainerHighest else BluetoothBlue
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("bt_scan_button")
                    ) {
                        if (uiState.btScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = BluetoothBlue)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.stopScan, color = MaterialTheme.colorScheme.onSurface)
                        } else {
                            Icon(Icons.Rounded.BluetoothSearching, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.scanDevices, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // Paired Bluetooth Devices
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                Text(strings.pairedDevices, style = MaterialTheme.typography.titleMedium)
                if (uiState.btPaired.isEmpty()) {
                    Text(
                        text = strings.noPairedBt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    uiState.btPaired.forEachIndexed { idx, tv ->
                        DeviceRowCard(
                            device = tv,
                            isConnected = (uiState.connectionState as? ConnectionState.Connected)?.device?.address == tv.address,
                            strings = strings,
                            tagPrefix = "bt_paired_$idx",
                            onConnect = { onConnect(tv) }
                        )
                    }
                }
            }
        }

        // Nearby Discovered Devices
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                Text(strings.nearbyDevices, style = MaterialTheme.typography.titleMedium)
                if (uiState.btDiscovered.isEmpty()) {
                    Text(
                        text = if (uiState.btScanning) strings.scanning else strings.noNearbyBt,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (uiState.btScanning) BluetoothBlue else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    uiState.btDiscovered.forEachIndexed { idx, tv ->
                        DeviceRowCard(
                            device = tv,
                            isConnected = (uiState.connectionState as? ConnectionState.Connected)?.device?.address == tv.address,
                            strings = strings,
                            tagPrefix = "bt_nearby_$idx",
                            onConnect = { onConnect(tv) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionModeSegment(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accent: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(15.dp),
        color = if (selected) accent else Color.Transparent,
        modifier = modifier
            .height(48.dp)
            .testTag(tag)
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DeviceRowCard(
    device: TvDevice,
    isConnected: Boolean,
    strings: AppStrings,
    tagPrefix: String,
    onConnect: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onWake: (() -> Unit)? = null
) {
    val accent = if (device.mode == ConnectionMode.BLUETOOTH) BluetoothBlue else WifiEmerald
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, if (isConnected) accent else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f))
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tv,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(if (device.mode == ConnectionMode.BLUETOOTH) "Bluetooth" else device.address)
                        if (device.serviceType.isNotBlank()) append(" • ${device.serviceType}")
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onWake != null) {
                IconButton(onClick = onWake, modifier = Modifier.testTag("${tagPrefix}_wake")) {
                    Icon(Icons.Rounded.PowerSettingsNew, strings.wakeBtn, tint = MinisterCrimson, modifier = Modifier.size(20.dp))
                }
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete, modifier = Modifier.testTag("${tagPrefix}_delete")) {
                    Icon(Icons.Rounded.DeleteOutline, "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
            Button(
                onClick = onConnect,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isConnected) MaterialTheme.colorScheme.surfaceContainerHighest else accent
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("${tagPrefix}_connect")
            ) {
                Text(
                    text = if (isConnected) strings.connected else strings.connectBtn,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isConnected) accent else Color.White
                )
            }
        }
    }
}

@Composable
private fun ChoicePill(
    label: String,
    selected: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MinisterCrimson else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, if (selected) MinisterCrimson else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .height(48.dp)
            .testTag(tag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun SettingToggleRow(
    label: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MinisterCrimson
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun PairingPinDialog(
    deviceName: String,
    errorMessage: String?,
    strings: AppStrings,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var pin by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.pinDialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "$deviceName\n${strings.pinDialogBody}",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 6) pin = it.uppercase() },
                    label = { Text(strings.pinLabel) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    textStyle = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily),
                    colors = outlinedFieldColors(WifiEmerald),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pairing_pin_input")
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MinisterCrimson
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(pin) },
                enabled = pin.length == 6,
                colors = ButtonDefaults.buttonColors(containerColor = WifiEmerald),
                modifier = Modifier.testTag("pairing_confirm_button")
            ) {
                Text(strings.confirmPair)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel)
            }
        }
    )
}

@Composable
private fun outlinedFieldColors(accent: Color) = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = accent,
    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
    focusedLabelColor = accent,
    cursorColor = accent
)
