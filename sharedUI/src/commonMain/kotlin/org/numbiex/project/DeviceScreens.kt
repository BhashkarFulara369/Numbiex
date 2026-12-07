package org.numbiex.project

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import org.numbiex.project.signal.CsvChannelMapping
import org.numbiex.project.signal.DetectorAlert
import org.numbiex.project.signal.DetectorSettings
import org.numbiex.project.signal.NumericCsvAutoDetector
import org.numbiex.project.signal.NumericCsvPreset
import org.numbiex.project.signal.NumericCsvPresetEngine
import org.numbiex.project.signal.PipelineComparisonResult
import org.numbiex.project.signal.PlotSample
import org.numbiex.project.signal.ReadingRecord
import org.numbiex.project.signal.SensorSample
import org.numbiex.project.signal.SessionIntegrity
import org.numbiex.project.signal.SessionReplay
import org.numbiex.project.signal.TelemetryChannelValue
import org.numbiex.project.signal.ThresholdComparison
import org.numbiex.project.signal.ThresholdPipeline
import org.numbiex.project.signal.WorkbenchState
import org.numbiex.project.signal.availableTelemetryChannels
import org.numbiex.project.signal.channelValue
import org.numbiex.project.signal.deriveAlerts
import org.numbiex.project.signal.symbol
import org.numbiex.project.theme.NumbiexColors
import org.numbiex.project.theme.NumbiexTypography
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
            Modifier
                .fillMaxWidth()
                .widthIn(max = 760.dp)
                .heightIn(max = 760.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Night)
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Serial inspector", color = Ink, fontSize = NumbiexTypography.Title)
            Text(
                "Incoming lines — ${rawFrames.size} retained — history is limited to 100 frames",
                color = Muted,
                fontSize = NumbiexTypography.Label,
            )
            SelectionContainer {
                Text(
                    rawFrames.takeLast(10).joinToString("\n").ifEmpty {
                        "No serial lines received yet. Connect a device to inspect its output."
                    },
                    color = Ink,
                    fontSize = NumbiexTypography.Label,
                )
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
            HorizontalDivider(color = NumbiexColors.Border)
            Text("Numeric CSV preset", color = Muted, fontSize = NumbiexTypography.TitleSmall)
            OutlinedTextField(name, {
                name = it.take(80)
                testedPreset = null
            }, label = { Text("Preset name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(delimiter, {
                    delimiter = it.take(1)
                    testedPreset = null
                }, label = { Text("Delimiter: , ; or tab") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(sequenceColumn, {
                    sequenceColumn = it.take(4)
                    testedPreset = null
                }, label = { Text("Sequence column (0-based, optional)") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(timeColumn, {
                    timeColumn = it.take(4)
                    testedPreset = null
                }, label = { Text("Device time ms column") }, modifier = Modifier.weight(1f), singleLine = true)
            }
            OutlinedTextField(
                channelMappings,
                {
                    channelMappings = it.take(1200)
                    testedPreset = null
                },
                label = { Text("Channel mappings: name|unit|zero-based column, one per line") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 6,
            )
            OutlinedTextField(
                examples,
                {
                    examples = it.take(5_500)
                    testedPreset = null
                },
                label = { Text("3–10 example input lines") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 8,
            )
            Text(
                "CSV support is numeric, unquoted, and line-delimited. Sequence and device time columns are optional; without device time, capture uses host arrival time.",
                color = Muted,
                fontSize = NumbiexTypography.Label,
            )
            Text(testMessage, color = if (testedPreset != null) HumidityColor else EventColor, fontSize = NumbiexTypography.Label)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        runCatching {
                            val mappings =
                                channelMappings.lines().filter { it.isNotBlank() }.mapIndexed { index, mapping ->
                                    val parts = mapping.split('|')
                                    require(parts.size == 3) { "Mapping ${index + 1}: use name|unit|column" }
                                    CsvChannelMapping(parts[0].trim(), parts[1].trim(), parts[2].trim().toInt())
                                }
                            val preset =
                                NumericCsvPreset(
                                    name = name.trim(),
                                    delimiter =
                                        when (delimiter) {
                                            "tab", "\\t" -> {
                                                '\t'
                                            }

                                            else -> {
                                                delimiter.singleOrNull()
                                                    ?: error("Choose one delimiter")
                                            }
                                        },
                                    sequenceColumn = sequenceColumn.trim().takeIf { it.isNotEmpty() && !it.equals("none", true) }?.toInt(),
                                    deviceTimeMillisColumn =
                                        timeColumn
                                            .trim()
                                            .takeIf {
                                                it.isNotEmpty() &&
                                                    !it.equals(
                                                        "none",
                                                        true,
                                                    )
                                            }?.toInt(),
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
                            testMessage =
                                result.decodedRows
                                    .mapIndexed { index, row ->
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
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Panel)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Device bench", color = Muted, fontSize = NumbiexTypography.TitleSmall)
        Text(state.connectionMessage, color = if (state.connected) HumidityColor else Muted, fontSize = NumbiexTypography.Label)
        HorizontalDivider(color = NumbiexColors.Border)
        Button(onClick = onOpenFixture, modifier = Modifier.fillMaxWidth()) { Text("Open generated sample") }
        OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("Import session") }
        HorizontalDivider(color = NumbiexColors.Border)
        Text("Serial connection", color = Muted, fontSize = NumbiexTypography.TitleSmall)
        Text("USB serial — $selectedBaudRate baud — 8-N-1", color = Ink, fontSize = NumbiexTypography.Label)
        Text(
            if (csvPreset ==
                null
            ) {
                "Decoder: NMBX1 + CRC"
            } else {
                "Decoder: ${csvPreset.name}"
            },
            color = Muted,
            fontSize = NumbiexTypography.Label,
        )
        Box {
            OutlinedButton(onClick = { baudMenuExpanded = true }) { Text("Baud rate: $selectedBaudRate") }
            DropdownMenu(expanded = baudMenuExpanded, onDismissRequest = { baudMenuExpanded = false }) {
                listOf(9_600, 19_200, 38_400, 57_600, 115_200, 230_400).forEach { baud ->
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (selectedBaudRate ==
                                    baud
                                ) {
                                    CheckIcon()
                                }
                                ; Text(baud.toString())
                            }
                        },
                        onClick = {
                            onSelectBaudRate(baud)
                            baudMenuExpanded = false
                        },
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
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (selectedPort ==
                                        port
                                    ) {
                                        CheckIcon()
                                    }
                                    ; Text(port)
                                }
                            },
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
            Text(
                "No serial ports found. Connect the board, install its USB serial driver, then refresh.",
                color = Muted,
                fontSize = NumbiexTypography.Label,
            )
        }
        Text(
            "Close Arduino Serial Monitor before connecting. If opening fails, the selected port may be busy or disconnected.",
            color = Muted,
            fontSize = NumbiexTypography.Label,
        )
        Button(
            onClick = onConnect,
            enabled = !state.recording && !isConnecting && selectedPort != null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (isConnecting) "Opening ${selectedPort ?: "port"}…" else "Connect & record")
        }
        OutlinedButton(onClick = onStop, enabled = state.recording, modifier = Modifier.fillMaxWidth()) { Text("Stop and keep session") }
        Text("Samples recorded: ${state.recordedRecordCount}", color = Muted, fontSize = NumbiexTypography.Label)
        state.warnings.takeLast(2).forEach { Text(it, color = EventColor, fontSize = NumbiexTypography.Label) }
    }
}
