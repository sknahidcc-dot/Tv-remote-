package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Mouse
import androidx.compose.material.icons.outlined.SettingsRemote
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.NavTab
import com.example.data.stringsFor
import com.example.ui.RemoteViewModel
import com.example.ui.screens.ConnectScreen
import com.example.ui.screens.KeyboardScreen
import com.example.ui.screens.RemoteScreen
import com.example.ui.screens.TouchpadScreen
import com.example.ui.theme.MinisterCrimson
import com.example.ui.theme.MinisterRemoteTheme

class MainActivity : ComponentActivity() {

    private val viewModel: RemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val strings = remember(uiState.settings.language) { stringsFor(uiState.settings.language) }
            val snackbarHostState = remember { SnackbarHostState() }

            // Keep screen awake when user enables option
            LaunchedEffect(uiState.settings.keepScreenOn) {
                if (uiState.settings.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            // Collect transient messages
            LaunchedEffect(Unit) {
                viewModel.messages.collect { msg ->
                    snackbarHostState.showSnackbar(msg)
                }
            }

            // Return to primary Remote screen when pressing Back on secondary tabs
            BackHandler(enabled = uiState.selectedTab != NavTab.REMOTE) {
                viewModel.selectTab(NavTab.REMOTE)
            }

            MinisterRemoteTheme(themePreference = uiState.settings.themePreference) {
                val navItems = remember(strings) {
                    listOf(
                        NavItem(NavTab.REMOTE, strings.tabRemote, Icons.Rounded.SettingsRemote, Icons.Outlined.SettingsRemote),
                        NavItem(NavTab.TOUCHPAD, strings.tabTouchpad, Icons.Rounded.Mouse, Icons.Outlined.Mouse),
                        NavItem(NavTab.KEYBOARD, strings.tabKeyboard, Icons.Rounded.Keyboard, Icons.Outlined.Keyboard),
                        NavItem(NavTab.CONNECT, strings.tabConnect, Icons.Rounded.Wifi, Icons.Outlined.Wifi)
                    )
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.surfaceContainerLow,
                                    MaterialTheme.colorScheme.background
                                )
                            )
                        )
                ) {
                    val useRail = maxWidth >= 600.dp

                    Scaffold(
                        containerColor = Color.Transparent,
                        contentWindowInsets = WindowInsets.safeDrawing,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            if (!useRail) {
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.96f),
                                    windowInsets = WindowInsets.navigationBars
                                ) {
                                    navItems.forEach { item ->
                                        val selected = uiState.selectedTab == item.tab
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { viewModel.selectTab(item.tab) },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                    contentDescription = item.label
                                                )
                                            },
                                            label = { Text(item.label, maxLines = 1) },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = MinisterCrimson,
                                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                                indicatorColor = MinisterCrimson.copy(alpha = 0.16f),
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                            modifier = Modifier.testTag("nav_${item.tab.route}")
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            if (useRail) {
                                NavigationRail(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                                ) {
                                    navItems.forEach { item ->
                                        val selected = uiState.selectedTab == item.tab
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = { viewModel.selectTab(item.tab) },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                    contentDescription = item.label
                                                )
                                            },
                                            label = { Text(item.label, maxLines = 1) },
                                            colors = NavigationRailItemDefaults.colors(
                                                selectedIconColor = MinisterCrimson,
                                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                                indicatorColor = MinisterCrimson.copy(alpha = 0.16f),
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                            modifier = Modifier.testTag("nav_rail_${item.tab.route}")
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                                AnimatedContent(
                                    targetState = uiState.selectedTab,
                                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                                    label = "main_tab_switch"
                                ) { tab ->
                                    when (tab) {
                                        NavTab.REMOTE -> RemoteScreen(
                                            uiState = uiState,
                                            strings = strings,
                                            onKey = viewModel::sendKey,
                                            onLaunchApp = viewModel::launchQuickApp,
                                            onToggleNumpad = viewModel::toggleNumpad,
                                            onOpenConnect = { viewModel.selectTab(NavTab.CONNECT) }
                                        )
                                        NavTab.TOUCHPAD -> TouchpadScreen(
                                            uiState = uiState,
                                            strings = strings,
                                            onMove = viewModel::onTouchpadMove,
                                            onScroll = viewModel::onTouchpadScroll,
                                            onResetAccum = viewModel::onTouchpadResetAccumulator,
                                            onClick = viewModel::onTouchpadClick,
                                            onKey = viewModel::sendKey,
                                            onSensitivityChange = viewModel::setTouchpadSensitivity,
                                            onOpenConnect = { viewModel.selectTab(NavTab.CONNECT) }
                                        )
                                        NavTab.KEYBOARD -> KeyboardScreen(
                                            uiState = uiState,
                                            strings = strings,
                                            onSendText = viewModel::sendText,
                                            onKey = viewModel::sendKey,
                                            onShortcut = viewModel::sendHidShortcut,
                                            onToggleLiveTyping = viewModel::setLiveTyping,
                                            onClearHistory = viewModel::clearTypedHistory,
                                            onOpenConnect = { viewModel.selectTab(NavTab.CONNECT) }
                                        )
                                        NavTab.CONNECT -> ConnectScreen(
                                            uiState = uiState,
                                            strings = strings,
                                            requiredBtPermissions = viewModel.requiredBluetoothPermissions(),
                                            enableBtIntent = viewModel.createEnableBluetoothIntent(),
                                            discoverableIntent = viewModel.createDiscoverableIntent(),
                                            bluetoothSettingsIntent = viewModel.createBluetoothSettingsIntent(),
                                            onBtPermissionsResult = viewModel::onBluetoothPermissionsResult,
                                            onSelectMode = viewModel::selectConnectionMode,
                                            onToggleWifiScan = viewModel::toggleWifiScan,
                                            onToggleBtScan = viewModel::toggleBluetoothScan,
                                            onProbeWifiIp = viewModel::probeWifiIp,
                                            onClearWifiDiagnostic = viewModel::clearWifiDiagnostic,
                                            onClearBtError = viewModel::clearBtError,
                                            onConnectDevice = viewModel::connectDevice,
                                            onConnectManualWifi = viewModel::connectManualWifi,
                                            onSubmitPin = viewModel::submitPairingPin,
                                            onCancelPairing = viewModel::cancelPairing,
                                            onDisconnect = viewModel::disconnect,
                                            onRemoveSaved = viewModel::removeSavedDevice,
                                            onWakeTv = viewModel::wakeTv,
                                            onLanguageChange = viewModel::setLanguage,
                                            onThemeChange = viewModel::setTheme,
                                            onHapticsChange = viewModel::setHaptics,
                                            onKeepAwakeChange = viewModel::setKeepAwake,
                                            onSoundChange = viewModel::setSoundFeedback
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class NavItem(
    val tab: NavTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)
