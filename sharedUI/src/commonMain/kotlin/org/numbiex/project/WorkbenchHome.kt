package org.numbiex.project

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.numbiex.project.signal.NumericCsvPreset
import org.numbiex.project.signal.SimulatedSignalSource
import org.numbiex.project.signal.WorkbenchState
import org.numbiex.project.theme.NumbiexColors
import org.numbiex.project.theme.NumbiexTypography

@Composable
internal fun HomeLanding(
    state: WorkbenchState,
    experimentCount: Int,
    isDesktop: Boolean,
    onTrySample: () -> Unit,
    onTryBatterySample: () -> Unit,
    onTryHydroponicSample: () -> Unit,
    onConnect: () -> Unit,
    onOpenRecording: () -> Unit,
    onShowRecent: () -> Unit,
    onPreparedExperiment: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Find what changed in your signal.", color = Ink, fontSize = NumbiexTypography.Headline, fontWeight = FontWeight.Light)
        Text(
            "Open a recording, inspect its evidence, and compare the rules behind each alert.",
            color = Muted,
            fontSize = NumbiexTypography.Label,
        )
        val hasSession = state.session != null
        HomeActionCard(
            title = if (hasSession) "Resume analysis" else "Try a sample recording",
            detail =
                if (hasSession) {
                    "Continue with ${state.session?.sourceLabel ?: "your latest recording"}."
                } else {
                    "Start with generated readings and jump straight to the 33 °C alert. No device or account needed."
                },
            action = if (hasSession) "Resume recording" else "Open sample alert",
            modifier = Modifier.fillMaxWidth(),
            featured = true,
        ) { if (hasSession) onShowRecent() else onTrySample() }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val row = maxWidth > 780.dp
            val cards = @Composable {
                if (isDesktop) {
                    HomeActionCard(
                        "Connect a serial device",
                        "Select an available port and inspect incoming lines.",
                        "Open devices",
                    ) {
                        onConnect()
                    }
                }
                HomeActionCard(
                    "Open a recording",
                    "Import a saved .nmbx file and replay it offline.",
                    "Import recording",
                ) { onOpenRecording() }
            }
            if (row) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (isDesktop) {
                        HomeActionCard(
                            "Connect a serial device",
                            "Select a port and inspect incoming lines.",
                            "Open devices",
                            Modifier.weight(1f),
                        ) {
                            onConnect()
                        }
                    }
                    HomeActionCard(
                        "Open a recording",
                        "Import a saved .nmbx file and replay it offline.",
                        "Import recording",
                        Modifier.weight(1f),
                    ) {
                        onOpenRecording()
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { cards() }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(14.dp)) {
                if (maxWidth < 420.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Experiments", color = Ink, fontWeight = FontWeight.Medium)
                        Text("$experimentCount saved — compare runs and share evidence", color = Muted, fontSize = NumbiexTypography.Label)
                        OutlinedButton(onClick = onPreparedExperiment, modifier = Modifier.fillMaxWidth()) { Text("Open paired sample") }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Experiments", color = Ink, fontWeight = FontWeight.Medium)
                            Text(
                                "$experimentCount saved — compare runs and share evidence",
                                color = Muted,
                                fontSize = NumbiexTypography.Label,
                            )
                        }
                        OutlinedButton(onClick = onPreparedExperiment) { Text("Open paired sample") }
                    }
                }
            }
        }
        Text("Explore sample recordings", color = Muted, fontSize = NumbiexTypography.Label)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cards = @Composable {
                HomeActionCard(
                    "LiPo voltage sag",
                    "A battery drops under load, with a short data dropout in the trace.",
                    "Open battery sample",
                ) {
                    onTryBatterySample()
                }
                HomeActionCard(
                    "Hydroponic pump cycle",
                    "Compare soil moisture, pump current, and reservoir level.",
                    "Open hydroponic sample",
                ) {
                    onTryHydroponicSample()
                }
            }
            if (maxWidth > 780.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    HomeActionCard(
                        "LiPo voltage sag",
                        "A battery drops under load, with a short data dropout in the trace.",
                        "Open battery sample",
                        Modifier.weight(1f),
                    ) {
                        onTryBatterySample()
                    }
                    HomeActionCard(
                        "Hydroponic pump cycle",
                        "Compare soil moisture, pump current, and reservoir level.",
                        "Open hydroponic sample",
                        Modifier.weight(1f),
                    ) {
                        onTryHydroponicSample()
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { cards() }
            }
        }
    }
}

@Composable
internal fun HomeActionCard(
    title: String,
    detail: String,
    action: String,
    modifier: Modifier = Modifier,
    featured: Boolean = false,
    onClick: () -> Unit,
) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = if (featured) NumbiexColors.TealWash else Panel)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, color = Ink, fontSize = NumbiexTypography.Label, fontWeight = FontWeight.Medium)
            Text(detail, color = Muted, fontSize = NumbiexTypography.Label)
            Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(action) }
        }
    }
}

@Composable
internal fun EmptyRecordings(
    onTrySample: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("No recording open", color = Ink, fontSize = NumbiexTypography.Label)
        Text("Try the sample flow or import an existing .nmbx file.", color = Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onTrySample) { Text("Try a sample") }
            OutlinedButton(onClick = onImport) { Text("Open recording") }
        }
    }
}

@Composable
internal fun ExperimentLanding(
    count: Int,
    onOpenNotebook: () -> Unit,
    onCreatePrepared: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Experiments", color = Ink, fontSize = NumbiexTypography.Headline, fontWeight = FontWeight.Light)
        Text("Save two runs, compare them on one elapsed-time axis, replay either run, and manage read-only shares.", color = Muted)
        Text("$count saved experiment(s)", color = Ink)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 420.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onOpenNotebook, modifier = Modifier.fillMaxWidth()) { Text("Open experiment notebook") }
                    OutlinedButton(onClick = onCreatePrepared, modifier = Modifier.fillMaxWidth()) { Text("Try paired sample") }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onOpenNotebook) { Text("Open experiment notebook") }
                    OutlinedButton(onClick = onCreatePrepared) { Text("Try paired sample") }
                }
            }
        }
    }
}

@Composable
internal fun SettingsLanding(
    selectedBaudRate: Int,
    onBaudRateChange: (Int) -> Unit,
    soundMuted: Boolean,
    onSoundMutedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Default serial baud rate", color = Ink)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columnsPerRow = if (maxWidth < 420.dp) 2 else 3
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(9_600, 19_200, 38_400, 57_600, 115_200, 230_400)
                    .chunked(columnsPerRow)
                    .forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { baud ->
                                OutlinedButton(onClick = { onBaudRateChange(baud) }, modifier = Modifier.weight(1f)) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        if (baud == selectedBaudRate) {
                                            CheckIcon()
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        Text("$baud", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }
            }
        }
        Text(
            "The Devices page uses this rate when opening a serial port. The decoder expects either NMBX1 with CRC or the currently applied tested CSV preset.",
            color = Muted,
        )
        Text(
            "Experiments stay local until you explicitly publish a share. Shared files are private in Storage and available through expiring viewer links.",
            color = Muted,
        )
        HorizontalDivider(color = NumbiexColors.Border)
        Text("Arcade sound", color = Ink, fontSize = NumbiexTypography.Label)
        Text(
            "Short cues respond to switches, mist, packet delivery, and the end of a round.",
            color = Muted,
            fontSize = NumbiexTypography.Label,
        )
        OutlinedButton(onClick = { onSoundMutedChange(!soundMuted) }) { Text(if (soundMuted) "Sound is muted" else "Mute Arcade sounds") }
    }
}

@Composable
internal fun MobileDevices(
    onOpenSample: () -> Unit,
    onImport: () -> Unit,
    onImportPreset: () -> Unit,
    onGoRecordings: () -> Unit,
    sensorNames: List<String>,
    isLiveSourceRunning: Boolean,
    simulator: SimulatedSignalSource?,
    onStartSimulation: () -> Unit,
    onCreateAndroidSensor: (String) -> Unit,
    onStopLiveSource: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Record a live simulation or a physical Android sensor, then inspect the same capture in Workbench and Notebook.",
            color = Muted,
        )
        LiveSignalPanel(
            isLiveSourceRunning,
            simulator,
            sensorNames,
            onStartSimulation,
            onCreateAndroidSensor,
            onStopLiveSource,
            Modifier.fillMaxWidth(),
        )
        Button(onClick = onOpenSample, modifier = Modifier.fillMaxWidth()) { Text("Try a sample") }
        OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("Import recording") }
        OutlinedButton(onClick = onImportPreset, modifier = Modifier.fillMaxWidth()) { Text("Import CSV preset") }
        TextButton(onClick = onGoRecordings) { Text("Go to recordings", color = Ink) }
    }
}

@Composable
internal fun LiveSignalPanel(
    isRunning: Boolean,
    simulator: SimulatedSignalSource?,
    sensorNames: List<String>,
    onStartSimulation: () -> Unit,
    onCreateAndroidSensor: (String) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    showAndroidSensorStatus: Boolean = true,
) {
    var frozen by remember(simulator) { mutableStateOf(false) }
    var noise by remember(simulator) { mutableStateOf(0f) }
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Live signals, no Arduino needed",
                    color = Ink,
                    fontSize = NumbiexTypography.TitleSmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isRunning) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        LiveStatusDot(active = true)
                        Text("Recording", color = NumbiexColors.Forest, fontSize = NumbiexTypography.Caption)
                    }
                }
            }
            Text(
                "Watch alerts, frozen readings, noise, and missing packets arrive as a real recording.",
                color = Muted,
                fontSize = NumbiexTypography.Label,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = if (isRunning) onStop else onStartSimulation) {
                    Text(if (isRunning) "Stop capture" else "Start simulation")
                }
                if (showAndroidSensorStatus &&
                    sensorNames.isEmpty()
                ) {
                    Text("No supported Android sensors", color = Muted, fontSize = NumbiexTypography.Label)
                }
            }
            if (simulator != null) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth < 400.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = simulator::injectSpike,
                                    modifier = Modifier.weight(1f),
                                ) { Text("Inject spike", maxLines = 1) }
                                OutlinedButton(onClick = { frozen = simulator.toggleFreezeProbe() }, modifier = Modifier.weight(1f)) {
                                    Text(if (frozen) "Unfreeze" else "Freeze probe", maxLines = 1)
                                }
                            }
                            OutlinedButton(
                                onClick = { simulator.dropNextPackets(3) },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Drop 3 packets") }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = simulator::injectSpike) { Text("Inject spike") }
                            OutlinedButton(
                                onClick = { frozen = simulator.toggleFreezeProbe() },
                            ) { Text(if (frozen) "Unfreeze probe" else "Freeze probe") }
                            OutlinedButton(onClick = { simulator.dropNextPackets(3) }) { Text("Drop 3 packets") }
                        }
                    }
                }
                Text("Noise — ${noise.toString().take(3)}", color = Muted, fontSize = NumbiexTypography.Label)
                Slider(value = noise, onValueChange = {
                    noise = it
                    simulator.setNoise(it.toDouble())
                }, valueRange = 0f..5f)
            }
            if (!isRunning) {
                sensorNames.forEach { sensor ->
                    OutlinedButton(onClick = { onCreateAndroidSensor(sensor) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Record $sensor")
                    }
                }
            }
        }
    }
}

@Composable
internal fun SerialActivityCard(
    state: WorkbenchState,
    modifier: Modifier = Modifier,
) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Serial activity", color = Muted, fontSize = NumbiexTypography.TitleSmall)
            Text(
                when {
                    state.rawByteCount == 0L -> {
                        "No bytes received yet. Check the device, selected port, and baud rate."
                    }

                    state.rawFrames.isEmpty() -> {
                        "${state.rawByteCount} bytes received; waiting for a complete newline-delimited frame."
                    }

                    state.connectionMessage.startsWith(
                        "Sensor reading failed",
                    ) -> {
                        "The device reported a failed sensor reading. The frame is retained and does not trigger an alert."
                    }

                    state.latestSample == null -> {
                        "${state.rawFrames.size} line(s) received; no recognized readings yet. " +
                            "Check the selected decoder or preset."
                    }

                    else -> {
                        "${state.rawByteCount} bytes — ${state.rawFrames.size} line(s) — latest reading recognized."
                    }
                },
                color = if (state.latestSample == null && state.rawByteCount > 0) EventColor else Muted,
                fontSize = NumbiexTypography.Label,
            )
            SelectionContainer {
                Text(
                    state.rawFrames.takeLast(100).joinToString("\n").ifEmpty {
                        "Raw lines appear here while connected."
                    },
                    color = Ink,
                    fontSize = NumbiexTypography.Label,
                )
            }
            state.warnings.takeLast(5).forEach { Text(it, color = EventColor, fontSize = NumbiexTypography.Label) }
        }
    }
}

@Composable
internal fun SerialDevicePanel(
    state: WorkbenchState,
    availablePorts: List<String>,
    selectedPort: String?,
    isConnecting: Boolean,
    selectedBaudRate: Int,
    csvPreset: NumericCsvPreset?,
    onSelectPort: (String) -> Unit,
    onSelectBaudRate: (Int) -> Unit,
    onOpenInspector: () -> Unit,
    onRefreshPorts: () -> Unit,
    onOpenFixture: () -> Unit,
    onImport: () -> Unit,
    onConnect: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SourcePanel(
        state = state,
        availablePorts = availablePorts,
        selectedPort = selectedPort,
        isConnecting = isConnecting,
        selectedBaudRate = selectedBaudRate,
        csvPreset = csvPreset,
        onSelectPort = onSelectPort,
        onSelectBaudRate = onSelectBaudRate,
        onOpenSerialInspector = onOpenInspector,
        onRefreshPorts = onRefreshPorts,
        onOpenFixture = onOpenFixture,
        onImport = onImport,
        onConnect = onConnect,
        onStop = onStop,
        modifier = modifier,
    )
}
