package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.AnimationKeyframe
import com.example.model.BottomPanelTab
import com.example.model.LogLevel
import com.example.model.TerminalLogEntry
import com.example.ui.theme.EngineBg
import com.example.ui.theme.EngineBlue
import com.example.ui.theme.EngineBorder
import com.example.ui.theme.EngineSurface
import com.example.ui.theme.EngineSurfaceElevated
import com.example.ui.theme.EngineSurfaceVariant
import com.example.ui.theme.EngineTextMuted
import com.example.ui.theme.EngineTextPrimary
import com.example.ui.theme.EngineTextSecondary
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import java.util.Locale

@Composable
fun BottomDockPanel(
    modifier: Modifier = Modifier,
    activeTab: BottomPanelTab,
    isExpanded: Boolean,
    dockHeight: Dp = 126.dp,
    logs: List<TerminalLogEntry>,
    keyframes: List<AnimationKeyframe>,
    timelineSeconds: Float,
    timelineDurationSec: Float,
    isTimelinePlaying: Boolean,
    onSelectTab: (BottomPanelTab) -> Unit,
    onToggleExpand: () -> Unit,
    onExecuteCommand: (String) -> Unit,
    onScrubTimeline: (Float) -> Unit,
    onAddKeyframe: () -> Unit,
    onToggleTimelinePlay: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(EngineSurface)
            .border(1.dp, EngineBorder)
    ) {
        // Tab bar: Terminal | AnimationTimeLine + Collapse/Expand toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(EngineSurfaceVariant)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BottomPanelTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (selected) EngineBlue else Color.Transparent)
                            .clickable {
                                onSelectTab(tab)
                                if (!isExpanded) onToggleExpand()
                            }
                            .testTag("bottom_tab_${tab.name.lowercase()}")
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (tab == BottomPanelTab.TERMINAL) Icons.Default.Terminal else Icons.Default.Timeline,
                            contentDescription = null,
                            tint = if (selected) EngineTextPrimary else EngineTextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (selected) EngineTextPrimary else EngineTextSecondary
                        )
                    }
                }
            }

            IconButton(
                onClick = onToggleExpand,
                modifier = Modifier
                    .size(28.dp)
                    .testTag("toggle_bottom_dock_btn")
            ) {
                Icon(
                    imageVector = if (isExpanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                    contentDescription = if (isExpanded) "Collapse Dock" else "Expand Dock",
                    tint = EngineTextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (isExpanded) {
            HorizontalDivider(color = EngineBorder, thickness = 1.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(dockHeight)
            ) {
                when (activeTab) {
                    BottomPanelTab.TERMINAL -> TerminalTabContent(
                        logs = logs,
                        onExecuteCommand = onExecuteCommand
                    )
                    BottomPanelTab.ANIMATION_TIMELINE -> AnimationTimelineTabContent(
                        keyframes = keyframes,
                        timelineSeconds = timelineSeconds,
                        durationSec = timelineDurationSec,
                        isPlaying = isTimelinePlaying,
                        onScrub = onScrubTimeline,
                        onAddKeyframe = onAddKeyframe,
                        onTogglePlay = onToggleTimelinePlay
                    )
                }
            }
        }
    }
}

@Composable
private fun TerminalTabContent(
    logs: List<TerminalLogEntry>,
    onExecuteCommand: (String) -> Unit
) {
    val listState = rememberLazyListState()
    var cmdInput by remember { mutableStateOf("") }

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(EngineBg)
            .padding(6.dp)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(logs, key = { it.id }) { entry ->
                val tagColor = when (entry.level) {
                    LogLevel.INFO -> EngineBlue
                    LogLevel.RENDER -> StatusSuccess
                    LogLevel.PHYSICS -> Color(0xFFAB47BC)
                    LogLevel.WARNING -> StatusWarning
                    LogLevel.ERROR -> StatusError
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = entry.timestamp,
                        style = MaterialTheme.typography.labelSmall,
                        color = EngineTextMuted
                    )
                    Text(
                        text = "[${entry.tag}]",
                        style = MaterialTheme.typography.labelSmall,
                        color = tagColor
                    )
                    Text(
                        text = entry.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = EngineTextPrimary
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(5.dp))
                .background(EngineSurfaceVariant)
                .border(1.dp, EngineBorder, RoundedCornerShape(5.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(">", style = MaterialTheme.typography.labelMedium, color = EngineBlue)
            Spacer(Modifier.width(6.dp))
            BasicTextField(
                value = cmdInput,
                onValueChange = { cmdInput = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.labelMedium.copy(color = EngineTextPrimary),
                cursorBrush = SolidColor(EngineBlue),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    onExecuteCommand(cmdInput)
                    cmdInput = ""
                }),
                decorationBox = { inner ->
                    if (cmdInput.isEmpty()) {
                        Text(
                            text = "Type command (help, spawn, physics on, save)...",
                            style = MaterialTheme.typography.labelSmall,
                            color = EngineTextMuted
                        )
                    }
                    inner()
                },
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    onExecuteCommand(cmdInput)
                    cmdInput = ""
                },
                modifier = Modifier.size(24.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Run Command",
                    tint = EngineBlue,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun AnimationTimelineTabContent(
    keyframes: List<AnimationKeyframe>,
    timelineSeconds: Float,
    durationSec: Float,
    isPlaying: Boolean,
    onScrub: (Float) -> Unit,
    onAddKeyframe: () -> Unit,
    onTogglePlay: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(EngineBg)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(5.dp),
                color = if (isPlaying) StatusSuccess.copy(alpha = 0.25f) else EngineSurfaceElevated,
                modifier = Modifier.clickable { onTogglePlay() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play Animation",
                        tint = if (isPlaying) StatusSuccess else EngineTextPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (isPlaying) "Pause" else "Play",
                        style = MaterialTheme.typography.labelSmall,
                        color = EngineTextPrimary
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(5.dp),
                color = EngineBlue,
                modifier = Modifier.clickable { onAddKeyframe() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Add, null, tint = EngineTextPrimary, modifier = Modifier.size(14.dp))
                    Text("Keyframe", style = MaterialTheme.typography.labelSmall, color = EngineTextPrimary)
                }
            }

            Spacer(Modifier.weight(1f))
            Text(
                text = String.format(Locale.US, "%.2fs / %.1fs (%d keys)", timelineSeconds, durationSec, keyframes.size),
                style = MaterialTheme.typography.labelSmall,
                color = EngineTextSecondary
            )
        }

        // Scrubbable timeline slider
        Slider(
            value = timelineSeconds.coerceIn(0f, durationSec),
            onValueChange = onScrub,
            valueRange = 0f..durationSec,
            colors = SliderDefaults.colors(
                thumbColor = EngineBlue,
                activeTrackColor = EngineBlue,
                inactiveTrackColor = EngineSurfaceElevated
            ),
            modifier = Modifier.height(28.dp)
        )

        // Keyframe badges row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (keyframes.isEmpty()) {
                Text(
                    text = "Select an object and tap + Keyframe to animate Position/Rotation/Scale.",
                    style = MaterialTheme.typography.labelSmall,
                    color = EngineTextMuted
                )
            } else {
                keyframes.take(6).forEach { kf ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(EngineSurfaceVariant)
                            .border(1.dp, EngineBlue.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                            .clickable { onScrub(kf.timeSec) }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${kf.objectName.take(8)} @ ${String.format(Locale.US, "%.1fs", kf.timeSec)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = EngineTextPrimary
                        )
                    }
                }
            }
        }
    }
}
