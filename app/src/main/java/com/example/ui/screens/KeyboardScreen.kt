package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AppStrings
import com.example.data.MinisterTvCatalog
import com.example.data.RemoteKey
import com.example.ui.RemoteUiState
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.TactileKeyButton
import com.example.ui.theme.BluetoothBlue
import com.example.ui.theme.MinisterCrimson
import com.example.ui.theme.MonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeyboardScreen(
    uiState: RemoteUiState,
    strings: AppStrings,
    onSendText: (String, Boolean) -> Unit,
    onKey: (RemoteKey) -> Unit,
    onShortcut: (Byte, Byte, String, RemoteKey?) -> Unit,
    onToggleLiveTyping: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onOpenConnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = uiState.settings.hapticsEnabled
    val sound = uiState.settings.soundFeedbackEnabled
    val clipboard = LocalClipboardManager.current
    var textInput by rememberSaveable { mutableStateOf("") }
    var lastLiveText by rememberSaveable { mutableStateOf("") }
    val scrollState = rememberScrollState()

    val quickChips = if (strings.isBn) {
        MinisterTvCatalog.quickSearchChipsBn
    } else {
        MinisterTvCatalog.quickSearchChipsEn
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
                .widthIn(max = 560.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = strings.keyboardTitle,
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

            // Text Input Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    OutlinedTextField(
                        value = textInput,
                        onValueChange = { updated ->
                            if (uiState.settings.liveTypingEnabled) {
                                if (updated.length > lastLiveText.length && updated.startsWith(lastLiveText)) {
                                    val diff = updated.substring(lastLiveText.length)
                                    onSendText(diff, false)
                                } else if (updated.length < lastLiveText.length && lastLiveText.startsWith(updated)) {
                                    val delCount = lastLiveText.length - updated.length
                                    repeat(delCount) { onKey(RemoteKey.DEL) }
                                }
                                lastLiveText = updated
                            }
                            textInput = updated
                        },
                        placeholder = { Text(strings.keyboardPlaceholder) },
                        singleLine = false,
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (textInput.isNotEmpty()) {
                                    onSendText(textInput, true)
                                    textInput = ""
                                    lastLiveText = ""
                                }
                            }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MinisterCrimson,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            cursorColor = MinisterCrimson
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tv_keyboard_input")
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TactileKeyButton(
                            onClick = {
                                val pasted = clipboard.getText()?.text.orEmpty()
                                if (pasted.isNotEmpty()) {
                                    textInput = pasted
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            hapticsEnabled = haptics,
                            soundEnabled = sound,
                            contentDescriptionText = strings.paste,
                            testTagName = "keyboard_paste_button",
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(strings.paste, style = MaterialTheme.typography.labelLarge)
                            }
                        }

                        TactileKeyButton(
                            onClick = {
                                textInput = ""
                                lastLiveText = ""
                            },
                            shape = RoundedCornerShape(14.dp),
                            hapticsEnabled = haptics,
                            soundEnabled = sound,
                            contentDescriptionText = strings.clear,
                            testTagName = "keyboard_clear_button",
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Clear, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(strings.clear, style = MaterialTheme.typography.labelLarge)
                            }
                        }

                        Button(
                            onClick = {
                                if (textInput.isNotEmpty()) {
                                    onSendText(textInput, true)
                                    textInput = ""
                                    lastLiveText = ""
                                } else {
                                    onKey(RemoteKey.ENTER)
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MinisterCrimson),
                            modifier = Modifier
                                .weight(1.3f)
                                .height(48.dp)
                                .testTag("keyboard_send_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.sendText, style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    // Live Typing Switch
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.liveTyping,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = strings.liveTypingHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = uiState.settings.liveTypingEnabled,
                            onCheckedChange = {
                                lastLiveText = textInput
                                onToggleLiveTyping(it)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = BluetoothBlue
                            ),
                            modifier = Modifier.testTag("live_typing_switch")
                        )
                    }
                }
            }

            // Primary Action Keys: Backspace, Space, Enter
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                TactileKeyButton(
                    onClick = { onKey(RemoteKey.DEL) },
                    hapticsEnabled = haptics,
                    soundEnabled = sound,
                    contentDescriptionText = "Backspace",
                    testTagName = "key_backspace",
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Backspace, "Backspace", modifier = Modifier.size(22.dp))
                }
                TactileKeyButton(
                    onClick = { onKey(RemoteKey.SPACE) },
                    hapticsEnabled = haptics,
                    soundEnabled = sound,
                    contentDescriptionText = "Space",
                    testTagName = "key_space",
                    modifier = Modifier
                        .weight(2f)
                        .height(52.dp)
                ) {
                    Icon(Icons.Rounded.SpaceBar, "Space", modifier = Modifier.size(24.dp))
                }
                TactileKeyButton(
                    onClick = { onKey(RemoteKey.ENTER) },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    borderColor = MinisterCrimson.copy(alpha = 0.5f),
                    hapticsEnabled = haptics,
                    soundEnabled = sound,
                    contentDescriptionText = "Enter",
                    testTagName = "key_enter",
                    modifier = Modifier
                        .weight(1.2f)
                        .height(52.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardReturn, "Enter", modifier = Modifier.size(22.dp))
                }
            }

            // Special Keys + Arrow Keys
            Text(
                text = strings.specialKeys,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SpecialKeyChip("ESC", "key_esc", haptics, sound, Modifier.weight(1f)) {
                        onKey(RemoteKey.ESCAPE)
                    }
                    SpecialKeyChip("TAB", "key_tab", haptics, sound, Modifier.weight(1f)) {
                        onKey(RemoteKey.TAB)
                    }
                    SpecialKeyChip("HOME", "key_move_home", haptics, sound, Modifier.weight(1f)) {
                        onKey(RemoteKey.MOVE_HOME)
                    }
                    SpecialKeyChip("END", "key_move_end", haptics, sound, Modifier.weight(1f)) {
                        onKey(RemoteKey.MOVE_END)
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Left Ctrl = 0x01; A=0x04, C=0x06, V=0x19
                    SpecialKeyChip("Ctrl+A", "key_ctrl_a", haptics, sound, Modifier.weight(1f)) {
                        onShortcut(0x01, 0x04, "CTRL+A", null)
                    }
                    SpecialKeyChip("Ctrl+C", "key_ctrl_c", haptics, sound, Modifier.weight(1f)) {
                        onShortcut(0x01, 0x06, "CTRL+C", null)
                    }
                    SpecialKeyChip("Ctrl+V", "key_ctrl_v", haptics, sound, Modifier.weight(1f)) {
                        onShortcut(0x01, 0x19, "CTRL+V", null)
                    }
                    SpecialKeyChip("DEL", "key_del", haptics, sound, Modifier.weight(1f)) {
                        onKey(RemoteKey.FORWARD_DEL)
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ArrowKeyBtn(Icons.Rounded.KeyboardArrowLeft, "Left", "kbd_left", haptics, sound, Modifier.weight(1f)) {
                        onKey(RemoteKey.DPAD_LEFT)
                    }
                    ArrowKeyBtn(Icons.Rounded.KeyboardArrowUp, "Up", "kbd_up", haptics, sound, Modifier.weight(1f)) {
                        onKey(RemoteKey.DPAD_UP)
                    }
                    ArrowKeyBtn(Icons.Rounded.KeyboardArrowDown, "Down", "kbd_down", haptics, sound, Modifier.weight(1f)) {
                        onKey(RemoteKey.DPAD_DOWN)
                    }
                    ArrowKeyBtn(Icons.Rounded.KeyboardArrowRight, "Right", "kbd_right", haptics, sound, Modifier.weight(1f)) {
                        onKey(RemoteKey.DPAD_RIGHT)
                    }
                }
            }

            // Quick Search Chips (Bangla & English)
            Text(
                text = strings.quickPhrases,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                quickChips.forEachIndexed { idx, phrase ->
                    Surface(
                        onClick = { onSendText(phrase, true) },
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("quick_phrase_$idx")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MinisterCrimson,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = phrase,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Recent Typed History
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = strings.recentHistory,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (uiState.typedHistory.isNotEmpty()) {
                            IconButton(
                                onClick = onClearHistory,
                                modifier = Modifier.testTag("clear_history_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = strings.clear,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    if (uiState.typedHistory.isEmpty()) {
                        Text(
                            text = strings.noHistory,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            uiState.typedHistory.take(8).forEachIndexed { idx, item ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .clickable { onSendText(item, true) }
                                        .padding(horizontal = 4.dp)
                                        .testTag("history_item_$idx")
                                ) {
                                    Text(
                                        text = item,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { textInput = item }) {
                                        Text(
                                            text = strings.sendText,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MinisterCrimson
                                        )
                                    }
                                }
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
private fun SpecialKeyChip(
    label: String,
    tag: String,
    haptics: Boolean,
    sound: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    TactileKeyButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        hapticsEnabled = haptics,
        soundEnabled = sound,
        contentDescriptionText = label,
        testTagName = tag,
        modifier = modifier.height(48.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Medium
            )
        )
    }
}

@Composable
private fun ArrowKeyBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    tag: String,
    haptics: Boolean,
    sound: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    TactileKeyButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        hapticsEnabled = haptics,
        soundEnabled = sound,
        contentDescriptionText = desc,
        testTagName = tag,
        modifier = modifier.height(48.dp)
    ) {
        Icon(icon, desc, modifier = Modifier.size(22.dp))
    }
}
