package org.numbiex.project

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import org.numbiex.project.signal.DetectorAlert
import org.numbiex.project.signal.Experiment
import org.numbiex.project.signal.ExperimentComparison
import org.numbiex.project.signal.ExperimentComparisonEngine
import org.numbiex.project.signal.ExperimentNotebookController
import org.numbiex.project.signal.ExperimentNotebookState
import org.numbiex.project.signal.ExperimentRun
import org.numbiex.project.signal.SessionCodec
import org.numbiex.project.signal.SessionReplay
import org.numbiex.project.signal.SupabaseExperimentService
import org.numbiex.project.signal.SupabaseLogin
import org.numbiex.project.signal.TelemetryChannelValue
import org.numbiex.project.signal.WorkbenchState
import org.numbiex.project.signal.availableTelemetryChannels
import org.numbiex.project.signal.canonicalTelemetryChannel
import org.numbiex.project.theme.NumbiexColors
import org.numbiex.project.theme.NumbiexTypography

@Composable
internal fun DesktopRecordingWorkspace(
    state: WorkbenchState,
    replay: SessionReplay?,
    currentSampleIndex: Int,
    selectedSampleSequence: Long?,
    isPlaying: Boolean,
    playbackSpeed: Float,
    onPlayPause: () -> Unit,
    onSeek: (Int) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onSelectAlert: (DetectorAlert) -> Unit,
    modifier: Modifier = Modifier,
    sonifyEnabled: Boolean = false,
    onSonifyChange: (Boolean) -> Unit = {},
    channels: List<org.numbiex.project.signal.TelemetryChannelValue> = emptyList(),
    selectedChannelName: String = channels.firstOrNull()?.name.orEmpty(),
    onSelectedChannel: (String) -> Unit = {},
    sonificationAvailable: Boolean = true,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ReadingsCard(state, Modifier.fillMaxWidth(), selectedSample = replay?.samples?.getOrNull(currentSampleIndex))
            PlotCard(state, currentSampleIndex, replay, selectedSampleSequence, Modifier.weight(1f).fillMaxWidth(), desktopTracks = true)
            ReplayControls(
                replay = replay,
                currentSampleIndex = currentSampleIndex,
                isPlaying = isPlaying,
                speed = playbackSpeed,
                onPlayPause = onPlayPause,
                onSeek = onSeek,
                onSpeedChange = onSpeedChange,
                modifier = Modifier.fillMaxWidth(),
                sonifyEnabled = sonifyEnabled,
                onSonifyChange = onSonifyChange,
                channels = channels,
                selectedChannelName = selectedChannelName,
                onSelectedChannel = onSelectedChannel,
                sonificationAvailable = sonificationAvailable,
            )
        }
        EventPanel(state, replay, onSelect = onSelectAlert, Modifier.width(300.dp).fillMaxHeight())
    }
}

@Composable
internal fun ExperimentNotebookDialog(
    isDesktop: Boolean,
    state: ExperimentNotebookState,
    currentSessionBytes: ByteArray?,
    notebookController: ExperimentNotebookController,
    onOpenRun: (ExperimentRun) -> Unit,
    onDismiss: () -> Unit,
    publishSettingsStorage: PublishSettingsStorage = MemoryPublishSettingsStorage(),
) {
    var title by rememberSaveable { mutableStateOf("") }
    var experimentNote by rememberSaveable { mutableStateOf("") }
    var runLabel by rememberSaveable(state.selectedExperimentId) {
        mutableStateOf(if (notebookController.selectedExperiment()?.runs.isNullOrEmpty()) "Run A" else "Run B")
    }
    var runNote by rememberSaveable(state.selectedExperimentId) { mutableStateOf("") }
    var comparison by remember { mutableStateOf<ExperimentComparison?>(null) }
    var comparedExperiment by remember { mutableStateOf<Experiment?>(null) }
    var publishExperiment by remember { mutableStateOf<Experiment?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .widthIn(max = if (isDesktop) 980.dp else 620.dp)
                .heightIn(max = if (isDesktop) 760.dp else 640.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Night)
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Experiment notebook", color = Ink, fontSize = NumbiexTypography.HeadlineSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Close", color = Ink) }
            }
            Text(
                "Recordings are copied into Numbiex storage, so the original import can be moved or deleted.",
                color = Muted,
                fontSize = NumbiexTypography.Label,
            )
            OutlinedTextField(
                title,
                { title = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Experiment title") },
                singleLine = true,
            )
            OutlinedTextField(experimentNote, {
                experimentNote = it
            }, modifier = Modifier.fillMaxWidth(), label = { Text("Experiment note") }, minLines = 2)
            Button(onClick = {
                runCatching { notebookController.createExperiment(title, experimentNote) }
                    .onFailure { notebookController.report(it.message ?: "Could not create experiment") }
                title = ""
                experimentNote = ""
            }, enabled = title.isNotBlank()) { Text("Create experiment") }

            if (state.experiments.isNotEmpty()) {
                Text("Saved experiments", color = Muted, fontSize = NumbiexTypography.Label)
                state.experiments.forEach { experiment ->
                    val selected = experiment.id == state.selectedExperimentId
                    OutlinedButton(onClick = { notebookController.selectExperiment(experiment.id) }, modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (selected) CheckIcon()
                            Text("${experiment.title} — ${experiment.runs.size}/2 runs", color = Ink)
                        }
                    }
                }
            }
            state.message?.let { Text(it, color = EventColor) }

            val selected = state.experiments.firstOrNull { it.id == state.selectedExperimentId }
            if (selected != null) {
                HorizontalDivider(color = NumbiexColors.Border)
                Text(selected.title, color = Ink, fontSize = NumbiexTypography.Label)
                if (selected.note.isNotBlank()) Text(selected.note, color = Muted)
                selected.runs.forEachIndexed { index, run ->
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(run.label, color = Ink, fontWeight = FontWeight.Medium)
                            if (run.note.isNotBlank()) Text(run.note, color = Muted, fontSize = NumbiexTypography.Label)
                            Text("App-managed recording — ${run.fileName}", color = Muted, fontSize = NumbiexTypography.Label)
                            TextButton(onClick = {
                                onOpenRun(run)
                                onDismiss()
                            }) { Text("Open run ${index + 1} in replay", color = HumidityColor) }
                        }
                    }
                }
                if (selected.runs.size < 2) {
                    OutlinedTextField(
                        runLabel,
                        { runLabel = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Run label") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        runNote,
                        { runNote = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Run note (optional)") },
                        minLines = 2,
                    )
                    Button(onClick = {
                        runCatching {
                            notebookController.attachCurrentRecording(
                                runLabel,
                                runNote,
                                currentSessionBytes ?: error("Open or capture a recording first"),
                            )
                        }.onFailure { notebookController.report(it.message ?: "Could not save run") }
                        runLabel = if (notebookController.selectedExperiment()?.runs?.size == 1) "Run B" else "Run A"
                        runNote = ""
                    }, enabled = currentSessionBytes != null && runLabel.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                        Text(if (selected.runs.isEmpty()) "Save current recording as run 1" else "Save current recording as run 2")
                    }
                } else {
                    Button(onClick = {
                        val firstBytes = notebookController.recording(selected.runs[0])
                        val secondBytes = notebookController.recording(selected.runs[1])
                        if (firstBytes == null || secondBytes == null) {
                            notebookController.report("A saved recording is missing from app storage")
                        } else {
                            runCatching {
                                val firstSession = SessionCodec.decode(firstBytes).session
                                val secondSession = SessionCodec.decode(secondBytes).session
                                val channel =
                                    commonExperimentChannels(firstSession, secondSession).firstOrNull()
                                        ?: error("The saved runs have no channel with matching name and unit")
                                comparison = ExperimentComparisonEngine.compare(firstSession, secondSession, channel.name)
                                comparedExperiment = selected
                            }.onFailure { notebookController.report("Could not compare runs: ${it.message}") }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Compare runs") }
                    OutlinedButton(onClick = { publishExperiment = selected }, modifier = Modifier.fillMaxWidth()) {
                        Text("Publish experiment…")
                    }
                }
            }
        }
    }
    val activeComparison = comparison
    val activeExperiment = comparedExperiment
    if (activeComparison != null && activeExperiment != null) {
        CompareRunsDialog(
            isDesktop = isDesktop,
            experiment = activeExperiment,
            comparison = activeComparison,
            channels =
                run {
                    val runs = activeExperiment.runs
                    val a = notebookController.recording(runs[0])?.let { SessionCodec.decode(it).session }
                    val b = notebookController.recording(runs[1])?.let { SessionCodec.decode(it).session }
                    if (a == null || b == null) {
                        emptyList()
                    } else {
                        commonExperimentChannels(a, b)
                    }
                },
            onChannelChange = { channel ->
                val runs = activeExperiment.runs
                val a = notebookController.recording(runs[0])?.let { SessionCodec.decode(it).session }
                val b = notebookController.recording(runs[1])?.let { SessionCodec.decode(it).session }
                if (a != null && b != null) comparison = ExperimentComparisonEngine.compare(a, b, channel.name)
            },
            onOpenRun = { run ->
                onOpenRun(run)
                onDismiss()
            },
            onDismiss = { comparison = null },
        )
    }
    val experimentToPublish = publishExperiment
    if (experimentToPublish != null) {
        PublishExperimentDialog(
            experiment = experimentToPublish,
            notebookController = notebookController,
            settingsStorage = publishSettingsStorage,
            onDismiss = { publishExperiment = null },
        )
    }
}

private fun commonExperimentChannels(
    first: org.numbiex.project.signal.SignalSession,
    second: org.numbiex.project.signal.SignalSession,
): List<TelemetryChannelValue> {
    val secondChannels = availableTelemetryChannels(second).associateBy { canonicalTelemetryChannel(it.name).lowercase() }
    return availableTelemetryChannels(first)
        .mapNotNull { channel ->
            secondChannels[canonicalTelemetryChannel(channel.name).lowercase()]
                ?.takeIf { it.unit == channel.unit }
                ?.let { TelemetryChannelValue(channel.name, 0.0, channel.unit) }
        }.distinctBy { it.name.lowercase() }
}

@Composable
internal fun PublishExperimentDialog(
    experiment: Experiment,
    notebookController: ExperimentNotebookController,
    settingsStorage: PublishSettingsStorage = MemoryPublishSettingsStorage(),
    onDismiss: () -> Unit,
) {
    val savedSettings = remember(settingsStorage) { settingsStorage.load() }
    var projectUrl by rememberSaveable(settingsStorage) { mutableStateOf(savedSettings.projectUrl) }
    var anonKey by rememberSaveable(settingsStorage) { mutableStateOf(savedSettings.anonKey) }
    var viewerUrl by rememberSaveable(settingsStorage) { mutableStateOf(savedSettings.viewerUrl) }
    var email by rememberSaveable(settingsStorage) { mutableStateOf(savedSettings.email) }
    var password by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var shareUrl by remember { mutableStateOf<String?>(null) }
    var publishedId by remember { mutableStateOf<String?>(null) }
    var activeLogin by remember { mutableStateOf<SupabaseLogin?>(null) }
    var service by remember { mutableStateOf<SupabaseExperimentService?>(null) }
    val scope = rememberCoroutineScope()

    androidx.compose.runtime.LaunchedEffect(projectUrl, anonKey, viewerUrl, email) {
        settingsStorage.save(PublishSettings(projectUrl, anonKey, viewerUrl, email))
    }

    Dialog(onDismissRequest = {
        service?.close()
        onDismiss()
    }) {
        Column(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .heightIn(max = 820.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Night)
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Share an experiment", color = Ink, fontSize = NumbiexTypography.HeadlineSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    service?.close()
                    onDismiss()
                }) { Text("Close", color = Ink) }
            }
            Text("Preview — ${experiment.title}", color = Ink, fontWeight = FontWeight.Medium)
            Text(experiment.note.ifBlank { "No experiment note" }, color = Muted)
            experiment.runs.forEach { run ->
                Text("${run.label} — ${run.note.ifBlank { run.fileName }}", color = HumidityColor, fontSize = NumbiexTypography.Label)
            }
            Text(
                "Uploads use a private bucket. The share link is read-only and does not need a Numbiex account.",
                color = Muted,
                fontSize = NumbiexTypography.Label,
            )
            OutlinedTextField(
                projectUrl,
                { projectUrl = it },
                Modifier.fillMaxWidth(),
                label = { Text("Supabase project URL") },
                singleLine = true,
            )
            OutlinedTextField(anonKey, {
                anonKey = it
            }, Modifier.fillMaxWidth(), label = { Text("Supabase publishable / anon key") }, singleLine = true)
            OutlinedTextField(viewerUrl, {
                viewerUrl = it
            }, Modifier.fillMaxWidth(), label = { Text("Deployed browser viewer URL") }, singleLine = true)
            OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Supabase Auth email") }, singleLine = true)
            OutlinedTextField(password, {
                password = it
            }, Modifier.fillMaxWidth(), label = {
                Text(
                    "Password",
                )
            }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
            Button(
                enabled =
                    !working && shareUrl == null && projectUrl.startsWith("https://") && anonKey.isNotBlank() && email.isNotBlank() &&
                        (activeLogin != null || password.isNotBlank()),
                onClick = {
                    working = true
                    status = "Signing in and uploading both recordings…"
                    scope.launch {
                        val cloud = SupabaseExperimentService(projectUrl, anonKey)
                        service?.close()
                        service = cloud
                        runCatching {
                            val login = activeLogin ?: cloud.signIn(email, password)
                            activeLogin = login
                            password = ""
                            val payloads =
                                experiment.runs.map { run ->
                                    run to (notebookController.recording(run) ?: error("${run.label} is missing from local storage"))
                                }
                            cloud.publish(login, experiment, payloads)
                        }.onSuccess { published ->
                            publishedId = published.experimentId
                            shareUrl = "${viewerUrl.trimEnd('/')}?share=${published.shareToken}"
                            status = "Published. The viewer can now open this share."
                        }.onFailure {
                            status =
                                "Publish did not complete: ${it.message ?: "network error"}. Your local experiment is unchanged; retry is safe."
                        }
                        working = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (working) "Publishing…" else "Sign in and publish") }
            shareUrl?.let { link ->
                SelectionContainer {
                    Text(
                        "Share URL: $link",
                        color = HumidityColor,
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                OutlinedButton(
                    enabled = !working,
                    onClick = {
                        scope.launch {
                            val cloud = service ?: SupabaseExperimentService(projectUrl, anonKey).also { service = it }
                            runCatching {
                                val authenticated = activeLogin ?: cloud.signIn(email, password)
                                cloud.revoke(authenticated, requireNotNull(publishedId))
                            }.onSuccess { status = "Share revoked. New download URLs can no longer be issued." }
                                .onFailure { status = "Could not revoke share: ${it.message}" }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Revoke share") }
            }
            status?.let { Text(it, color = if (shareUrl == null && !working) EventColor else Muted, fontSize = NumbiexTypography.Label) }
        }
    }
}

@Composable
internal fun CompareRunsDialog(
    isDesktop: Boolean,
    experiment: Experiment,
    comparison: ExperimentComparison,
    channels: List<TelemetryChannelValue>,
    onChannelChange: (TelemetryChannelValue) -> Unit,
    onOpenRun: (ExperimentRun) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .widthIn(max = if (isDesktop) 1100.dp else 620.dp)
                .heightIn(max = if (isDesktop) 760.dp else 620.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Night)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Compare runs", color = Ink, fontSize = NumbiexTypography.HeadlineSmall)
                    Text(experiment.title, color = Muted)
                }
                TextButton(onClick = onDismiss) { Text("Close", color = Ink) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Channel — ${comparison.channelName} — ${comparison.unit}", color = Muted, fontSize = NumbiexTypography.Label)
                channels.forEach { channel ->
                    OutlinedButton(onClick = { onChannelChange(channel) }, modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (channel.name == comparison.channelName) CheckIcon()
                            Text(
                                "${channel.name} — ${channel.unit}",
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            RunComparisonChart(comparison, Modifier.fillMaxWidth().height(if (isDesktop) 340.dp else 260.dp))
            if (isDesktop) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RunSummaryCard(experiment.runs[0], comparison.first, Modifier.weight(1f))
                    RunSummaryCard(experiment.runs[1], comparison.second, Modifier.weight(1f))
                }
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RunSummaryCard(experiment.runs[0], comparison.first, Modifier.fillMaxWidth())
                    RunSummaryCard(experiment.runs[1], comparison.second, Modifier.fillMaxWidth())
                }
            }
            if (isDesktop) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = {
                        onOpenRun(experiment.runs[0])
                    }, modifier = Modifier.weight(1f)) { Text("Open ${experiment.runs[0].label} in replay") }
                    OutlinedButton(onClick = {
                        onOpenRun(experiment.runs[1])
                    }, modifier = Modifier.weight(1f)) { Text("Open ${experiment.runs[1].label} in replay") }
                }
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        onOpenRun(experiment.runs[0])
                    }, modifier = Modifier.fillMaxWidth()) { Text("Open ${experiment.runs[0].label} in replay") }
                    OutlinedButton(onClick = {
                        onOpenRun(experiment.runs[1])
                    }, modifier = Modifier.fillMaxWidth()) { Text("Open ${experiment.runs[1].label} in replay") }
                }
            }
        }
    }
}

@Composable
internal fun RunComparisonChart(
    comparison: ExperimentComparison,
    modifier: Modifier = Modifier,
) {
    val series = listOf(comparison.first.points to FirstPipelineColor, comparison.second.points to SecondPipelineColor)
    val values = series.flatMap { it.first }.map { it.value }
    val minValue = (values.minOrNull() ?: 0.0).toFloat()
    val maxValue = (values.maxOrNull() ?: 1.0).toFloat().let { if (it == minValue) it + 1 else it }
    val maxTime = (series.flatMap { it.first }.maxOfOrNull { it.elapsedNanos } ?: 1L).toFloat().coerceAtLeast(1f)
    var selected by remember(comparison) { mutableStateOf<Pair<Int, org.numbiex.project.signal.AlignedRunPoint>?>(null) }
    Column(
        modifier
            .clip(
                RoundedCornerShape(14.dp),
            ).background(Panel)
            .border(1.dp, NumbiexColors.Border, RoundedCornerShape(14.dp))
            .padding(12.dp),
    ) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Canvas(
                Modifier.fillMaxSize().pointerInput(comparison) {
                    detectTapGestures { tap ->
                        val left = 56.dp.toPx()
                        val plotWidth = (size.width - left - 8.dp.toPx()).coerceAtLeast(1f)
                        val elapsed = (((tap.x - left) / plotWidth).coerceIn(0f, 1f) * maxTime).toLong()
                        selected =
                            series
                                .flatMapIndexed { runIndex, entry -> entry.first.map { runIndex to it } }
                                .minByOrNull { (_, point) -> kotlin.math.abs(point.elapsedNanos - elapsed) }
                    }
                },
            ) {
                val left = 56.dp.toPx()
                val right = size.width - 8.dp.toPx()
                val top = 8.dp.toPx()
                val bottom = size.height - 8.dp.toPx()
                val plotWidth = right - left
                val plotHeight = bottom - top
                repeat(5) { tick ->
                    val y = top + plotHeight * tick / 4f
                    drawLine(
                        NumbiexColors.Border,
                        Offset(left, y),
                        Offset(right, y),
                        1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
                    )
                }

                fun point(value: org.numbiex.project.signal.AlignedRunPoint): Offset =
                    Offset(
                        left + (value.elapsedNanos.toFloat() / maxTime) * plotWidth,
                        bottom - ((value.value.toFloat() - minValue) / (maxValue - minValue)) * plotHeight,
                    )
                series.forEachIndexed { runIndex, (points, color) ->
                    val segments = mutableListOf<MutableList<Offset>>()
                    points.forEach { value ->
                        if (value.breakBefore || segments.isEmpty()) segments.add(mutableListOf())
                        segments.last().add(point(value))
                    }
                    segments.forEach { segment ->
                        if (segment.isEmpty()) return@forEach
                        val fill =
                            Path().apply {
                                moveTo(segment.first().x, bottom)
                                segment.forEach { lineTo(it.x, it.y) }
                                lineTo(segment.last().x, bottom)
                                close()
                            }
                        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = .10f), Color.Transparent), top, bottom))
                        val trace =
                            Path().apply {
                                segment.forEachIndexed { index, position ->
                                    if (index ==
                                        0
                                    ) {
                                        moveTo(position.x, position.y)
                                    } else {
                                        lineTo(position.x, position.y)
                                    }
                                }
                            }
                        drawPath(trace, color, style = Stroke(2.5.dp.toPx()))
                    }
                    points.forEach { value -> drawCircle(color, 3.dp.toPx(), point(value)) }
                    selected?.takeIf { it.first == runIndex }?.let { (_, value) ->
                        val marker = point(value)
                        drawCircle(color, 8.dp.toPx(), marker, style = Stroke(2.dp.toPx()))
                    }
                }
            }
            Column(
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(vertical = 8.dp)
                    .width(52.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                listOf(maxValue, (minValue + maxValue) / 2f, minValue).forEach { value ->
                    Text(
                        value.toString().take(6),
                        color = Muted,
                        fontSize = NumbiexTypography.Micro,
                        style = NumbiexTypography.Tabular,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        selected?.let { (runIndex, point) ->
            Text(
                "Run ${runIndex + 1} — ${comparison.channelName} — sample ${point.sampleIndex} — sequence ${point.sequence} — ${point.value} ${comparison.unit} — original ${point.originalTimestampNanos / 1_000_000} ms — elapsed ${point.elapsedNanos / 1_000_000} ms",
                color = Ink,
                fontSize = NumbiexTypography.Label,
                style = NumbiexTypography.Tabular,
            )
        }
    }
}

@Composable
internal fun RunSummaryCard(
    run: ExperimentRun,
    data: org.numbiex.project.signal.AlignedRun,
    modifier: Modifier = Modifier,
) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(run.label, color = Ink, fontWeight = FontWeight.Medium)
            val summary = data.summary
            if (summary == null) {
                Text("No valid reading is available for this channel.", color = EventColor, fontSize = NumbiexTypography.Label)
            } else {
                val valueUnit = data.unit
                val changeUnit = data.unit
                Text("First ${summary.first} $valueUnit", color = Muted, fontSize = NumbiexTypography.Label)
                Text("Last ${summary.last} $valueUnit", color = Muted, fontSize = NumbiexTypography.Label)
                Text("Change ${summary.change.formatSigned()} $changeUnit", color = Ink, fontSize = NumbiexTypography.Label)
                data.points.lastOrNull()?.let { last ->
                    Text(
                        "Last sample — ${last.elapsedNanos / 1_000_000} ms elapsed — seq ${last.sequence}",
                        color = Muted,
                        fontSize = NumbiexTypography.Label,
                    )
                }
                Text("${data.points.size} readings — gaps break the trace", color = Muted, fontSize = NumbiexTypography.Label)
            }
        }
    }
}

internal fun Double.formatSigned(): String = if (this > 0) "+$this" else toString()

@Composable
internal fun BrandTitle(modifier: Modifier = Modifier) {
    Column(modifier) {
        Text("NUMBIEX", color = Ink, fontSize = NumbiexTypography.TitleLarge, letterSpacing = 4.sp, fontWeight = FontWeight.Light)
        Text("Offline signal workbench", color = Muted, fontSize = NumbiexTypography.Caption)
    }
}
