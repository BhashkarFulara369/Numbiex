package org.numbiex.project

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.numbiex.project.signal.DetectorAlert
import org.numbiex.project.signal.DetectorSettings
import org.numbiex.project.signal.SessionReplay
import org.numbiex.project.signal.TelemetryChannelValue
import org.numbiex.project.signal.ThresholdComparison
import org.numbiex.project.signal.WorkbenchState
import org.numbiex.project.signal.availableTelemetryChannels
import org.numbiex.project.signal.deriveAlerts
import org.numbiex.project.signal.symbol
import org.numbiex.project.theme.NumbiexColors
import org.numbiex.project.theme.NumbiexTypography
import kotlin.math.roundToInt

@Composable
internal fun ReplayControls(
    replay: SessionReplay?,
    currentSampleIndex: Int,
    isPlaying: Boolean,
    speed: Float,
    onPlayPause: () -> Unit,
    onSeek: (Int) -> Unit,
    onSpeedChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    sonifyEnabled: Boolean = false,
    onSonifyChange: (Boolean) -> Unit = {},
    channels: List<TelemetryChannelValue> = emptyList(),
    selectedChannelName: String = channels.firstOrNull()?.name.orEmpty(),
    onSelectedChannel: (String) -> Unit = {},
    sonificationAvailable: Boolean = true,
) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Panel).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPlayPause, enabled = replay?.samples?.isNotEmpty() == true) { Text(if (isPlaying) "Pause" else "Play") }
            TextButton(onClick = {
                onSpeedChange(
                    if (speed == 1f) {
                        4f
                    } else if (speed == 4f) {
                        10f
                    } else {
                        1f
                    },
                )
            }) {
                Text("${speed.toInt()}×", color = Ink)
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (replay ==
                    null
                ) {
                    "No recording"
                } else {
                    "${(currentSampleIndex + 1).coerceAtMost(replay.samples.size)} / ${replay.samples.size}"
                },
                color = Muted,
                fontSize = NumbiexTypography.Label,
                maxLines = 1,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { onSonifyChange(!sonifyEnabled) }, enabled = sonificationAvailable) {
                Text(
                    if (!sonificationAvailable) {
                        "Sonification muted"
                    } else if (sonifyEnabled) {
                        "♫ Sonify on"
                    } else {
                        "♫ Sonify replay"
                    },
                    color = if (sonifyEnabled) HumidityColor else Ink,
                    maxLines = 1,
                )
            }
            var channelMenu by remember { mutableStateOf(false) }
            Box {
                TextButton(onClick = { channelMenu = true }, enabled = channels.isNotEmpty() && sonifyEnabled) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            selectedChannelName.ifEmpty {
                                "Channel"
                            },
                            color = Muted,
                            modifier = Modifier.widthIn(max = 120.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        ChevronDownIcon()
                    }
                }
                DropdownMenu(expanded = channelMenu, onDismissRequest = { channelMenu = false }) {
                    channels.forEach { channel ->
                        DropdownMenuItem(
                            text = { Text("${channel.name} — ${channel.unit}") },
                            onClick = {
                                onSelectedChannel(channel.name)
                                channelMenu = false
                            },
                        )
                    }
                }
            }
        }
        val lastIndex = (replay?.samples?.lastIndex ?: 0).coerceAtLeast(1)
        Slider(
            value = currentSampleIndex.toFloat().coerceIn(0f, lastIndex.toFloat()),
            onValueChange = { onSeek(it.roundToInt().coerceAtMost(replay?.samples?.lastIndex ?: 0)) },
            valueRange = 0f..lastIndex.toFloat(),
            enabled = (replay?.samples?.size ?: 0) > 1,
        )
    }
}

@Composable
internal fun EventPanel(
    state: WorkbenchState,
    replay: SessionReplay?,
    onSelect: (DetectorAlert) -> Unit,
    modifier: Modifier = Modifier,
) {
    val session = state.session
    var settings by remember(state.sessionRevision) { mutableStateOf(session?.detectorSettings ?: DetectorSettings()) }
    val channels = session?.let(::availableTelemetryChannels).orEmpty()
    val selectedChannel = channels.firstOrNull { it.name == settings.channelName } ?: channels.firstOrNull()
    var channelMenu by remember { mutableStateOf(false) }
    var comparisonMenu by remember { mutableStateOf(false) }
    var thresholdText by remember(state.sessionRevision) { mutableStateOf(settings.threshold.toString()) }
    LaunchedEffect(settings.threshold) { thresholdText = settings.threshold.toString() }
    val alerts = remember(session, settings) { session?.copy(detectorSettings = settings)?.let(::deriveAlerts).orEmpty() }
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Panel).padding(12.dp)) {
        Text("Events", color = Ink, fontSize = NumbiexTypography.TitleSmall)
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TextButton(onClick = { channelMenu = true }, enabled = selectedChannel != null, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                selectedChannel?.name ?: "No channel",
                                color = HumidityColor,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            ChevronDownIcon()
                        }
                    }
                    DropdownMenu(expanded = channelMenu, onDismissRequest = { channelMenu = false }) {
                        channels.forEach { option ->
                            DropdownMenuItem(
                                text = { Text("${option.name} — ${option.unit}") },
                                onClick = {
                                    settings = settings.copy(channelName = option.name)
                                    channelMenu = false
                                },
                            )
                        }
                    }
                }
                Box {
                    TextButton(onClick = { comparisonMenu = true }) { Text(settings.comparison.symbol, color = HumidityColor) }
                    DropdownMenu(expanded = comparisonMenu, onDismissRequest = { comparisonMenu = false }) {
                        ThresholdComparison.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.symbol) },
                                onClick = {
                                    settings = settings.copy(comparison = option)
                                    comparisonMenu = false
                                },
                            )
                        }
                    }
                }
            }
            OutlinedTextField(
                value = thresholdText,
                onValueChange = { input ->
                    thresholdText = input
                    input.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { settings = settings.copy(threshold = it) }
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                label = { Text("${selectedChannel?.unit.orEmpty()} — ${settings.requiredConsecutiveSamples}×") },
            )
        }
        Spacer(Modifier.height(8.dp))
        if (alerts.isEmpty()) {
            Text(
                if (state.session ==
                    null
                ) {
                    "Open the generated sample to inspect its event."
                } else {
                    "No threshold events in this session."
                },
                color = Muted,
                fontSize = NumbiexTypography.Label,
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(alerts) { alert ->
                    EventRow(alert, replay?.samples?.size ?: 0) { onSelect(alert) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        state.warnings.takeLast(3).forEach { Text(it, color = EventColor, fontSize = NumbiexTypography.Label) }
    }
}

@Composable
internal fun EventRow(
    alert: DetectorAlert,
    sampleCount: Int,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = NumbiexColors.Well),
    ) {
        Column(Modifier.padding(10.dp)) {
            Text("${alert.channelName} threshold", color = EventColor, fontSize = NumbiexTypography.Label)
            Text(
                "Sample ${alert.sampleIndex + 1} of $sampleCount — ${alert.value} ${alert.unit}",
                color = Ink,
                fontSize = NumbiexTypography.Label,
            )
            Text("Sequence ${alert.sampleSequence}", color = Muted, fontSize = NumbiexTypography.Label)
        }
    }
}
