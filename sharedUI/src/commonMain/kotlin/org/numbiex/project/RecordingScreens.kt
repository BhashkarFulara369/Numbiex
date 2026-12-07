package org.numbiex.project

import org.numbiex.project.theme.NumbiexTypography

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import org.numbiex.project.theme.NumbiexColors

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import org.numbiex.project.signal.DetectorAlert
import org.numbiex.project.signal.DetectorSettings
import org.numbiex.project.signal.availableTelemetryChannels
import org.numbiex.project.signal.channelValue
import org.numbiex.project.signal.PlotSample
import org.numbiex.project.signal.PipelineComparisonResult
import org.numbiex.project.signal.SessionIntegrity
import org.numbiex.project.signal.SessionReplay
import org.numbiex.project.signal.SensorSample
import org.numbiex.project.signal.ThresholdPipeline
import org.numbiex.project.signal.WorkbenchState
import org.numbiex.project.signal.NumericCsvPreset
import org.numbiex.project.signal.CsvChannelMapping
import org.numbiex.project.signal.NumericCsvPresetEngine
import org.numbiex.project.signal.NumericCsvAutoDetector
import org.numbiex.project.signal.TelemetryChannelValue
import org.numbiex.project.signal.ThresholdComparison
import org.numbiex.project.signal.symbol
import org.numbiex.project.signal.deriveAlerts
import org.numbiex.project.signal.ReadingRecord
import kotlin.math.roundToInt


@Composable
internal fun SerialInspectorDialog(
    rawFrames: List<String>,
    initialPreset: NumericCsvPreset?,
    exampleLines: List<String>,
    onImport: () -> Unit,
    onDismiss: () -> Unit,
    onApply: (NumericCsvPreset, List<String>) -> Unit,
    onExport: (NumericCsvPreset, List<String>) -> Unit,
) {
    var name by remember(initialPreset) { mutableStateOf(initialPreset?.name ?: "My numeric CSV") }
    var delimiter by remember(initialPreset) { mutableStateOf(initialPreset?.delimiter?.toString() ?: ",") }
    var sequenceColumn by remember(initialPreset) { mutableStateOf(initialPreset?.sequenceColumn?.toString() ?: "0") }
    var timeColumn by remember(initialPreset) { mutableStateOf(initialPreset?.deviceTimeMillisColumn?.toString() ?: "1") }
    var channelMappings by remember(initialPreset) {
        mutableStateOf(
            initialPreset?.channels?.joinToString("\n") { "${it.name}|${it.unit}|${it.columnIndex}" }
                ?: "Temperature|°C|2\nHumidity|%|3",
        )
    }
    var examples by remember(initialPreset, exampleLines) { mutableStateOf(exampleLines.joinToString("\n")) }
    var testMessage by remember { mutableStateOf("Paste 3–10 lines, map columns, then select Test preset.") }
    var testedPreset by remember { mutableStateOf<NumericCsvPreset?>(null) }
    var testedLines by remember { mutableStateOf<List<String>>(emptyList()) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().widthIn(max = 760.dp).heightIn(max = 760.dp)
                .clip(RoundedCornerShape(20.dp)).background(Night).verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Serial inspector", color = Ink, fontSize = NumbiexTypography.Title)
            Text("Incoming lines — ${rawFrames.size} retained — history is limited to 100 frames", color = Muted, fontSize = NumbiexTypography.Label)
            SelectionContainer {
                Text(rawFrames.takeLast(10).joinToString("\n").ifEmpty { "No serial lines received yet. Connect a device to inspect its output." }, color = Ink, fontSize = NumbiexTypography.Label)
            }
            OutlinedButton(onClick = {
                val detection = NumericCsvAutoDetector.detect(rawFrames.takeLast(10))
                if (detection == null) {
                    testMessage = "Auto-detect needs 3–10 consistent numeric lines. Keep the device connected and try again."
                    testedPreset = null
                } else {
                    val preset = detection.preset
                    name = preset.name
                    delimiter = if (preset.delimiter == '\t') "tab" else preset.delimiter.toString()
                    sequenceColumn = preset.sequenceColumn?.toString() ?: "none"
                    timeColumn = preset.deviceTimeMillisColumn?.toString() ?: "none"
                    channelMappings = preset.channels.joinToString("\n") { "${it.name}|${it.unit}|${it.columnIndex}" }
                    examples = detection.exampleLines.joinToString("\n")
                    testedPreset = preset
                    testedLines = detection.exampleLines
                    val evaluation = NumericCsvPresetEngine.evaluate(preset, detection.exampleLines)
                    testMessage = "Detected ${if (detection.detectedHeader) "header + " else ""}${preset.delimiter} delimiter — " +
                        "${preset.channels.size} channel(s) — ${evaluation.decodedRows.size} rows ready to apply."
                }
            }, enabled = rawFrames.size >= NumericCsvPresetEngine.MIN_EXAMPLE_LINES) { Text("Auto-detect columns") }
            Divider(color = NumbiexColors.Border)
            Text("Numeric CSV preset", color = Muted, fontSize = NumbiexTypography.TitleSmall)
            OutlinedTextField(name, { name = it.take(80); testedPreset = null }, label = { Text("Preset name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(delimiter, { delimiter = it.take(1); testedPreset = null }, label = { Text("Delimiter: , ; or tab") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(sequenceColumn, { sequenceColumn = it.take(4); testedPreset = null }, label = { Text("Sequence column (0-based, optional)") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(timeColumn, { timeColumn = it.take(4); testedPreset = null }, label = { Text("Device time ms column") }, modifier = Modifier.weight(1f), singleLine = true)
            }
            OutlinedTextField(
                channelMappings,
                { channelMappings = it.take(1200); testedPreset = null },
                label = { Text("Channel mappings: name|unit|zero-based column, one per line") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 6,
            )
            OutlinedTextField(
                examples,
                { examples = it.take(5_500); testedPreset = null },
                label = { Text("3–10 example input lines") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 8,
            )
            Text("CSV support is numeric, unquoted, and line-delimited. Sequence and device time columns are optional; without device time, capture uses host arrival time.", color = Muted, fontSize = NumbiexTypography.Label)
            Text(testMessage, color = if (testedPreset != null) HumidityColor else EventColor, fontSize = NumbiexTypography.Label)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        runCatching {
                            val mappings = channelMappings.lines().filter { it.isNotBlank() }.mapIndexed { index, mapping ->
                                val parts = mapping.split('|')
                                require(parts.size == 3) { "Mapping ${index + 1}: use name|unit|column" }
                                CsvChannelMapping(parts[0].trim(), parts[1].trim(), parts[2].trim().toInt())
                            }
                            val preset = NumericCsvPreset(
                                name = name.trim(),
                                delimiter = when (delimiter) { "tab", "\\t" -> '\t'; else -> delimiter.singleOrNull() ?: error("Choose one delimiter") },
                                sequenceColumn = sequenceColumn.trim().takeIf { it.isNotEmpty() && !it.equals("none", true) }?.toInt(),
                                deviceTimeMillisColumn = timeColumn.trim().takeIf { it.isNotEmpty() && !it.equals("none", true) }?.toInt(),
                                channels = mappings,
                            )
                            val lines = examples.lines().map(String::trim).filter(String::isNotEmpty)
                            val result = NumericCsvPresetEngine.evaluate(preset, lines)
                            if (!result.passed) {
                                val failure = result.failure!!
                                error("Line ${failure.lineIndex}: ${failure.message}")
                            }
                            testedPreset = preset
                            testedLines = lines
                            testMessage = result.decodedRows.mapIndexed { index, row ->
                                "${index + 1}: seq ${row.sequence ?: "host"} — time ${row.deviceTimeMillis ?: "arrival"} ms — " +
                                    row.channels.joinToString { "${it.name}=${it.value}${it.unit}" }
                            }.joinToString("\n")
                        }.onFailure {
                            testedPreset = null
                            testMessage = it.message ?: "Preset test failed"
                        }
                    }, modifier = Modifier.weight(1f)) { Text("Test preset") }
                    OutlinedButton(onClick = onImport, modifier = Modifier.weight(1f)) { Text("Import") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { testedPreset?.let { onExport(it, testedLines) } },
                        enabled = testedPreset != null,
                        modifier = Modifier.weight(1f),
                    ) { Text("Export .nmbxp", fontSize = NumbiexTypography.Label, maxLines = 1, softWrap = false) }
                    OutlinedButton(
                        onClick = { testedPreset?.let { onApply(it, testedLines) } },
                        enabled = testedPreset != null,
                        modifier = Modifier.weight(1f),
                    ) { Text("Apply live") }
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Close", color = Muted) }
        }
    }
}

@Composable
internal fun SourcePanel(
    state: WorkbenchState,
    availablePorts: List<String>,
    selectedPort: String?,
    isConnecting: Boolean,
    selectedBaudRate: Int,
    csvPreset: NumericCsvPreset?,
    onSelectPort: (String) -> Unit,
    onSelectBaudRate: (Int) -> Unit,
    onOpenSerialInspector: () -> Unit,
    onRefreshPorts: () -> Unit,
    onOpenFixture: () -> Unit,
    onImport: () -> Unit,
    onConnect: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var portsMenuExpanded by remember { mutableStateOf(false) }
    var baudMenuExpanded by remember { mutableStateOf(false) }
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(Panel).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Device bench", color = Muted, fontSize = NumbiexTypography.TitleSmall)
        Text(state.connectionMessage, color = if (state.connected) HumidityColor else Muted, fontSize = NumbiexTypography.Label)
        Divider(color = NumbiexColors.Border)
        Button(onClick = onOpenFixture, modifier = Modifier.fillMaxWidth()) { Text("Open generated sample") }
        OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("Import session") }
        Divider(color = NumbiexColors.Border)
        Text("Serial connection", color = Muted, fontSize = NumbiexTypography.TitleSmall)
        Text("USB serial — $selectedBaudRate baud — 8-N-1", color = Ink, fontSize = NumbiexTypography.Label)
        Text(if (csvPreset == null) "Decoder: NMBX1 + CRC" else "Decoder: ${csvPreset.name}", color = Muted, fontSize = NumbiexTypography.Label)
        Box {
            OutlinedButton(onClick = { baudMenuExpanded = true }) { Text("Baud rate: $selectedBaudRate") }
            DropdownMenu(expanded = baudMenuExpanded, onDismissRequest = { baudMenuExpanded = false }) {
                listOf(9_600, 19_200, 38_400, 57_600, 115_200, 230_400).forEach { baud ->
                    DropdownMenuItem(
                        text = { Row(verticalAlignment = Alignment.CenterVertically) { if (selectedBaudRate == baud) CheckIcon(); Text(baud.toString()) } },
                        onClick = { onSelectBaudRate(baud); baudMenuExpanded = false },
                    )
                }
            }
        }
        OutlinedButton(onClick = onOpenSerialInspector, modifier = Modifier.fillMaxWidth()) { Text("Serial inspector — presets") }
        Text("Sampling every 2 seconds", color = Muted, fontSize = NumbiexTypography.Label)
        Text("${availablePorts.size} serial port(s) detected", color = Muted, fontSize = NumbiexTypography.Label)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = onRefreshPorts) { Text("Refresh") }
            Box {
                OutlinedButton(onClick = { portsMenuExpanded = true }, enabled = availablePorts.isNotEmpty()) {
                    Text(selectedPort ?: "Select port")
                }
                DropdownMenu(expanded = portsMenuExpanded, onDismissRequest = { portsMenuExpanded = false }) {
                    availablePorts.forEach { port ->
                        DropdownMenuItem(
                            text = { Row(verticalAlignment = Alignment.CenterVertically) { if (selectedPort == port) CheckIcon(); Text(port) } },
                            onClick = {
                                onSelectPort(port)
                                portsMenuExpanded = false
                            },
                        )
                    }
                }
            }
        }
        if (availablePorts.isEmpty()) {
            Text("No serial ports found. Connect the board, install its USB serial driver, then refresh.", color = Muted, fontSize = NumbiexTypography.Label)
        }
        Text("Close Arduino Serial Monitor before connecting. If opening fails, the selected port may be busy or disconnected.", color = Muted, fontSize = NumbiexTypography.Label)
        Button(onClick = onConnect, enabled = !state.recording && !isConnecting && selectedPort != null, modifier = Modifier.fillMaxWidth()) {
            Text(if (isConnecting) "Opening ${selectedPort ?: "port"}…" else "Connect & record")
        }
        OutlinedButton(onClick = onStop, enabled = state.recording, modifier = Modifier.fillMaxWidth()) { Text("Stop and keep session") }
        Text("Samples recorded: ${state.recordedRecordCount}", color = Muted, fontSize = NumbiexTypography.Label)
        state.warnings.takeLast(2).forEach { Text(it, color = EventColor, fontSize = NumbiexTypography.Label) }
    }
}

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
        PlotCard(state, currentSampleIndex, replay, selectedSampleSequence, Modifier.fillMaxWidth().height(240.dp))
        ReplayControls(replay, currentSampleIndex, isPlaying, speed, onPlayPause, onSeek, onSpeedChange, Modifier.fillMaxWidth(), sonifyEnabled, onSonifyChange, channels, selectedChannelName, onSelectedChannel, sonificationAvailable)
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
            selectedSample?.let { Text("Selected — seq ${it.sampleSequence} — ${it.capturedAtNanos / 1_000_000_000L}s", color = HumidityColor, fontSize = NumbiexTypography.Label) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ReadingValue("Temperature", temperature, TemperatureColor, Modifier.weight(1f))
                ReadingValue("Humidity", humidity, HumidityColor, Modifier.weight(1f))
            }
            ChannelReadings(displayedSample?.channels.orEmpty(), columns = 2)
            Text(
                "${if (state.session?.generatedData == true) "Generated data" else state.sourceLabel} — ${state.session?.let { sessionStatusLabel(state.sessionIntegrity, it.complete, it.integrityHistory) } ?: "Waiting for source"}",
                color = Muted,
                fontSize = NumbiexTypography.Label,
            )
        }
    } else {
        Column(contentModifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            selectedSample?.let { Text("Selected reading — sequence ${it.sampleSequence} — ${it.capturedAtNanos / 1_000_000_000L}s", color = HumidityColor, fontSize = NumbiexTypography.Caption, style = NumbiexTypography.Tabular) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ReadingValue("Temperature", temperature, TemperatureColor, Modifier.weight(1f))
                ReadingValue("Humidity", humidity, HumidityColor, Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (state.session?.generatedData == true) "Generated data" else state.sourceLabel, color = Muted, fontSize = NumbiexTypography.Label)
                    Text(state.session?.let { sessionStatusLabel(state.sessionIntegrity, it.complete, it.integrityHistory) } ?: "Waiting for source", color = Ink, fontSize = NumbiexTypography.Label)
                }
            }
            ChannelReadings(displayedSample?.channels.orEmpty(), columns = 4)
        }
    }
}

@Composable
internal fun ChannelReadings(channels: List<TelemetryChannelValue>, columns: Int) {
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
internal fun ReadingValue(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, color = Muted, fontSize = NumbiexTypography.Caption)
        Text(value, color = color, fontSize = NumbiexTypography.Label, style = NumbiexTypography.Tabular)
    }
}

@Composable
internal fun PlotCard(
    state: WorkbenchState,
    selectedIndex: Int,
    replay: SessionReplay?,
    liveSelectedSequence: Long?,
    modifier: Modifier = Modifier,
    comparisonAlerts: List<Pair<DetectorAlert, Color>> = emptyList(),
    showSessionAlerts: Boolean = true,
    desktopTracks: Boolean = false,
) {
    val selectedSequence = replay?.samples?.getOrNull(selectedIndex)?.sampleSequence ?: liveSelectedSequence
    val animatedPlayhead by animateFloatAsState(
        selectedIndex.toFloat(),
        animationSpec = tween(if (systemPrefersReducedMotion()) 0 else 180),
        label = "replay playhead",
    )
    val replaySamples = replay?.samples
    val windowStart = replaySamples?.let {
        (selectedIndex - 600).coerceIn(0, (it.size - 1_200).coerceAtLeast(0))
    } ?: 0
    val samples: List<PlotSample> = if (replaySamples != null) {
        val end = (windowStart + 1_200).coerceAtMost(replaySamples.size)
        replaySamples.subList(windowStart, end).map {
            PlotSample(it.sampleSequence, it.capturedAtNanos, it.temperatureCelsius, it.humidityPercent, it.channels)
        }
    } else {
        state.plotSamples
    }
    val availableChannels = samples.flatMap { it.channels }.distinctBy { it.name }
    val hasTemperature = samples.any { it.channelValue("Temperature") != null }
    val hasHumidity = samples.any { it.channelValue("Humidity") != null }
    var selectedChannel by remember(state.sessionRevision) {
        mutableStateOf(
            when {
                desktopTracks && hasTemperature && hasHumidity -> null
                hasTemperature -> "Temperature"
                hasHumidity -> "Humidity"
                else -> availableChannels.firstOrNull()?.name ?: "Temperature"
            },
        )
    }
    val temperatureMin = samples.mapNotNull { it.channelValue("Temperature")?.value?.toInt() }.minOrNull() ?: 0
    val temperatureMax = samples.mapNotNull { it.channelValue("Temperature")?.value?.toInt() }.maxOrNull() ?: 0
    val humidityMin = samples.mapNotNull { it.channelValue("Humidity")?.value?.toInt() }.minOrNull() ?: 0
    val humidityMax = samples.mapNotNull { it.channelValue("Humidity")?.value?.toInt() }.maxOrNull() ?: 0
    val yAxisValues = selectedChannel?.let { channel -> samples.mapNotNull { it.channelValue(channel)?.value } }.orEmpty()
    val startNanos = samples.firstOrNull()?.capturedAtNanos ?: 0L
    val durationNanos = (samples.lastOrNull()?.capturedAtNanos ?: startNanos) - startNanos
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Panel).border(1.dp, NumbiexColors.Border, RoundedCornerShape(14.dp)).padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (selectedChannel == null) "Channels" else "${selectedChannel!!.replaceFirstChar { it.uppercase() }} trace", color = Ink, fontSize = NumbiexTypography.TitleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (selectedChannel == null) {
                    Text("Temp $temperatureMin–$temperatureMax °C", color = TemperatureColor, fontSize = NumbiexTypography.Label)
                    Text("Humidity $humidityMin–$humidityMax %", color = HumidityColor, fontSize = NumbiexTypography.Label)
                } else Text(if (selectedChannel == "Temperature") "°C" else if (selectedChannel == "Humidity") "%" else availableChannels.firstOrNull { it.name == selectedChannel }?.unit.orEmpty(), color = FirstPipelineColor, fontSize = NumbiexTypography.Label)
                Text("Alert", color = EventColor, fontSize = NumbiexTypography.Label)
                if (availableChannels.isNotEmpty() || !desktopTracks) {
                    var menuExpanded by remember { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { menuExpanded = true }) { Row(verticalAlignment = Alignment.CenterVertically) { Text("Channel", color = Ink, fontSize = NumbiexTypography.Label); ChevronDownIcon() } }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            if (desktopTracks && hasTemperature && hasHumidity) DropdownMenuItem(text = { Text("Synchronized channels") }, onClick = { selectedChannel = null; menuExpanded = false })
                            if (hasTemperature) DropdownMenuItem(text = { Text("Temperature — °C") }, onClick = { selectedChannel = "Temperature"; menuExpanded = false })
                            if (hasHumidity) DropdownMenuItem(text = { Text("Humidity — %") }, onClick = { selectedChannel = "Humidity"; menuExpanded = false })
                            availableChannels.forEach { channel ->
                                DropdownMenuItem(
                                    text = { Text("${channel.name} (${channel.unit})") },
                                    onClick = { selectedChannel = channel.name; menuExpanded = false },
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Canvas(Modifier.fillMaxSize()) {
                val left = 58.dp.toPx()
                val right = size.width - 8.dp.toPx()
                val top = 10.dp.toPx()
                val bottom = size.height - 22.dp.toPx()
                repeat(5) { line ->
                    val y = top + (bottom - top) * line / 4f
                    drawLine(NumbiexColors.Border.copy(alpha = .9f), Offset(left, y), Offset(right, y), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
                }
                if (samples.size < 2) return@Canvas
                fun point(index: Int, value: Float, min: Float, range: Float, bandTop: Float = top, bandBottom: Float = bottom): Offset {
                    val elapsed = samples[index].capturedAtNanos - startNanos
                    val xFraction = if (durationNanos > 0L) elapsed.toFloat() / durationNanos else index.toFloat() / samples.lastIndex.coerceAtLeast(1)
                    val x = left + (right - left) * xFraction
                    val normalized = if (range == 0f) .5f else (value - min) / range
                    return Offset(x, bandBottom - normalized * (bandBottom - bandTop))
                }
                if (selectedChannel == null) {
                    val tempValues = samples.map { it.channelValue("Temperature")?.value?.toFloat() }
                    val humidValues = samples.map { it.channelValue("Humidity")?.value?.toFloat() }
                    val temperatureValues = tempValues.filterNotNull()
                    val humidityValues = humidValues.filterNotNull()
                    val tempMin = temperatureValues.minOrNull() ?: 0f
                    val tempRange = (temperatureValues.maxOrNull() ?: 1f) - tempMin
                    val humidityMinimum = humidityValues.minOrNull() ?: 0f
                    val humidityRange = (humidityValues.maxOrNull() ?: 1f) - humidityMinimum
                    val divider = (top + bottom) / 2f
                    fun drawSeries(values: List<Float?>, min: Float, range: Float, color: Color, bandTop: Float, bandBottom: Float) {
                        val path = Path()
                        var previousPoint: Offset? = null
                        values.forEachIndexed { index, value ->
                            if (value == null) {
                                previousPoint = null
                            } else {
                                val p = point(index, value, min, range, bandTop, bandBottom)
                                if (previousPoint == null || samples[index].sampleSequence != samples[index - 1].sampleSequence + 1L) path.moveTo(p.x, p.y)
                                else path.lineTo(p.x, p.y)
                                previousPoint = p
                            }
                        }
                        drawPath(path, color, style = Stroke(2.5f))
                    }
                    drawSeries(tempValues, tempMin, tempRange, TemperatureColor, top, divider - 4f)
                    drawSeries(humidValues, humidityMinimum, humidityRange, HumidityColor, divider + 4f, bottom)
                } else {
                    val values = samples.map { sample ->
                        when (selectedChannel) {
                            "Temperature" -> sample.channelValue("Temperature")?.value?.toFloat()
                            "Humidity" -> sample.channelValue("Humidity")?.value?.toFloat()
                            else -> sample.channels.firstOrNull { it.name == selectedChannel }?.value?.toFloat()
                        }
                    }
                    val finiteValues = values.filterNotNull().filter(Float::isFinite)
                    val minimum = finiteValues.minOrNull() ?: 0f
                    val range = ((finiteValues.maxOrNull() ?: 1f) - minimum).takeIf { it != 0f } ?: 1f
                    val segments = mutableListOf<MutableList<Offset>>()
                    var previousValidIndex = -1
                    values.forEachIndexed { index, value ->
                        if (value == null || !value.isFinite()) {
                            previousValidIndex = -1
                        } else {
                            val current = point(index, value, minimum, range)
                            val previousSequence = samples.getOrNull(index - 1)?.sampleSequence
                            val contiguous = previousValidIndex == index - 1 && previousSequence != null && samples[index].sampleSequence == previousSequence + 1L
                            if (!contiguous || segments.isEmpty()) segments.add(mutableListOf())
                            segments.last() += current
                            previousValidIndex = index
                        }
                    }
                    segments.forEach { segment ->
                        if (segment.isNotEmpty()) {
                            val fill = Path().apply {
                                moveTo(segment.first().x, bottom)
                                segment.forEachIndexed { pointIndex, offset ->
                                    if (pointIndex == 0) lineTo(offset.x, offset.y) else lineTo(offset.x, offset.y)
                                }
                                lineTo(segment.last().x, bottom)
                                close()
                            }
                            drawPath(fill, Brush.verticalGradient(listOf(FirstPipelineColor.copy(alpha = .14f), Color.Transparent), top, bottom))
                            val trace = Path().apply {
                                segment.forEachIndexed { pointIndex, offset -> if (pointIndex == 0) moveTo(offset.x, offset.y) else lineTo(offset.x, offset.y) }
                            }
                            drawPath(trace, FirstPipelineColor, style = Stroke(2.5f))
                        }
                    }
                }
                val playheadIndex = (animatedPlayhead - windowStart).roundToInt().coerceIn(0, samples.lastIndex.coerceAtLeast(0))
                if (samples.isNotEmpty()) {
                    val playheadSample = samples[playheadIndex]
                    val value = when (selectedChannel) {
                        "Temperature" -> playheadSample.channelValue("Temperature")?.value
                        "Humidity" -> playheadSample.channelValue("Humidity")?.value
                        null -> playheadSample.channelValue("Temperature")?.value
                        else -> playheadSample.channels.firstOrNull { it.name == selectedChannel }?.value
                    }?.toFloat()
                    val values = samples.mapNotNull { sample ->
                        when (selectedChannel) {
                            "Temperature", null -> sample.channelValue("Temperature")?.value
                            "Humidity" -> sample.channelValue("Humidity")?.value
                            else -> sample.channels.firstOrNull { it.name == selectedChannel }?.value
                        }?.toFloat()
                    }
                    if (value != null && values.isNotEmpty()) {
                        val min = values.minOrNull() ?: value
                        val range = ((values.maxOrNull() ?: value) - min).takeIf { it != 0f } ?: 1f
                        val marker = point(playheadIndex, value, min, range)
                        drawLine(NumbiexColors.Teal.copy(alpha = .5f), Offset(marker.x, top), Offset(marker.x, bottom), 1.dp.toPx())
                        drawCircle(NumbiexColors.Teal, 8.dp.toPx(), marker, style = Stroke(2.dp.toPx()))
                        drawCircle(NumbiexColors.Surface, 3.dp.toPx(), marker)
                    }
                }
                if (showSessionAlerts) state.alerts.forEach { alert ->
                    val plotIndex = samples.indexOfFirst { it.sampleSequence == alert.sampleSequence }
                    if (plotIndex >= 0) {
                        val x = left + (right - left) * (samples[plotIndex].capturedAtNanos - startNanos).toFloat() / durationNanos.coerceAtLeast(1L)
                        drawLine(EventColor, Offset(x, top), Offset(x, bottom), 2f)
                    }
                }
                comparisonAlerts.forEach { (alert, color) ->
                    val plotIndex = alert.sampleIndex - windowStart
                    if (plotIndex in samples.indices && samples[plotIndex].sampleSequence == alert.sampleSequence) {
                        val x = left + (right - left) * (samples[plotIndex].capturedAtNanos - startNanos).toFloat() / durationNanos.coerceAtLeast(1L)
                        drawLine(color, Offset(x, top), Offset(x, bottom), 2f)
                    }
                }
                selectedSequence?.let { sequence ->
                    val plotIndex = samples.indexOfFirst { it.sampleSequence == sequence }
                    if (plotIndex >= 0) {
                        val x = left + (right - left) * (samples[plotIndex].capturedAtNanos - startNanos).toFloat() / durationNanos.coerceAtLeast(1L)
                        drawLine(NumbiexColors.Blue, Offset(x, top), Offset(x, bottom), 1.5f)
                    }
                }
            }
            if (selectedChannel != null && yAxisValues.isNotEmpty()) {
                val low = yAxisValues.minOrNull() ?: 0.0
                val high = yAxisValues.maxOrNull() ?: low
                val mid = (low + high) / 2.0
                val unit = availableChannels.firstOrNull { it.name == selectedChannel }?.unit.orEmpty()
                Column(
                    Modifier.align(Alignment.CenterStart).padding(top = 10.dp, bottom = 22.dp).width(54.dp).fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    listOf(high, mid, low).forEach { value ->
                        Text(
                            "${value.toString().take(6)} $unit",
                            color = Muted,
                            fontSize = NumbiexTypography.Micro,
                            style = NumbiexTypography.Tabular,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            if (selectedChannel == null && hasTemperature && hasHumidity) {
                val temperatureValues = samples.mapNotNull { it.channelValue("Temperature")?.value }
                val humidityValues = samples.mapNotNull { it.channelValue("Humidity")?.value }
                val temperatureUnit = availableChannels.firstOrNull { it.name == "Temperature" }?.unit.orEmpty()
                val humidityUnit = availableChannels.firstOrNull { it.name == "Humidity" }?.unit.orEmpty()
                Column(
                    Modifier.align(Alignment.CenterStart).padding(top = 10.dp, bottom = 22.dp).width(54.dp).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(temperatureValues to temperatureUnit, humidityValues to humidityUnit).forEach { (channelValues, unit) ->
                        val low = channelValues.minOrNull() ?: 0.0
                        val high = channelValues.maxOrNull() ?: low
                        Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.SpaceBetween) {
                            listOf(high, (low + high) / 2.0, low).forEach { value ->
                                Text("${value.toString().take(5)} $unit", color = Muted, fontSize = NumbiexTypography.Micro, style = NumbiexTypography.Tabular, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
            if (samples.isEmpty()) {
                Text("Open a sample recording or connect a signal source", color = Muted, modifier = Modifier.align(Alignment.Center))
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 32.dp, end = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            repeat(5) { tick ->
                val seconds = durationNanos * tick / 4L / 1_000_000_000L
            Text("${seconds}s", color = Muted, fontSize = NumbiexTypography.Label, style = NumbiexTypography.Tabular)
            }
        }
        Text("Elapsed time — recorded intervals", color = Muted, fontSize = NumbiexTypography.Label)
        state.session?.let { session ->
            val eventCount = if (comparisonAlerts.isEmpty()) state.alerts.size else comparisonAlerts.size
            Text("${session.records.count { it is org.numbiex.project.signal.ReadingRecord }} readings — $eventCount event(s)", color = Muted, fontSize = NumbiexTypography.Label)
        }
        val channelName = selectedChannel
        if (channelName != null) {
            val selectedSample = replay?.samples?.getOrNull(selectedIndex)
            if (selectedSample != null) {
                val selectedReading = selectedSample.channelValue(channelName)
                Text("Selected: ${selectedReading?.value ?: "—"} ${selectedReading?.unit.orEmpty()} — sequence ${selectedSample.sampleSequence}", color = Ink, fontSize = NumbiexTypography.Label)
            }
        }
    }
}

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
            TextButton(onClick = { onSpeedChange(if (speed == 1f) 4f else if (speed == 4f) 10f else 1f) }) {
                Text("${speed.toInt()}×", color = Ink)
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (replay == null) "No recording" else "${(currentSampleIndex + 1).coerceAtMost(replay.samples.size)} / ${replay.samples.size}",
                color = Muted,
                fontSize = NumbiexTypography.Label,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { onSonifyChange(!sonifyEnabled) }, enabled = sonificationAvailable) {
                Text(if (!sonificationAvailable) "Sonification muted" else if (sonifyEnabled) "♫ Sonify on" else "♫ Sonify replay", color = if (sonifyEnabled) HumidityColor else Ink, maxLines = 1)
            }
            var channelMenu by remember { mutableStateOf(false) }
            Box {
                TextButton(onClick = { channelMenu = true }, enabled = channels.isNotEmpty() && sonifyEnabled) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Text(selectedChannelName.ifEmpty { "Channel" }, color = Muted, maxLines = 1); ChevronDownIcon() }
                }
                DropdownMenu(expanded = channelMenu, onDismissRequest = { channelMenu = false }) {
                    channels.forEach { channel -> DropdownMenuItem(
                        text = { Text("${channel.name} — ${channel.unit}") },
                        onClick = { onSelectedChannel(channel.name); channelMenu = false },
                    ) }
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                TextButton(onClick = { channelMenu = true }, enabled = selectedChannel != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Text(selectedChannel?.name ?: "No channel", color = HumidityColor); ChevronDownIcon() }
                }
                DropdownMenu(expanded = channelMenu, onDismissRequest = { channelMenu = false }) {
                    channels.forEach { option -> DropdownMenuItem(
                        text = { Text("${option.name} — ${option.unit}") },
                        onClick = { settings = settings.copy(channelName = option.name); channelMenu = false },
                    ) }
                }
            }
            Box {
                TextButton(onClick = { comparisonMenu = true }) { Text(settings.comparison.symbol, color = HumidityColor) }
                DropdownMenu(expanded = comparisonMenu, onDismissRequest = { comparisonMenu = false }) {
                    ThresholdComparison.entries.forEach { option -> DropdownMenuItem(
                        text = { Text(option.symbol) },
                        onClick = { settings = settings.copy(comparison = option); comparisonMenu = false },
                    ) }
                }
            }
            OutlinedTextField(
                value = thresholdText,
                onValueChange = { input ->
                    thresholdText = input
                    input.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { settings = settings.copy(threshold = it) }
                },
                modifier = Modifier.width(84.dp),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                label = { Text("${selectedChannel?.unit.orEmpty()} — ${settings.requiredConsecutiveSamples}×") },
            )
        }
        Spacer(Modifier.height(8.dp))
        if (alerts.isEmpty()) {
            Text(if (state.session == null) "Open the generated sample to inspect its event." else "No threshold events in this session.", color = Muted, fontSize = NumbiexTypography.Label)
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
internal fun EventRow(alert: DetectorAlert, sampleCount: Int, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = NumbiexColors.Well),
    ) {
        Column(Modifier.padding(10.dp)) {
            Text("${alert.channelName} threshold", color = EventColor, fontSize = NumbiexTypography.Label)
            Text("Sample ${alert.sampleIndex + 1} of $sampleCount — ${alert.value} ${alert.unit}", color = Ink, fontSize = NumbiexTypography.Label)
            Text("Sequence ${alert.sampleSequence}", color = Muted, fontSize = NumbiexTypography.Label)
        }
    }
}

internal val FirstPipelineColor = NumbiexColors.Teal
internal val SecondPipelineColor = NumbiexColors.Blue

@Composable
internal fun PipelineLabDialog(
    isDesktop: Boolean,
    state: WorkbenchState,
    replay: SessionReplay,
    result: PipelineComparisonResult,
    selectedSampleIndex: Int,
    selectedSequence: Long?,
    onDismiss: () -> Unit,
    onFirstSettingsChange: (DetectorSettings) -> Unit,
    onSecondSettingsChange: (DetectorSettings) -> Unit,
    onSelectSample: (Int, Long) -> Unit,
) {
    var selectedRule by rememberSaveable { mutableIntStateOf(0) }
    val activeRule = if (selectedRule == 0) result.first else result.second
    val markers = if (isDesktop) {
        result.first.alerts.map { it to FirstPipelineColor } + result.second.alerts.map { it to SecondPipelineColor }
    } else {
        activeRule.alerts.map { it to if (selectedRule == 0) FirstPipelineColor else SecondPipelineColor }
    }
    val visibleSampleResults = if (isDesktop) result.sampleResults else result.sampleResults.filter {
        if (selectedRule == 0) it.firstAlert != null else it.secondAlert != null
    }
    val session = state.session ?: return
    val channels = availableTelemetryChannels(session)

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth()
                .widthIn(max = if (isDesktop) 1_080.dp else 560.dp)
                .heightIn(max = 840.dp)
                .verticalScroll(rememberScrollState())
                .clip(RoundedCornerShape(18.dp))
                .background(Night)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Rule comparison", color = Ink, fontSize = NumbiexTypography.Title)
                    Text("Same ${replay.samples.size} readings — ${session.sourceLabel}", color = Muted, fontSize = NumbiexTypography.Label)
                }
                TextButton(onClick = onDismiss) { Text("Close", color = Ink) }
            }

            if (isDesktop) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PipelineRuleEditor(result.first, FirstPipelineColor, channels, onFirstSettingsChange, Modifier.weight(1f))
                    PipelineRuleEditor(result.second, SecondPipelineColor, channels, onSecondSettingsChange, Modifier.weight(1f))
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selectedRule == 0) Button(onClick = { selectedRule = 0 }, modifier = Modifier.weight(1f)) {
                        Text("${result.first.name} — ${result.first.alerts.size}")
                    } else OutlinedButton(onClick = { selectedRule = 0 }, modifier = Modifier.weight(1f)) {
                        Text("${result.first.name} — ${result.first.alerts.size}")
                    }
                    if (selectedRule == 1) Button(onClick = { selectedRule = 1 }, modifier = Modifier.weight(1f)) {
                        Text("${result.second.name} — ${result.second.alerts.size}")
                    } else OutlinedButton(onClick = { selectedRule = 1 }, modifier = Modifier.weight(1f)) {
                        Text("${result.second.name} — ${result.second.alerts.size}")
                    }
                }
                PipelineRuleEditor(
                    activeRule,
                    if (selectedRule == 0) FirstPipelineColor else SecondPipelineColor,
                    channels,
                    if (selectedRule == 0) onFirstSettingsChange else onSecondSettingsChange,
                    Modifier.fillMaxWidth(),
                )
            }

            PlotCard(
                state = state,
                selectedIndex = selectedSampleIndex,
                replay = replay,
                liveSelectedSequence = selectedSequence,
                modifier = Modifier.fillMaxWidth().height(if (isDesktop) 260.dp else 220.dp),
                comparisonAlerts = markers,
                showSessionAlerts = false,
            )
            Column(Modifier.fillMaxWidth()) {
                Text("Sample ${selectedSampleIndex + 1} — sequence ${replay.samples.getOrNull(selectedSampleIndex)?.sampleSequence ?: "—"}", color = Muted, fontSize = NumbiexTypography.Label, style = NumbiexTypography.Tabular)
                Slider(
                    value = selectedSampleIndex.coerceIn(0, replay.samples.lastIndex.coerceAtLeast(0)).toFloat(),
                    onValueChange = { index -> replay.samples.getOrNull(index.roundToInt())?.let { onSelectSample(index.roundToInt(), it.sampleSequence) } },
                    valueRange = 0f..replay.samples.lastIndex.coerceAtLeast(1).toFloat(),
                    enabled = replay.samples.size > 1,
                )
            }

            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    Text("Signal episodes", color = Ink, fontSize = NumbiexTypography.Label)
                }
                itemsIndexed(result.episodes) { _, episode ->
                    val line = when {
                        episode.firstCaught && episode.secondCaught -> {
                            val firstAt = episode.firstAlerts.joinToString { "${it.sampleIndex + 1}" }
                            val secondAt = episode.secondAlerts.joinToString { "${it.sampleIndex + 1}" }
                            "Both caught this run — ${result.first.name} at sample $firstAt, ${result.second.name} at sample $secondAt"
                        }
                        episode.firstCaught -> "Only ${result.first.name} caught this run — sample ${episode.firstAlerts.joinToString { "${it.sampleIndex + 1}" }}"
                        episode.secondCaught -> "Only ${result.second.name} caught this run — sample ${episode.secondAlerts.joinToString { "${it.sampleIndex + 1}" }}"
                        else -> "Neither rule fired in this run"
                    }
                    Text(
                        "Samples ${episode.firstSampleIndex + 1}–${episode.lastSampleIndex + 1}: $line",
                        color = if (episode.firstCaught && episode.secondCaught) Ink else Muted,
                        fontSize = NumbiexTypography.Label,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Panel).padding(9.dp),
                    )
                }
                item {
                    Text("Trigger samples (index starts at zero)", color = Ink, fontSize = NumbiexTypography.Label)
                }
                itemsIndexed(visibleSampleResults) { _, sampleResult ->
                    ComparisonResultRow(
                        sampleResult.sampleIndex,
                        sampleResult.sample,
                        sampleResult.firstAlert,
                        sampleResult.secondAlert,
                        result.first,
                        result.second,
                        replay.samples.size,
                        onClick = { onSelectSample(sampleResult.sampleIndex, sampleResult.sample.sampleSequence) },
                    )
                }
                if (visibleSampleResults.isEmpty()) {
                    item { Text("Neither rule produced a trigger for this recording.", color = Muted, fontSize = NumbiexTypography.Label) }
                }
            }
        }
    }
}

@Composable
internal fun PipelineRuleEditor(
    rule: ThresholdPipeline,
    color: Color,
    channels: List<TelemetryChannelValue>,
    onChange: (DetectorSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    var channelMenuExpanded by remember(rule.settings.channelName) { mutableStateOf(false) }
    var comparisonMenuExpanded by remember(rule.settings.comparison) { mutableStateOf(false) }
    var thresholdText by remember(rule.name) { mutableStateOf(rule.settings.threshold.toString()) }
    LaunchedEffect(rule.settings.threshold) { thresholdText = rule.settings.threshold.toString() }
    val channel = channels.firstOrNull { it.name == rule.settings.channelName } ?: channels.first()
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(Panel).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(rule.name, color = color, fontSize = NumbiexTypography.Caption)
        Box {
            TextButton(onClick = { channelMenuExpanded = true }) { Row(verticalAlignment = Alignment.CenterVertically) { Text("${channel.name} — ${channel.unit}", color = color); ChevronDownIcon(color) } }
            DropdownMenu(expanded = channelMenuExpanded, onDismissRequest = { channelMenuExpanded = false }) {
                channels.forEach { option ->
                    DropdownMenuItem(
                        text = { Text("${option.name} — ${option.unit}") },
                        onClick = {
                            onChange(rule.settings.copy(channelName = option.name))
                            channelMenuExpanded = false
                        },
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Threshold", color = Muted, fontSize = NumbiexTypography.Label, modifier = Modifier.weight(1f))
            TextButton(onClick = { onChange(rule.settings.copy(threshold = rule.settings.threshold - 1.0)) }) { Text("−", color = color) }
            Box {
                TextButton(onClick = { comparisonMenuExpanded = true }) { Text(rule.settings.comparison.symbol, color = color) }
                DropdownMenu(expanded = comparisonMenuExpanded, onDismissRequest = { comparisonMenuExpanded = false }) {
                    ThresholdComparison.entries.forEach { comparison -> DropdownMenuItem(
                        text = { Text(comparison.symbol) },
                        onClick = { onChange(rule.settings.copy(comparison = comparison)); comparisonMenuExpanded = false },
                    ) }
                }
            }
            OutlinedTextField(
                value = thresholdText,
                onValueChange = { input ->
                    thresholdText = input
                    input.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { onChange(rule.settings.copy(threshold = it)) }
                },
                modifier = Modifier.width(92.dp),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                label = { Text(channel.unit) },
            )
            TextButton(onClick = { onChange(rule.settings.copy(threshold = rule.settings.threshold + 1.0)) }) { Text("+", color = color) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Consecutive", color = Muted, fontSize = NumbiexTypography.Label, modifier = Modifier.weight(1f))
            TextButton(onClick = { onChange(rule.settings.copy(requiredConsecutiveSamples = (rule.settings.requiredConsecutiveSamples - 1).coerceAtLeast(1))) }) { Text("−", color = color) }
            Text("${rule.settings.requiredConsecutiveSamples} readings", color = Ink, fontSize = NumbiexTypography.Label)
            TextButton(onClick = { onChange(rule.settings.copy(requiredConsecutiveSamples = (rule.settings.requiredConsecutiveSamples + 1).coerceAtMost(100))) }) { Text("+", color = color) }
        }
    }
}

@Composable
internal fun ComparisonResultRow(
    sampleIndex: Int,
    sample: SensorSample,
    firstAlert: DetectorAlert?,
    secondAlert: DetectorAlert?,
    first: ThresholdPipeline,
    second: ThresholdPipeline,
    sampleCount: Int,
    onClick: () -> Unit,
) {
    val relation = when {
        firstAlert != null && secondAlert != null -> "Both rules fired on this sample"
        firstAlert != null -> "Only ${first.name} fired on this sample"
        else -> "Only ${second.name} fired on this sample"
    }
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = NumbiexColors.Well)) {
        Column(Modifier.padding(9.dp)) {
            Text(relation, color = if (firstAlert != null && secondAlert != null) HumidityColor else EventColor, fontSize = NumbiexTypography.Label)
            val reading = sample.channelValue(first.settings.channelName)
            Text("Index $sampleIndex — sequence ${sample.sampleSequence} — ${reading?.value ?: "—"} ${reading?.unit.orEmpty()} — ${(sample.capturedAtNanos / 1_000_000L)} ms", color = Ink, fontSize = NumbiexTypography.Label)
            Text(
                "${first.name}: ${first.settings.comparison.symbol}${first.settings.threshold} ${reading?.unit.orEmpty()} ×${first.settings.requiredConsecutiveSamples} — ${if (firstAlert != null) "fires" else "—"}   |   ${second.name}: ${second.settings.comparison.symbol}${second.settings.threshold} ${reading?.unit.orEmpty()} ×${second.settings.requiredConsecutiveSamples} — ${if (secondAlert != null) "fires" else "—"}   |   ${sampleIndex + 1}/$sampleCount",
                color = Muted,
                fontSize = NumbiexTypography.Label,
            )
        }
    }
}

internal fun sessionStatusLabel(integrity: SessionIntegrity?, complete: Boolean, history: List<String>): String = when {
    integrity == SessionIntegrity.CORRUPTED -> "Corrupt — readable prefix"
    integrity == SessionIntegrity.RECOVERED && history.any { it.contains("re-exported from a corrupted", ignoreCase = true) } -> "Recovered export — source was corrupted"
    integrity == SessionIntegrity.RECOVERED && history.any { it.contains("re-exported from an incomplete", ignoreCase = true) } -> "Recovered export — source was incomplete"
    integrity == SessionIntegrity.VERIFIED -> "Verified session"
    integrity == SessionIntegrity.RECOVERED -> "Recovered — incomplete"
    !complete -> "Recovered — incomplete"
    else -> "Session ready"
}

@Composable
internal fun LogoLoopDialog(onDismiss: () -> Unit) {
    val timeline = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            timeline.snapTo(0f)
            timeline.animateTo(LogoRevealSeconds, tween((LogoRevealSeconds * 1000).toInt(), easing = LinearEasing))
            delay(LogoLoopPauseMillis)
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.Black).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Logo study", color = Muted, fontSize = NumbiexTypography.Label)
                TextButton(onClick = onDismiss) { Text("Close", color = Ink) }
            }
            NumbiexLogo(Modifier.fillMaxWidth(), timeline.value)
        }
    }
}

