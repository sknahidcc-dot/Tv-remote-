package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.AppStrings
import com.example.data.ConnectionMode
import com.example.data.ConnectionState
import com.example.data.RemoteKey
import com.example.ui.RemoteUiState
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.TactileKeyButton
import com.example.ui.components.feedbackTrigger
import com.example.ui.theme.BluetoothBlue
import com.example.ui.theme.MinisterCrimson
import com.example.ui.theme.WifiEmerald
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun TouchpadScreen(
    uiState: RemoteUiState,
    strings: AppStrings,
    onMove: (Float, Float) -> Unit,
    onScroll: (Float) -> Unit,
    onResetAccum: () -> Unit,
    onClick: (rightClick: Boolean) -> Unit,
    onKey: (RemoteKey) -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onOpenConnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = uiState.settings.hapticsEnabled
    val sound = uiState.settings.soundFeedbackEnabled
    val trigger = feedbackTrigger(haptics, sound)
    val scope = rememberCoroutineScope()

    val isBtConnected = uiState.connectionState is ConnectionState.Connected &&
        uiState.connectionState.device.mode == ConnectionMode.BLUETOOTH
    val accent = if (isBtConnected) BluetoothBlue else WifiEmerald

    var pointerPos by remember { mutableStateOf<Offset?>(null) }
    val rippleRadius = remember { Animatable(0f) }
    val rippleAlpha = remember { Animatable(0f) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
        ) {
            // Top bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = strings.touchpadTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                ConnectionStatusPill(
                    connectionState = uiState.connectionState,
                    strings = strings,
                    ledPulseCounter = uiState.ledPulseCounter,
                    onClick = onOpenConnect
                )
            }

            // Mode badge explaining BT real mouse vs Wi-Fi gesture navigation
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = accent.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = if (isBtConnected) Icons.Rounded.Bluetooth else Icons.Rounded.Wifi,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isBtConnected) strings.touchpadBtHint else strings.touchpadWifiHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Quick nav strip above trackpad
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                TactileKeyButton(
                    onClick = { onKey(RemoteKey.BACK) },
                    shape = RoundedCornerShape(16.dp),
                    hapticsEnabled = haptics,
                    soundEnabled = sound,
                    contentDescriptionText = strings.back,
                    testTagName = "touchpad_back_button",
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.back, style = MaterialTheme.typography.labelLarge)
                    }
                }
                TactileKeyButton(
                    onClick = { onKey(RemoteKey.HOME) },
                    shape = RoundedCornerShape(16.dp),
                    hapticsEnabled = haptics,
                    soundEnabled = sound,
                    contentDescriptionText = strings.home,
                    testTagName = "touchpad_home_button",
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Home, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.home, style = MaterialTheme.typography.labelLarge)
                    }
                }
                TactileKeyButton(
                    onClick = { onKey(RemoteKey.MENU) },
                    shape = RoundedCornerShape(16.dp),
                    hapticsEnabled = haptics,
                    soundEnabled = sound,
                    contentDescriptionText = strings.menu,
                    testTagName = "touchpad_menu_button",
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Menu, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.menu, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            // Main Touchpad Canvas + Right Scroll Strip
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.5.dp, accent.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("touchpad_surface")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val downTime = System.currentTimeMillis()
                                    val downPos = down.position
                                    pointerPos = downPos
                                    var lastPos = downPos
                                    var movedDist = 0f
                                    var twoFingerUsed = false

                                    do {
                                        val event = awaitPointerEvent()
                                        val active = event.changes.filter { it.pressed }
                                        if (active.size >= 2) {
                                            twoFingerUsed = true
                                            val curAvgY = active.map { it.position.y }.average().toFloat()
                                            val prevAvgY = active.map { it.previousPosition.y }.average().toFloat()
                                            val dy = curAvgY - prevAvgY
                                            if (abs(dy) > 1.5f) {
                                                onScroll(dy)
                                            }
                                            active.forEach { it.consume() }
                                        } else if (active.size == 1) {
                                            val cur = active[0].position
                                            val dx = cur.x - lastPos.x
                                            val dy = cur.y - lastPos.y
                                            lastPos = cur
                                            pointerPos = cur
                                            movedDist += abs(dx) + abs(dy)
                                            if (movedDist > 8f) {
                                                onMove(dx, dy)
                                            }
                                            active[0].consume()
                                        }
                                    } while (event.changes.any { it.pressed })

                                    val elapsed = System.currentTimeMillis() - downTime
                                    if (movedDist < 16f && !twoFingerUsed) {
                                        trigger()
                                        val isLong = elapsed >= 450L
                                        onClick(isLong)
                                        scope.launch {
                                            rippleRadius.snapTo(12f)
                                            rippleAlpha.snapTo(0.6f)
                                            launch { rippleRadius.animateTo(110f, tween(320)) }
                                            launch { rippleAlpha.animateTo(0f, tween(320)) }
                                        }
                                    } else if (movedDist < 20f && twoFingerUsed) {
                                        trigger()
                                        onClick(true)
                                    }
                                    onResetAccum()
                                    pointerPos = null
                                }
                            }
                    ) {
                        val dotColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.16f)
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(accent.copy(alpha = 0.08f), Color.Transparent),
                                    center = pointerPos ?: Offset(size.width / 2f, size.height / 2f),
                                    radius = size.minDimension * 0.7f
                                )
                            )
                            val spacing = 26.dp.toPx()
                            var x = spacing
                            while (x < size.width - spacing / 2f) {
                                var y = spacing
                                while (y < size.height - spacing / 2f) {
                                    drawCircle(
                                        color = dotColor,
                                        radius = 1.6.dp.toPx(),
                                        center = Offset(x, y)
                                    )
                                    y += spacing
                                }
                                x += spacing
                            }

                            pointerPos?.let { p ->
                                drawCircle(
                                    color = accent.copy(alpha = 0.25f),
                                    radius = 30.dp.toPx(),
                                    center = p
                                )
                                drawCircle(
                                    color = accent,
                                    radius = 7.dp.toPx(),
                                    center = p
                                )
                            }
                            if (rippleAlpha.value > 0f) {
                                drawCircle(
                                    color = accent.copy(alpha = rippleAlpha.value),
                                    radius = rippleRadius.value,
                                    center = pointerPos ?: Offset(size.width / 2f, size.height / 2f)
                                )
                            }
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.Mouse,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                                modifier = Modifier.size(34.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = strings.touchpadDragHere,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                // Vertical Scroll Strip
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .width(56.dp)
                        .fillMaxHeight()
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragEnd = { onResetAccum() },
                                onDragCancel = { onResetAccum() }
                            ) { change, dragAmount ->
                                change.consume()
                                onScroll(dragAmount.y)
                            }
                        }
                        .testTag("touchpad_scroll_strip")
                ) {
                    Column(
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = strings.scrollLabel,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = strings.scrollLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Mouse Click Buttons
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                TactileKeyButton(
                    onClick = { onClick(false) },
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    borderColor = accent.copy(alpha = 0.45f),
                    hapticsEnabled = haptics,
                    soundEnabled = sound,
                    contentDescriptionText = strings.leftClick,
                    testTagName = "mouse_left_click",
                    modifier = Modifier
                        .weight(1.3f)
                        .height(54.dp)
                ) {
                    Text(
                        text = strings.leftClick,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
                TactileKeyButton(
                    onClick = { onClick(true) },
                    shape = RoundedCornerShape(18.dp),
                    hapticsEnabled = haptics,
                    soundEnabled = sound,
                    contentDescriptionText = strings.rightClick,
                    testTagName = "mouse_right_click",
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                ) {
                    Text(
                        text = strings.rightClick,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }

            // Sensitivity Slider
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = strings.sensitivity,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(64.dp)
                    )
                    Slider(
                        value = uiState.settings.touchpadSensitivity,
                        onValueChange = onSensitivityChange,
                        valueRange = 0.6f..3.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = MinisterCrimson,
                            activeTrackColor = MinisterCrimson
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("touchpad_sensitivity_slider")
                    )
                    Text(
                        text = "${String.format(java.util.Locale.US, "%.1f", uiState.settings.touchpadSensitivity)}x",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.width(40.dp),
                        textAlign = TextAlign.End
                    )
                }
            }
        }
    }
}
