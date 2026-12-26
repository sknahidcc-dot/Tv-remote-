package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Input
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AppStrings
import com.example.data.MinisterTvCatalog
import com.example.data.QuickTvApp
import com.example.data.RemoteKey
import com.example.ui.RemoteUiState
import com.example.ui.components.CircularDpad
import com.example.ui.components.ColorKeysRow
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.NumberPadGrid
import com.example.ui.components.TactileKeyButton
import com.example.ui.components.VerticalRocker
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.MinisterCrimson
import com.example.ui.theme.MinisterCrimsonGlow

@Composable
fun RemoteScreen(
    uiState: RemoteUiState,
    strings: AppStrings,
    onKey: (RemoteKey) -> Unit,
    onLaunchApp: (QuickTvApp) -> Unit,
    onToggleNumpad: () -> Unit,
    onOpenConnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = uiState.settings.hapticsEnabled
    val sound = uiState.settings.soundFeedbackEnabled
    val scrollState = rememberScrollState()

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
                .widthIn(max = 520.dp)
        ) {
            // Top Brand + Connection Status + Power Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MinisterCrimson)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.brandTag,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = DisplayFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                letterSpacing = 1.8.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    ConnectionStatusPill(
                        connectionState = uiState.connectionState,
                        strings = strings,
                        ledPulseCounter = uiState.ledPulseCounter,
                        onClick = onOpenConnect
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                TactileKeyButton(
                    onClick = { onKey(RemoteKey.POWER) },
                    shape = CircleShape,
                    containerColor = MinisterCrimsonGlow,
                    contentColor = MinisterCrimson,
                    borderColor = MinisterCrimson.copy(alpha = 0.6f),
                    hapticsEnabled = haptics,
                    soundEnabled = sound,
                    contentDescriptionText = "Power",
                    testTagName = "power_button",
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = "Power",
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            // Utility Strip: Input, Search, Settings, Menu
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                SmallUtilityKey(
                    icon = Icons.Rounded.Input,
                    label = strings.input,
                    tag = "input_button",
                    haptics = haptics,
                    sound = sound,
                    onClick = { onKey(RemoteKey.INPUT) },
                    modifier = Modifier.weight(1f)
                )
                SmallUtilityKey(
                    icon = Icons.Rounded.Mic,
                    label = strings.search,
                    tag = "voice_search_button",
                    haptics = haptics,
                    sound = sound,
                    onClick = { onKey(RemoteKey.VOICE_SEARCH) },
                    modifier = Modifier.weight(1f)
                )
                SmallUtilityKey(
                    icon = Icons.Rounded.Settings,
                    label = "Settings",
                    tag = "tv_settings_button",
                    haptics = haptics,
                    sound = sound,
                    onClick = { onKey(RemoteKey.SETTINGS) },
                    modifier = Modifier.weight(1f)
                )
                SmallUtilityKey(
                    icon = Icons.Rounded.Menu,
                    label = strings.menu,
                    tag = "menu_button",
                    haptics = haptics,
                    sound = sound,
                    onClick = { onKey(RemoteKey.MENU) },
                    modifier = Modifier.weight(1f)
                )
            }

            // D-Pad / Numpad Hero Deck
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.7f),
                                    MaterialTheme.colorScheme.surfaceContainerLowest
                                )
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    // Toggle pill: D-Pad vs 123
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(4.dp)
                    ) {
                        ModeChip(
                            selected = !uiState.isNumpadVisible,
                            icon = Icons.Rounded.Gamepad,
                            label = strings.dpadMode,
                            tag = "toggle_dpad_chip",
                            onClick = { if (uiState.isNumpadVisible) onToggleNumpad() }
                        )
                        ModeChip(
                            selected = uiState.isNumpadVisible,
                            icon = Icons.Rounded.Dialpad,
                            label = strings.numpadMode,
                            tag = "toggle_numpad_chip",
                            onClick = { if (!uiState.isNumpadVisible) onToggleNumpad() }
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    AnimatedContent(
                        targetState = uiState.isNumpadVisible,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "dpad_numpad_switch"
                    ) { showNumpad ->
                        if (showNumpad) {
                            NumberPadGrid(
                                hapticsEnabled = haptics,
                                soundEnabled = sound,
                                onKey = onKey,
                                modifier = Modifier.height(236.dp)
                            )
                        } else {
                            CircularDpad(
                                size = 236.dp,
                                hapticsEnabled = haptics,
                                soundEnabled = sound,
                                onKey = onKey
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Navigation Bar: Back, Home, Apps
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TactileKeyButton(
                            onClick = { onKey(RemoteKey.BACK) },
                            shape = RoundedCornerShape(18.dp),
                            hapticsEnabled = haptics,
                            soundEnabled = sound,
                            contentDescriptionText = strings.back,
                            testTagName = "back_button",
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = strings.back,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        TactileKeyButton(
                            onClick = { onKey(RemoteKey.HOME) },
                            shape = RoundedCornerShape(18.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            borderColor = MinisterCrimson.copy(alpha = 0.35f),
                            hapticsEnabled = haptics,
                            soundEnabled = sound,
                            contentDescriptionText = strings.home,
                            testTagName = "home_button",
                            modifier = Modifier
                                .weight(1.2f)
                                .height(50.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Home,
                                contentDescription = strings.home,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        TactileKeyButton(
                            onClick = { onKey(RemoteKey.RECENTS) },
                            shape = RoundedCornerShape(18.dp),
                            hapticsEnabled = haptics,
                            soundEnabled = sound,
                            contentDescriptionText = strings.apps,
                            testTagName = "apps_button",
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Apps,
                                contentDescription = strings.apps,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            // Dual Vertical Rockers (VOL & CH) with Center Quick Controls
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                VerticalRocker(
                    label = strings.vol,
                    hapticsEnabled = haptics,
                    soundEnabled = sound,
                    onUp = { onKey(RemoteKey.VOLUME_UP) },
                    onDown = { onKey(RemoteKey.VOLUME_DOWN) },
                    onCenter = { onKey(RemoteKey.MUTE) },
                    testTagPrefix = "vol"
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 16.dp)
                ) {
                    TactileKeyButton(
                        onClick = { onKey(RemoteKey.MUTE) },
                        shape = RoundedCornerShape(20.dp),
                        hapticsEnabled = haptics,
                        soundEnabled = sound,
                        contentDescriptionText = strings.mute,
                        testTagName = "mute_button",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                                contentDescription = null,
                                tint = MinisterCrimson,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = strings.mute,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    TactileKeyButton(
                        onClick = { onKey(RemoteKey.GUIDE) },
                        shape = RoundedCornerShape(20.dp),
                        hapticsEnabled = haptics,
                        soundEnabled = sound,
                        contentDescriptionText = "EPG Guide",
                        testTagName = "guide_button",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tv,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "EPG",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = DisplayFontFamily,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                    TactileKeyButton(
                        onClick = { onKey(RemoteKey.INFO) },
                        shape = RoundedCornerShape(20.dp),
                        hapticsEnabled = haptics,
                        soundEnabled = sound,
                        contentDescriptionText = "Info",
                        testTagName = "info_button",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "INFO",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = DisplayFontFamily,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                }

                VerticalRocker(
                    label = strings.ch,
                    hapticsEnabled = haptics,
                    soundEnabled = sound,
                    onUp = { onKey(RemoteKey.CHANNEL_UP) },
                    onDown = { onKey(RemoteKey.CHANNEL_DOWN) },
                    onCenter = { onKey(RemoteKey.GUIDE) },
                    testTagPrefix = "ch"
                )
            }

            // Media Transport Row
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    MediaIconKey(Icons.Rounded.SkipPrevious, "Previous", "media_prev_button", haptics, sound) {
                        onKey(RemoteKey.PREVIOUS)
                    }
                    MediaIconKey(Icons.Rounded.FastRewind, "Rewind", "media_rew_button", haptics, sound) {
                        onKey(RemoteKey.REWIND)
                    }
                    TactileKeyButton(
                        onClick = { onKey(RemoteKey.PLAY_PAUSE) },
                        shape = CircleShape,
                        containerColor = MinisterCrimson,
                        contentColor = Color.White,
                        borderColor = MinisterCrimson,
                        hapticsEnabled = haptics,
                        soundEnabled = sound,
                        contentDescriptionText = "Play or Pause",
                        testTagName = "media_play_pause_button",
                        modifier = Modifier.size(54.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Play/Pause",
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    MediaIconKey(Icons.Rounded.FastForward, "Fast Forward", "media_ff_button", haptics, sound) {
                        onKey(RemoteKey.FAST_FORWARD)
                    }
                    MediaIconKey(Icons.Rounded.SkipNext, "Next", "media_next_button", haptics, sound) {
                        onKey(RemoteKey.NEXT)
                    }
                }
            }

            // Color Keys
            ColorKeysRow(hapticsEnabled = haptics, soundEnabled = sound, onKey = onKey)

            // Quick Bangladeshi Smart TV Apps Launcher
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = strings.quickApps,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp)
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(end = 8.dp)
                ) {
                    items(MinisterTvCatalog.quickApps, key = { it.id }) { app ->
                        val accent = Color(app.accentHex)
                        Surface(
                            onClick = { onLaunchApp(app) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("quick_app_${app.id}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = DisplayFontFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SmallUtilityKey(
    icon: ImageVector,
    label: String,
    tag: String,
    haptics: Boolean,
    sound: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    TactileKeyButton(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        hapticsEnabled = haptics,
        soundEnabled = sound,
        contentDescriptionText = label,
        testTagName = tag,
        modifier = modifier.height(54.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ModeChip(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) MinisterCrimson else Color.Transparent,
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MediaIconKey(
    icon: ImageVector,
    desc: String,
    tag: String,
    haptics: Boolean,
    sound: Boolean,
    onClick: () -> Unit
) {
    TactileKeyButton(
        onClick = onClick,
        shape = CircleShape,
        containerColor = Color.Transparent,
        borderColor = Color.Transparent,
        hapticsEnabled = haptics,
        soundEnabled = sound,
        contentDescriptionText = desc,
        testTagName = tag,
        modifier = Modifier.size(48.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(24.dp)
        )
    }
}
