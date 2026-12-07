package org.numbiex.project

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.numbiex.project.signal.DetectorAlert
import org.numbiex.project.signal.SensorSample
import org.numbiex.project.signal.SessionIntegrity
import org.numbiex.project.signal.SessionReplay
import org.numbiex.project.signal.TelemetryChannelValue
import org.numbiex.project.signal.WorkbenchState
import org.numbiex.project.signal.channelValue
import org.numbiex.project.theme.NumbiexTypography

@Composable
internal fun MobileWorkbench(
    state: WorkbenchState,
    replay: SessionReplay?,
    currentSampleIndex: Int,
    selectedSampleSequence: Long?,
    isPlaying: Boolean,
    speed: Float,
    onOpenFixture: () -> Unit,
    onImport: () -> Unit,
    onPlayPause: () -> Unit,
    onSeek: (Int) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onSelectEvent: (DetectorAlert) -> Unit,
    sonifyEnabled: Boolean = false,
    onSonifyChange: (Boolean) -> Unit = {},
    channels: List<TelemetryChannelValue> = emptyList(),
    selectedChannelName: String = channels.firstOrNull()?.name.orEmpty(),
    onSelectedChannel: (String) -> Unit = {},
    sonificationAvailable: Boolean = true,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onOpenFixture, modifier = Modifier.weight(1f)) { Text("Open sample") }
            OutlinedButton(onClick = onImport) { Text("Import") }
        }
        ReadingsCard(state, Modifier.fillMaxWidth(), compact = true, selectedSample = replay?.samples?.getOrNull(currentSampleIndex))
        PlotCard(state, currentSampleIndex, replay, selectedSampleSequence, Modifier.fillMaxWidth().height(320.dp))
        ReplayControls(
            replay,
            currentSampleIndex,
            isPlaying,
            speed,
            onPlayPause,
            onSeek,
            onSpeedChange,
            Modifier.fillMaxWidth(),
            sonifyEnabled,
            onSonifyChange,
            channels,
            selectedChannelName,
            onSelectedChannel,
            sonificationAvailable,
        )
        EventPanel(state, replay, onSelectEvent, Modifier.fillMaxWidth().heightIn(min = 130.dp, max = 300.dp))
    }
}

@Composable
internal fun ReadingsCard(
    state: WorkbenchState,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    selectedSample: SensorSample? = null,
) {
    val contentModifier = modifier.clip(RoundedCornerShape(14.dp)).background(Panel).padding(horizontal = 16.dp, vertical = 12.dp)
    val displayedSample = selectedSample ?: state.latestSample
    val temperature = displayedSample?.channelValue("Temperature")?.let { "${it.value} ${it.unit}" } ?: "— °C"
    val humidity = displayedSample?.channelValue("Humidity")?.let { "${it.value} ${it.unit}" } ?: "— %"
    if (compact) {
        Column(contentModifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            selectedSample?.let {
                Text(
                    "Selected — seq ${it.sampleSequence} — ${it.capturedAtNanos / 1_000_000_000L}s",
                    color = HumidityColor,
                    fontSize = NumbiexTypography.Label,
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ReadingValue("Temperature", temperature, TemperatureColor, Modifier.weight(1f))
                ReadingValue("Humidity", humidity, HumidityColor, Modifier.weight(1f))
            }
            ChannelReadings(displayedSample?.channels.orEmpty(), columns = 2)
            Text(
                "${if (state.session?.generatedData == true) "Generated data" else state.sourceLabel} — ${state.session?.let {
                    sessionStatusLabel(
                        state.sessionIntegrity,
                        it.complete,
                        it.integrityHistory,
                    )
                } ?: "Waiting for source"}",
                color = Muted,
                fontSize = NumbiexTypography.Label,
            )
        }
    } else {
        Column(contentModifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            selectedSample?.let {
                Text(
                    "Selected reading — sequence ${it.sampleSequence} — ${it.capturedAtNanos / 1_000_000_000L}s",
                    color = HumidityColor,
                    fontSize = NumbiexTypography.Caption,
                    style = NumbiexTypography.Tabular,
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ReadingValue("Temperature", temperature, TemperatureColor, Modifier.weight(1f))
                ReadingValue("Humidity", humidity, HumidityColor, Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        if (state.session?.generatedData ==
                            true
                        ) {
                            "Generated data"
                        } else {
                            state.sourceLabel
                        },
                        color = Muted,
                        fontSize = NumbiexTypography.Label,
                    )
                    Text(
                        state.session?.let { sessionStatusLabel(state.sessionIntegrity, it.complete, it.integrityHistory) }
                            ?: "Waiting for source",
                        color = Ink,
                        fontSize = NumbiexTypography.Label,
                    )
                }
            }
            ChannelReadings(displayedSample?.channels.orEmpty(), columns = 4)
        }
    }
}

@Composable
internal fun ChannelReadings(
    channels: List<TelemetryChannelValue>,
    columns: Int,
) {
    channels.chunked(columns).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { channel ->
                ReadingValue(channel.name, "${channel.value}${channel.unit}", Ink, Modifier.weight(1f))
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
internal fun ReadingValue(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(label, color = Muted, fontSize = NumbiexTypography.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            value,
            color = color,
            fontSize = NumbiexTypography.Label,
            style = NumbiexTypography.Tabular,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun sessionStatusLabel(
    integrity: SessionIntegrity?,
    complete: Boolean,
    history: List<String>,
): String =
    when {
        integrity == SessionIntegrity.CORRUPTED -> "Corrupt — readable prefix"

        integrity == SessionIntegrity.RECOVERED &&
            history.any {
                it.contains("re-exported from a corrupted", ignoreCase = true)
            }
        -> "Recovered export — source was corrupted"

        integrity == SessionIntegrity.RECOVERED &&
            history.any {
                it.contains("re-exported from an incomplete", ignoreCase = true)
            }
        -> "Recovered export — source was incomplete"

        integrity == SessionIntegrity.VERIFIED -> "Verified session"

        integrity == SessionIntegrity.RECOVERED -> "Recovered — incomplete"

        !complete -> "Recovered — incomplete"

        else -> "Session ready"
    }
