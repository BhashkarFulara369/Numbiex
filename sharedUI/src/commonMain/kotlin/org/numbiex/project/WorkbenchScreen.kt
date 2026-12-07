package org.numbiex.project

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.numbiex.project.arcade.ArcadeEngine
import org.numbiex.project.arcade.ArcadeGame
import org.numbiex.project.arcade.ArcadeRoomController
import org.numbiex.project.arcade.ArcadeSnapshot
import org.numbiex.project.arcade.toTelemetrySession
import org.numbiex.project.signal.CsvPresetPackageCodec
import org.numbiex.project.signal.DetectorAlert
import org.numbiex.project.signal.DetectorSettings
import org.numbiex.project.signal.ExperimentNotebookController
import org.numbiex.project.signal.ExperimentNotebookStorage
import org.numbiex.project.signal.GeneratedFixture
import org.numbiex.project.signal.NumericCsvPreset
import org.numbiex.project.signal.PipelineComparisonEngine
import org.numbiex.project.signal.PipelinePresets
import org.numbiex.project.signal.ReadingRecord
import org.numbiex.project.signal.SensorSample
import org.numbiex.project.signal.SessionCodec
import org.numbiex.project.signal.SessionReplay
import org.numbiex.project.signal.SignalSession
import org.numbiex.project.signal.SignalSource
import org.numbiex.project.signal.SimulatedSignalSource
import org.numbiex.project.signal.SourceUpdate
import org.numbiex.project.signal.TelemetryChannelValue
import org.numbiex.project.signal.ThresholdComparison
import org.numbiex.project.signal.TimestampOrigin
import org.numbiex.project.signal.WorkbenchController
import org.numbiex.project.signal.availableTelemetryChannels
import org.numbiex.project.signal.channelValue
import org.numbiex.project.signal.withChannelValue
import org.numbiex.project.theme.NumbiexTypography

@Composable
internal fun SignalWorkbench(
    controller: WorkbenchController,
    viewModel: WorkbenchViewModel,
    isDesktop: Boolean,
    serialPortNames: List<String>,
    onImportSession: () -> Unit,
    onSaveSession: (String, ByteArray) -> Unit,
    importedCsvPresetBytes: ByteArray?,
    onImportCsvPreset: () -> Unit,
    onImportedCsvPresetConsumed: () -> Unit,
    onSaveCsvPreset: (String, ByteArray) -> Unit,
    experimentNotebookStorage: ExperimentNotebookStorage,
    onRefreshSerialPorts: () -> List<String>,
    onConnectSerial: (String, Int, NumericCsvPreset?, (SourceUpdate) -> Unit) -> Unit,
    onDisconnectSerial: () -> Unit,
    arcadeRoomController: ArcadeRoomController?,
    arcadeJoinInvitation: String? = null,
    onArcadeJoinInvitationConsumed: () -> Unit = {},
    initialArcadeSoundMuted: Boolean,
    onArcadeSoundMutedChange: (Boolean) -> Unit,
    androidSignalSensors: List<String>,
    onCreateAndroidSignalSource: (String) -> SignalSource?,
    publishSettingsStorage: PublishSettingsStorage,
) {
    val state by controller.state.collectAsState()
    val notebookController = remember(experimentNotebookStorage) { ExperimentNotebookController(experimentNotebookStorage) }
    val notebookState by notebookController.state.collectAsState()
    val presentation by viewModel.state.collectAsState()
    val replay = remember(state.session) { state.session?.let(::SessionReplay) }
    val sessionKey = state.sessionRevision
    val currentSampleIndex = presentation.currentSampleIndex
    val selectedSampleSequence = presentation.selectedSampleSequence
    val isPlaying = presentation.isPlaying
    val playbackSpeed = presentation.playbackSpeed
    var availablePorts by remember(serialPortNames) { mutableStateOf(serialPortNames) }
    var selectedPort by remember(serialPortNames) { mutableStateOf(serialPortNames.firstOrNull()) }
    var isConnecting by remember { mutableStateOf(false) }
    var selectedBaudRate by rememberSaveable { mutableIntStateOf(115200) }
    var csvPreset by remember { mutableStateOf<NumericCsvPreset?>(null) }
    var presetExamples by remember { mutableStateOf(listOf("0,2999,22.3,43.0", "1,6023,22.3,44.0", "2,9046,22.3,44.0")) }
    var showSerialInspector by rememberSaveable { mutableStateOf(false) }
    var showPipelineLab by rememberSaveable { mutableStateOf(false) }
    var showExperimentNotebook by rememberSaveable { mutableStateOf(false) }
    val activePage = presentation.activePage

    LaunchedEffect(arcadeJoinInvitation) {
        if (!arcadeJoinInvitation.isNullOrBlank()) viewModel.navigate("Arcade")
    }
    val librarySection = presentation.librarySection
    var arcadeSoundMuted by rememberSaveable { mutableStateOf(initialArcadeSoundMuted) }
    var sonifyEnabled by rememberSaveable { mutableStateOf(false) }
    val sonifyChannels = state.session?.let(::availableTelemetryChannels).orEmpty()
    var sonifyChannel by rememberSaveable(sessionKey) { mutableStateOf(sonifyChannels.firstOrNull()?.name.orEmpty()) }
    val sourceScope = rememberCoroutineScope()
    var liveSource by remember { mutableStateOf<SignalSource?>(null) }
    var liveSourceJob by remember { mutableStateOf<Job?>(null) }
    val startLiveSource: (SignalSource) -> Unit = { source ->
        liveSourceJob?.cancel()
        liveSource = source
        val settings =
            if (source is SimulatedSignalSource) {
                DetectorSettings("Temperature", ThresholdComparison.GREATER_OR_EQUAL, 30.0, 1)
            } else {
                DetectorSettings()
            }
        controller.beginRecording(source.displayName, TimestampOrigin.HOST_ARRIVAL, 500, settings)
        liveSourceJob =
            sourceScope.launch {
                try {
                    source.collect(controller::accept)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    controller.accept(SourceUpdate.Connection(false, "${source.displayName} stopped after an error"))
                    controller.reportWarning("${source.displayName} failed: ${failure.message ?: "source could not be read"}")
                } finally {
                    controller.finishRecording()
                    runCatching { source.close() }.onFailure {
                        controller.reportWarning("Could not close ${source.displayName}: ${it.message ?: "source close failed"}")
                    }
                    if (liveSource === source) liveSource = null
                }
            }
    }
    val stopLiveSource = {
        val source = liveSource
        liveSource = null
        liveSourceJob?.cancel()
        liveSourceJob = null
        if (source != null) sourceScope.launch { source.close() }
        controller.finishRecording()
    }

    LaunchedEffect(importedCsvPresetBytes) {
        if (importedCsvPresetBytes != null) {
            runCatching { CsvPresetPackageCodec.decode(importedCsvPresetBytes) }
                .onSuccess { packageData ->
                    csvPreset = packageData.preset
                    presetExamples = packageData.exampleLines
                    showSerialInspector = true
                }.onFailure { controller.reportWarning("Could not import CSV preset: ${it.message ?: "invalid preset"}") }
            onImportedCsvPresetConsumed()
        }
    }
    LaunchedEffect(state.sessionRevision, state.alerts) { viewModel.onSessionChanged(state.sessionRevision, state.alerts.firstOrNull()) }
    val detectorSettingsSaver =
        remember {
            Saver<DetectorSettings, List<String>>(
                save = { listOf(it.channelName, it.comparison.name, it.threshold.toString(), it.requiredConsecutiveSamples.toString()) },
                restore = { DetectorSettings(it[0], ThresholdComparison.valueOf(it[1]), it[2].toDouble(), it[3].toInt()) },
            )
        }
    val comparisonDefaults = remember(sessionKey, state.session) { pipelineDefaults(state.session) }
    var permissiveSettings by rememberSaveable(sessionKey, stateSaver = detectorSettingsSaver) { mutableStateOf(comparisonDefaults.first) }
    var sustainedSettings by rememberSaveable(sessionKey, stateSaver = detectorSettingsSaver) { mutableStateOf(comparisonDefaults.second) }
    val pipelineResult =
        remember(state.session, permissiveSettings, sustainedSettings) {
            state.session?.let {
                PipelineComparisonEngine.compare(
                    session = it,
                    firstName = "Permissive",
                    firstSettings = permissiveSettings,
                    secondName = "Sustained",
                    secondSettings = sustainedSettings,
                )
            }
        }

    LaunchedEffect(isPlaying, playbackSpeed, replay, sonifyEnabled, arcadeSoundMuted, sonifyChannel) {
        if (!isPlaying || replay == null || replay.durationNanos <= 0L) return@LaunchedEffect
        var elapsed = replay.elapsedAtSample(currentSampleIndex)
        var sampleIndex = currentSampleIndex
        var lastSoundIndex = -1
        while (sampleIndex < replay.samples.lastIndex) {
            delay(40L)
            elapsed += (40_000_000L * playbackSpeed).toLong()
            sampleIndex = replay.sampleIndexAt(elapsed)
            if (sampleIndex != lastSoundIndex) {
                if (sonifyEnabled && !arcadeSoundMuted && !systemPrefersReducedMotion()) {
                    playReplaySignal(state.session, replay, sampleIndex, sonifyChannel)
                }
                lastSoundIndex = sampleIndex
            }
            viewModel.setPlaybackPosition(sampleIndex)
        }
        viewModel.finishPlayback()
    }

    val openFixture = {
        controller.openGeneratedFixture()
        viewModel.showSampleRecording()
    }
    val openBatteryFixture = {
        controller.openSessionBytes(SessionCodec.encode(GeneratedFixture.createLiPoBatteryVoltageSagSession()))
        viewModel.showSampleRecording()
    }
    val openHydroponicFixture = {
        controller.openSessionBytes(SessionCodec.encode(GeneratedFixture.createHydroponicPumpCycleSession()))
        viewModel.showSampleRecording()
    }
    val playPause = {
        if (replay != null) {
            viewModel.togglePlayback(replay.samples.lastIndex)
        }
    }
    val seekSample: (Int) -> Unit = { index ->
        viewModel.seekTo(index, replay?.samples?.getOrNull(index)?.sampleSequence)
    }
    val selectAlert: (DetectorAlert) -> Unit = { alert ->
        viewModel.seekTo(alert.sampleIndex, alert.sampleSequence)
    }
    val openPreparedExperiment = {
        val first = GeneratedFixture.createSession()
        val second =
            first.copy(
                sourceLabel = "Prepared sample — humid room",
                records =
                    first.records.map { record ->
                        if (record is org.numbiex.project.signal.ReadingRecord) {
                            record.copy(
                                sample =
                                    record.sample.withChannelValue(
                                        "Humidity",
                                        (record.sample.humidityPercent + 7).coerceAtMost(100).toDouble(),
                                        "%",
                                    ),
                            )
                        } else {
                            record
                        }
                    },
            )
        notebookController.createExperiment("Paired sensor sample", "A prepared two-run experiment for trying elapsed-time comparison.")
        notebookController.attachCurrentRecording("Room A", "Generated fixture baseline.", SessionCodec.encode(first))
        notebookController.attachCurrentRecording("Room B", "Same timeline with a small humidity offset.", SessionCodec.encode(second))
        viewModel.navigate("Library")
        viewModel.selectLibrarySection("Experiments")
        showExperimentNotebook = true
    }
    val openArcadeTelemetry: (ArcadeSnapshot) -> Unit = { gameRound ->
        runCatching { controller.openSessionBytes(SessionCodec.encode(gameRound.toTelemetrySession())) }
            .onSuccess {
                viewModel.navigate("Library")
                viewModel.selectLibrarySection("Recordings")
                viewModel.seekTo(0, null)
            }.onFailure { controller.reportWarning("Could not open generated game replay: ${it.message ?: "invalid game data"}") }
    }

    if (isDesktop) {
        Row(
            Modifier
                .fillMaxSize()
                .background(Night)
                .safeDrawingPadding()
                .padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            DesktopSidebar(activePage, onNavigate = { page ->
                viewModel.navigate(page)
            })
            Column(Modifier.weight(1f).fillMaxHeight()) {
                TopBar(
                    isDesktop = true,
                    activePage = activePage,
                    state = state,
                    onSettings = { viewModel.navigate("Settings") },
                    onCompare = { showPipelineLab = true },
                    onNotebook = { showExperimentNotebook = true },
                    onExport = { controller.exportCurrentSession()?.let { bytes -> onSaveSession("numbiex-session.nmbx", bytes) } },
                )
                Spacer(Modifier.height(14.dp))
                AnimatedContent(
                    targetState = activePage,
                    transitionSpec = {
                        if (systemPrefersReducedMotion()) {
                            fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                        } else {
                            (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 36 }) togetherWith fadeOut(tween(120))
                        }
                    },
                    label = "desktop page transition",
                ) { page ->
                    when (page) {
                        "Home" -> {
                            HomeLanding(
                                state = state,
                                experimentCount = notebookState.experiments.size,
                                isDesktop = true,
                                onTrySample = { openFixture() },
                                onTryBatterySample = { openBatteryFixture() },
                                onTryHydroponicSample = { openHydroponicFixture() },
                                onConnect = { viewModel.navigate("Devices") },
                                onOpenRecording = {
                                    onImportSession()
                                    viewModel.navigate("Library")
                                    viewModel.selectLibrarySection("Recordings")
                                },
                                onShowRecent = {
                                    viewModel.navigate("Library")
                                    viewModel.selectLibrarySection("Recordings")
                                },
                                onPreparedExperiment = openPreparedExperiment,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        "Devices" -> {
                            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                SerialDevicePanel(
                                    state,
                                    availablePorts,
                                    selectedPort,
                                    isConnecting,
                                    selectedBaudRate,
                                    csvPreset,
                                    onSelectPort = { selectedPort = it },
                                    onSelectBaudRate = { selectedBaudRate = it },
                                    onOpenInspector = { showSerialInspector = true },
                                    onRefreshPorts = {
                                        val previousSelection = selectedPort
                                        availablePorts = onRefreshSerialPorts().distinct().sorted()
                                        selectedPort = previousSelection?.takeIf { it in availablePorts } ?: availablePorts.firstOrNull()
                                    },
                                    onOpenFixture = openFixture,
                                    onImport = onImportSession,
                                    onConnect = {
                                        val port = selectedPort ?: return@SerialDevicePanel
                                        isConnecting = true
                                        var recordingStarted = false
                                        val selectedCsvPreset = csvPreset
                                        onConnectSerial(port, selectedBaudRate, selectedCsvPreset) { update ->
                                            if (update is SourceUpdate.Connection) {
                                                isConnecting = false
                                                if (update.connected && !recordingStarted) {
                                                    controller.beginRecording(
                                                        sourceLabel = "Serial $port — ${selectedCsvPreset?.name ?: "NMBX1"}",
                                                        timestampOrigin =
                                                            if (selectedCsvPreset == null ||
                                                                selectedCsvPreset.deviceTimeMillisColumn != null
                                                            ) {
                                                                TimestampOrigin.DEVICE_UPTIME
                                                            } else {
                                                                TimestampOrigin.HOST_ARRIVAL
                                                            },
                                                        sampleIntervalMillis = 2_000,
                                                        detectorSettings = DetectorSettings(),
                                                    )
                                                    recordingStarted = true
                                                }
                                            }
                                            controller.accept(update)
                                        }
                                    },
                                    onStop = {
                                        onDisconnectSerial()
                                        controller.finishRecording()
                                    },
                                    modifier = Modifier.width(260.dp).fillMaxHeight(),
                                )
                                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    LiveSignalPanel(
                                        isRunning = liveSource != null,
                                        simulator = liveSource as? SimulatedSignalSource,
                                        sensorNames = androidSignalSensors,
                                        onStartSimulation = { startLiveSource(SimulatedSignalSource()) },
                                        onCreateAndroidSensor = { name -> onCreateAndroidSignalSource(name)?.let(startLiveSource) },
                                        onStop = stopLiveSource,
                                        modifier = Modifier.fillMaxWidth(),
                                        showAndroidSensorStatus = false,
                                    )
                                    ReadingsCard(state, Modifier.fillMaxWidth())
                                    SerialActivityCard(state, Modifier.weight(1f).fillMaxWidth())
                                    Text(
                                        "Inspect the raw line stream before mapping channels. Apply a tested preset to record decoded values.",
                                        color = Muted,
                                        fontSize = NumbiexTypography.Label,
                                    )
                                }
                            }
                        }

                        "Library" -> {
                            Column(Modifier.fillMaxSize()) {
                                LibraryTabs(librarySection) { viewModel.selectLibrarySection(it) }
                                AnimatedContent(
                                    targetState = librarySection,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    transitionSpec = {
                                        if (systemPrefersReducedMotion()) {
                                            fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                                        } else {
                                            fadeIn(tween(140)) togetherWith fadeOut(tween(100))
                                        }
                                    },
                                    label = "desktop library tab transition",
                                ) { section ->
                                    when (section) {
                                        "Recordings" -> {
                                            if (state.session == null) {
                                                EmptyRecordings(
                                                    onTrySample = openFixture,
                                                    onImport = onImportSession,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            } else {
                                                DesktopRecordingWorkspace(
                                                    state,
                                                    replay,
                                                    currentSampleIndex,
                                                    selectedSampleSequence,
                                                    isPlaying,
                                                    playbackSpeed,
                                                    onPlayPause = playPause,
                                                    onSeek = seekSample,
                                                    onSpeedChange = viewModel::setPlaybackSpeed,
                                                    onSelectAlert = selectAlert,
                                                    sonifyEnabled = sonifyEnabled,
                                                    onSonifyChange = { sonifyEnabled = it },
                                                    channels = sonifyChannels,
                                                    selectedChannelName = sonifyChannel,
                                                    onSelectedChannel = { sonifyChannel = it },
                                                    sonificationAvailable = !arcadeSoundMuted && !systemPrefersReducedMotion(),
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            }
                                        }

                                        else -> {
                                            ExperimentLanding(
                                                count = notebookState.experiments.size,
                                                onOpenNotebook = { showExperimentNotebook = true },
                                                onCreatePrepared = openPreparedExperiment,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        "Arcade" -> {
                            ArcadeExperience(true, openArcadeTelemetry, arcadeRoomController, arcadeSoundMuted, { muted ->
                                arcadeSoundMuted =
                                    muted
                                ; onArcadeSoundMutedChange(muted)
                            }, ::playPlatformArcadeCue)
                        }

                        else -> {
                            SettingsLanding(selectedBaudRate, onBaudRateChange = {
                                selectedBaudRate = it
                            }, soundMuted = arcadeSoundMuted, onSoundMutedChange = { muted ->
                                arcadeSoundMuted =
                                    muted
                                ; onArcadeSoundMutedChange(muted)
                            }, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    } else {
        Column(
            Modifier
                .fillMaxSize()
                .background(Night)
                .safeDrawingPadding()
                .padding(14.dp),
        ) {
            TopBar(
                isDesktop = false,
                activePage = activePage,
                state = state,
                onSettings = { viewModel.navigate("Settings") },
                onCompare = { showPipelineLab = true },
                onNotebook = { showExperimentNotebook = true },
                onExport = { controller.exportCurrentSession()?.let { bytes -> onSaveSession("numbiex-session.nmbx", bytes) } },
            )
            Spacer(Modifier.height(10.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AnimatedContent(
                    targetState = activePage,
                    transitionSpec = {
                        if (systemPrefersReducedMotion()) {
                            fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                        } else {
                            (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 36 }) togetherWith fadeOut(tween(120))
                        }
                    },
                    label = "mobile page transition",
                ) { page ->
                    when (page) {
                        "Home" -> {
                            HomeLanding(
                                state = state,
                                experimentCount = notebookState.experiments.size,
                                isDesktop = false,
                                onTrySample = { openFixture() },
                                onTryBatterySample = { openBatteryFixture() },
                                onTryHydroponicSample = { openHydroponicFixture() },
                                onConnect = { viewModel.navigate("Devices") },
                                onOpenRecording = {
                                    onImportSession()
                                    viewModel.navigate("Library")
                                    viewModel.selectLibrarySection("Recordings")
                                },
                                onShowRecent = {
                                    viewModel.navigate("Library")
                                    viewModel.selectLibrarySection("Recordings")
                                },
                                onPreparedExperiment = openPreparedExperiment,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        "Devices" -> {
                            MobileDevices(
                                onOpenSample = openFixture,
                                onImport = onImportSession,
                                onImportPreset = onImportCsvPreset,
                                onGoRecordings = {
                                    viewModel.navigate("Library")
                                    viewModel.selectLibrarySection("Recordings")
                                },
                                sensorNames = androidSignalSensors,
                                isLiveSourceRunning = liveSource != null,
                                simulator = liveSource as? SimulatedSignalSource,
                                onStartSimulation = { startLiveSource(SimulatedSignalSource()) },
                                onCreateAndroidSensor = { name -> onCreateAndroidSignalSource(name)?.let(startLiveSource) },
                                onStopLiveSource = stopLiveSource,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        "Library" -> {
                            Column(Modifier.fillMaxSize()) {
                                LibraryTabs(librarySection) { viewModel.selectLibrarySection(it) }
                                AnimatedContent(
                                    targetState = librarySection,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    transitionSpec = {
                                        if (systemPrefersReducedMotion()) {
                                            fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                                        } else {
                                            fadeIn(tween(140)) togetherWith fadeOut(tween(100))
                                        }
                                    },
                                    label = "mobile library tab transition",
                                ) { section ->
                                    when (section) {
                                        "Recordings" -> {
                                            if (state.session == null) {
                                                EmptyRecordings(
                                                    onTrySample = openFixture,
                                                    onImport = onImportSession,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            } else {
                                                MobileWorkbench(
                                                    state,
                                                    replay,
                                                    currentSampleIndex,
                                                    selectedSampleSequence,
                                                    isPlaying,
                                                    playbackSpeed,
                                                    onOpenFixture = openFixture,
                                                    onImport = onImportSession,
                                                    onPlayPause = playPause,
                                                    onSeek = seekSample,
                                                    onSpeedChange = viewModel::setPlaybackSpeed,
                                                    onSelectEvent = selectAlert,
                                                    sonifyEnabled = sonifyEnabled,
                                                    onSonifyChange = { sonifyEnabled = it },
                                                    channels = sonifyChannels,
                                                    selectedChannelName = sonifyChannel,
                                                    onSelectedChannel = { sonifyChannel = it },
                                                    sonificationAvailable = !arcadeSoundMuted && !systemPrefersReducedMotion(),
                                                )
                                            }
                                        }

                                        else -> {
                                            ExperimentLanding(
                                                notebookState.experiments.size,
                                                { showExperimentNotebook = true },
                                                openPreparedExperiment,
                                                Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        "Arcade" -> {
                            ArcadeExperience(false, openArcadeTelemetry, arcadeRoomController, arcadeSoundMuted, { muted ->
                                arcadeSoundMuted =
                                    muted
                                ; onArcadeSoundMutedChange(muted)
                            }, ::playPlatformArcadeCue, arcadeJoinInvitation, onArcadeJoinInvitationConsumed)
                        }

                        else -> {
                            SettingsLanding(selectedBaudRate, { selectedBaudRate = it }, arcadeSoundMuted, { muted ->
                                arcadeSoundMuted =
                                    muted
                                ; onArcadeSoundMutedChange(muted)
                            }, Modifier.fillMaxSize())
                        }
                    }
                }
            }
            MobileNavigation(activePage, onNavigate = viewModel::navigate)
        }
    }

    if (showSerialInspector) {
        SerialInspectorDialog(
            rawFrames = state.rawFrames,
            initialPreset = csvPreset,
            exampleLines = presetExamples,
            onImport = onImportCsvPreset,
            onDismiss = { showSerialInspector = false },
            onApply = { preset, examples ->
                csvPreset = preset
                presetExamples = examples
                showSerialInspector = false
            },
            onExport = { preset, examples ->
                runCatching { CsvPresetPackageCodec.encode(CsvPresetPackageCodec.create(preset, examples)) }
                    .onSuccess { onSaveCsvPreset("numbiex-preset.nmbxp", it) }
                    .onFailure { controller.reportWarning("Could not export preset: ${it.message ?: "invalid preset"}") }
            },
        )
    }
    if (showExperimentNotebook) {
        ExperimentNotebookDialog(
            isDesktop = isDesktop,
            state = notebookState,
            currentSessionBytes = controller.recordingBytesForArchive(),
            notebookController = notebookController,
            onOpenRun = { run ->
                notebookController.recording(run)?.let { bytes ->
                    runCatching { controller.openSessionBytes(bytes) }
                        .onFailure { notebookController.report("Could not open saved run: ${it.message}") }
                }
            },
            onDismiss = { showExperimentNotebook = false },
            publishSettingsStorage = publishSettingsStorage,
        )
    }
    if (showPipelineLab && state.session != null && replay != null && pipelineResult != null) {
        PipelineLabDialog(
            isDesktop = isDesktop,
            state = state,
            replay = replay,
            result = pipelineResult,
            selectedSampleIndex = currentSampleIndex,
            selectedSequence = selectedSampleSequence,
            onDismiss = { showPipelineLab = false },
            onFirstSettingsChange = {
                permissiveSettings = it
                if (sustainedSettings.channelName != it.channelName) {
                    state.session?.let { session -> sustainedSettings = suggestedSettingsForChannel(session, it.channelName, 3) }
                }
            },
            onSecondSettingsChange = {
                sustainedSettings = it
                if (permissiveSettings.channelName != it.channelName) {
                    state.session?.let { session -> permissiveSettings = suggestedSettingsForChannel(session, it.channelName, 1) }
                }
            },
            onSelectSample = { index, sequence ->
                viewModel.seekTo(index, sequence)
            },
        )
    }
}

private fun playReplaySignal(
    session: SignalSession?,
    replay: SessionReplay,
    sampleIndex: Int,
    channelName: String,
) {
    val sample = replay.samples.getOrNull(sampleIndex) ?: return
    val sessionValue = session ?: return
    val isAlert =
        org.numbiex.project.signal
            .deriveAlerts(sessionValue)
            .any { it.sampleIndex == sampleIndex }
    if (isAlert) {
        playPlatformPcm(signalPitchPcm(1_180.0, durationMillis = 90, gain = .13))
        return
    }
    val recordIndex = sessionValue.records.indexOfFirst { it is ReadingRecord && it.sample == sample }
    if (recordIndex >= 0) {
        val previousReadingIndex = sessionValue.records.subList(0, recordIndex).indexOfLast { it is ReadingRecord }
        val start = (previousReadingIndex + 1).coerceAtLeast(0)
        if (sessionValue.records.subList(start, recordIndex).any {
                it is org.numbiex.project.signal.SequenceGap || it is org.numbiex.project.signal.DataLossMarker
            }
        ) {
            playPlatformPcm(signalPitchPcm(115.0, durationMillis = 32, gain = .08))
            return
        }
    }
    val values = replay.samples.mapNotNull { it.channelValue(channelName)?.value }
    val current = sample.channelValue(channelName)?.value ?: return
    val min = values.minOrNull() ?: current
    val max = values.maxOrNull() ?: current
    val normalized = if (max > min) ((current - min) / (max - min)).coerceIn(0.0, 1.0) else .5
    playPlatformPcm(signalPitchPcm(220.0 + normalized * 880.0, durationMillis = 55, gain = .09))
}

private fun pipelineDefaults(session: SignalSession?): Pair<DetectorSettings, DetectorSettings> {
    val channel =
        session?.let(::availableTelemetryChannels)?.firstOrNull()
            ?: TelemetryChannelValue("Temperature", 0.0, "°C")
    val values =
        session
            ?.records
            .orEmpty()
            .filterIsInstance<ReadingRecord>()
            .mapNotNull { it.sample.channelValue(channel.name)?.value }
    val suggested =
        session?.detectorSettings?.takeIf {
            it.channelName.equals(channel.name, ignoreCase = true)
        }
    val threshold =
        suggested?.threshold ?: if (channel.name == "Temperature") {
            30.0
        } else {
            val low = values.minOrNull() ?: 0.0
            val high = values.maxOrNull() ?: (low + 1.0)
            (low + high) / 2.0
        }
    val comparison = suggested?.comparison ?: ThresholdComparison.GREATER_OR_EQUAL
    return DetectorSettings(channel.name, comparison, threshold, 1) to
        DetectorSettings(channel.name, comparison, threshold, 3)
}

private fun suggestedSettingsForChannel(
    session: SignalSession,
    channelName: String,
    requiredSamples: Int,
): DetectorSettings {
    val sourceSettings = session.detectorSettings.takeIf { it.channelName.equals(channelName, ignoreCase = true) }
    val values =
        session.records
            .filterIsInstance<ReadingRecord>()
            .mapNotNull { it.sample.channelValue(channelName)?.value }
    val threshold =
        sourceSettings?.threshold ?: if (channelName.equals("Temperature", ignoreCase = true)) {
            30.0
        } else {
            val low = values.minOrNull() ?: 0.0
            val high = values.maxOrNull() ?: (low + 1.0)
            (low + high) / 2.0
        }
    return DetectorSettings(
        channelName = channelName,
        comparison = sourceSettings?.comparison ?: ThresholdComparison.GREATER_OR_EQUAL,
        threshold = threshold,
        requiredConsecutiveSamples = requiredSamples,
    )
}
