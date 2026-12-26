package com.example.ui.components

import android.view.SoundEffectConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AppStrings
import com.example.data.ConnectionMode
import com.example.data.ConnectionState
import com.example.data.RemoteKey
import com.example.ui.theme.BluetoothBlue
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.MinisterCrimson
import com.example.ui.theme.RemoteColorBlue
import com.example.ui.theme.RemoteColorGreen
import com.example.ui.theme.RemoteColorRed
import com.example.ui.theme.RemoteColorYellow
import com.example.ui.theme.WifiEmerald
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
fun feedbackTrigger(hapticsEnabled: Boolean, soundEnabled: Boolean): () -> Unit {
    val haptics = LocalHapticFeedback.current
    val view = LocalView.current
    return remember(hapticsEnabled, soundEnabled, haptics, view) {
        {
            if (hapticsEnabled) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            if (soundEnabled) {
                view.playSoundEffect(SoundEffectConstants.CLICK)
            }
        }
    }
}

@Composable
fun ConnectionStatusPill(
    connectionState: ConnectionState,
    strings: AppStrings,
    ledPulseCounter: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pulseTransition = rememberInfiniteTransition(label = "conn_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse_alpha"
    )

    var commandFlash by remember { mutableStateOf(false) }
    LaunchedEffect(ledPulseCounter) {
        if (ledPulseCounter > 0) {
            commandFlash = true
            delay(160)
            commandFlash = false
        }
    }

    val dotColor by animateColorAsState(
        targetValue = when (connectionState) {
            is ConnectionState.Connected -> if (connectionState.device.mode == ConnectionMode.BLUETOOTH) {
                BluetoothBlue
            } else {
                WifiEmerald
            }
            is ConnectionState.Connecting, is ConnectionState.PairingRequired -> Color(0xFFF59E0B)
            is ConnectionState.Error -> MinisterCrimson
            ConnectionState.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        },
        label = "dot_color"
    )

    val labelText = when (connectionState) {
        is ConnectionState.Connected -> connectionState.device.name
        is ConnectionState.Connecting -> strings.connecting
        is ConnectionState.PairingRequired -> strings.pairingNeeded
        is ConnectionState.Error -> strings.tapToConnect
        ConnectionState.Disconnected -> strings.tapToConnect
    }

    val icon: ImageVector = when (connectionState) {
        is ConnectionState.Connected -> if (connectionState.device.mode == ConnectionMode.BLUETOOTH) {
            Icons.Rounded.Bluetooth
        } else {
            Icons.Rounded.Wifi
        }
        is ConnectionState.Connecting -> if (connectionState.mode == ConnectionMode.BLUETOOTH) {
            Icons.Rounded.Bluetooth
        } else {
            Icons.Rounded.Wifi
        }
        else -> Icons.Rounded.WifiOff
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = if (commandFlash) MinisterCrimson else dotColor.copy(alpha = 0.4f)
        ),
        modifier = modifier
            .height(48.dp)
            .testTag("connection_status_pill")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        if (connectionState is ConnectionState.Connecting ||
                            connectionState is ConnectionState.PairingRequired
                        ) dotColor.copy(alpha = pulseAlpha)
                        else dotColor
                    )
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = dotColor,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TactileKeyButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    borderColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
    enabled: Boolean = true,
    hapticsEnabled: Boolean = true,
    soundEnabled: Boolean = false,
    contentDescriptionText: String,
    testTagName: String,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "key_scale"
    )
    val trigger = feedbackTrigger(hapticsEnabled, soundEnabled)

    Surface(
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, if (isPressed) MinisterCrimson.copy(alpha = 0.7f) else borderColor),
        tonalElevation = if (isPressed) 0.dp else 3.dp,
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = ripple(color = MinisterCrimson.copy(alpha = 0.35f)),
                role = Role.Button,
                onClick = {
                    trigger()
                    onClick()
                }
            )
            .semantics { contentDescription = contentDescriptionText }
            .testTag(testTagName)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            content()
        }
    }
}

@Composable
fun RepeatableKeySegment(
    icon: ImageVector,
    contentDescriptionText: String,
    testTagName: String,
    hapticsEnabled: Boolean,
    soundEnabled: Boolean,
    onStep: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf(false) }
    val trigger = feedbackTrigger(hapticsEnabled, soundEnabled)
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "seg_scale"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(RoundedCornerShape(24.dp))
            .background(
                if (pressed) MinisterCrimson.copy(alpha = 0.22f) else Color.Transparent
            )
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        trigger()
                        onStep()
                        val job = scope.launch {
                            delay(380)
                            while (isActive) {
                                trigger()
                                onStep()
                                delay(140)
                            }
                        }
                        tryAwaitRelease()
                        job.cancel()
                        pressed = false
                    }
                )
            }
            .semantics { contentDescription = contentDescriptionText }
            .testTag(testTagName)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescriptionText,
            tint = if (pressed) MinisterCrimson else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(26.dp)
        )
    }
}

@Composable
fun VerticalRocker(
    label: String,
    topIcon: ImageVector = Icons.Rounded.Add,
    bottomIcon: ImageVector = Icons.Rounded.Remove,
    centerIcon: ImageVector? = null,
    centerLabel: String? = null,
    hapticsEnabled: Boolean,
    soundEnabled: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onCenter: (() -> Unit)? = null,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    val trigger = feedbackTrigger(hapticsEnabled, soundEnabled)

    Surface(
        shape = RoundedCornerShape(36.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
        tonalElevation = 4.dp,
        modifier = modifier
            .width(82.dp)
            .height(178.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 4.dp, horizontal = 4.dp)
        ) {
            RepeatableKeySegment(
                icon = topIcon,
                contentDescriptionText = "$label Up",
                testTagName = "${testTagPrefix}_up_button",
                hapticsEnabled = hapticsEnabled,
                soundEnabled = soundEnabled,
                onStep = onUp,
                modifier = Modifier.weight(1f)
            )

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(CircleShape)
                    .let { base ->
                        if (onCenter != null) {
                            base.clickable {
                                trigger()
                                onCenter()
                            }
                        } else base
                    }
                    .testTag("${testTagPrefix}_center_button")
            ) {
                if (centerIcon != null) {
                    Icon(
                        imageVector = centerIcon,
                        contentDescription = centerLabel ?: label,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = DisplayFontFamily,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            RepeatableKeySegment(
                icon = bottomIcon,
                contentDescriptionText = "$label Down",
                testTagName = "${testTagPrefix}_down_button",
                hapticsEnabled = hapticsEnabled,
                soundEnabled = soundEnabled,
                onStep = onDown,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun CircularDpad(
    size: Dp = 236.dp,
    hapticsEnabled: Boolean,
    soundEnabled: Boolean,
    onKey: (RemoteKey) -> Unit,
    modifier: Modifier = Modifier
) {
    val bgOuter = MaterialTheme.colorScheme.surfaceContainerHigh
    val bgEdge = MaterialTheme.colorScheme.surfaceContainerLow
    val bgInner = MaterialTheme.colorScheme.surfaceContainerHighest
    val ringColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size)
    ) {
        // Sculpted metallic outer disc canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = this.size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(bgOuter, bgEdge),
                    center = Offset(radius * 0.85f, radius * 0.7f),
                    radius = radius * 1.25f
                ),
                radius = radius
            )
            drawCircle(
                color = ringColor,
                radius = radius - 1.5f,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
            )
            // Subtle cross guide grooves
            drawCircle(
                color = ringColor.copy(alpha = 0.25f),
                radius = radius * 0.50f,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
            )
        }

        // UP
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 6.dp)
                .size(64.dp)
        ) {
            RepeatableKeySegment(
                icon = Icons.Rounded.KeyboardArrowUp,
                contentDescriptionText = "D-Pad Up",
                testTagName = "dpad_up_button",
                hapticsEnabled = hapticsEnabled,
                soundEnabled = soundEnabled,
                onStep = { onKey(RemoteKey.DPAD_UP) },
                modifier = Modifier.fillMaxSize()
            )
        }

        // DOWN
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 6.dp)
                .size(64.dp)
        ) {
            RepeatableKeySegment(
                icon = Icons.Rounded.KeyboardArrowDown,
                contentDescriptionText = "D-Pad Down",
                testTagName = "dpad_down_button",
                hapticsEnabled = hapticsEnabled,
                soundEnabled = soundEnabled,
                onStep = { onKey(RemoteKey.DPAD_DOWN) },
                modifier = Modifier.fillMaxSize()
            )
        }

        // LEFT
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 6.dp)
                .size(64.dp)
        ) {
            RepeatableKeySegment(
                icon = Icons.Rounded.KeyboardArrowLeft,
                contentDescriptionText = "D-Pad Left",
                testTagName = "dpad_left_button",
                hapticsEnabled = hapticsEnabled,
                soundEnabled = soundEnabled,
                onStep = { onKey(RemoteKey.DPAD_LEFT) },
                modifier = Modifier.fillMaxSize()
            )
        }

        // RIGHT
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp)
                .size(64.dp)
        ) {
            RepeatableKeySegment(
                icon = Icons.Rounded.KeyboardArrowRight,
                contentDescriptionText = "D-Pad Right",
                testTagName = "dpad_right_button",
                hapticsEnabled = hapticsEnabled,
                soundEnabled = soundEnabled,
                onStep = { onKey(RemoteKey.DPAD_RIGHT) },
                modifier = Modifier.fillMaxSize()
            )
        }

        // OK Center Hub
        TactileKeyButton(
            onClick = { onKey(RemoteKey.DPAD_CENTER) },
            shape = CircleShape,
            containerColor = bgInner,
            borderColor = MinisterCrimson.copy(alpha = 0.55f),
            hapticsEnabled = hapticsEnabled,
            soundEnabled = soundEnabled,
            contentDescriptionText = "OK",
            testTagName = "dpad_ok_button",
            modifier = Modifier
                .size(size * 0.37f)
                .border(1.5.dp, MinisterCrimson.copy(alpha = 0.25f), CircleShape)
        ) {
            Text(
                text = "OK",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = DisplayFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    letterSpacing = 1.sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun NumberPadGrid(
    hapticsEnabled: Boolean,
    soundEnabled: Boolean,
    onKey: (RemoteKey) -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = listOf(
        listOf(RemoteKey.NUM_1, RemoteKey.NUM_2, RemoteKey.NUM_3),
        listOf(RemoteKey.NUM_4, RemoteKey.NUM_5, RemoteKey.NUM_6),
        listOf(RemoteKey.NUM_7, RemoteKey.NUM_8, RemoteKey.NUM_9),
        listOf(RemoteKey.INFO, RemoteKey.NUM_0, RemoteKey.DEL)
    )
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxWidth()
    ) {
        rows.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                row.forEach { key ->
                    val display = when (key) {
                        RemoteKey.INFO -> "INFO"
                        RemoteKey.DEL -> "⌫"
                        else -> key.label
                    }
                    TactileKeyButton(
                        onClick = { onKey(key) },
                        shape = RoundedCornerShape(16.dp),
                        hapticsEnabled = hapticsEnabled,
                        soundEnabled = soundEnabled,
                        contentDescriptionText = display,
                        testTagName = "numpad_${key.name.lowercase()}",
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                    ) {
                        Text(
                            text = display,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = DisplayFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = if (key == RemoteKey.INFO) 12.sp else 18.sp
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ColorKeysRow(
    hapticsEnabled: Boolean,
    soundEnabled: Boolean,
    onKey: (RemoteKey) -> Unit,
    modifier: Modifier = Modifier
) {
    val items = listOf(
        Triple(RemoteKey.COLOR_RED, RemoteColorRed, "Red"),
        Triple(RemoteKey.COLOR_GREEN, RemoteColorGreen, "Green"),
        Triple(RemoteKey.COLOR_YELLOW, RemoteColorYellow, "Yellow"),
        Triple(RemoteKey.COLOR_BLUE, RemoteColorBlue, "Blue")
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        items.forEach { (key, color, desc) ->
            TactileKeyButton(
                onClick = { onKey(key) },
                shape = RoundedCornerShape(14.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                borderColor = color.copy(alpha = 0.35f),
                hapticsEnabled = hapticsEnabled,
                soundEnabled = soundEnabled,
                contentDescriptionText = "$desc button",
                testTagName = "color_${desc.lowercase()}_button",
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(color)
                )
            }
        }
    }
}
