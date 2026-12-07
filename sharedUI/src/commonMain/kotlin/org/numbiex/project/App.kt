package org.numbiex.project

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.numbiex.project.arcade.ArcadeRoomController
import org.numbiex.project.signal.ExperimentNotebookStorage
import org.numbiex.project.signal.MemoryExperimentNotebookStorage
import org.numbiex.project.signal.NumericCsvPreset
import org.numbiex.project.signal.SignalSource
import org.numbiex.project.signal.SourceUpdate
import org.numbiex.project.signal.WorkbenchController
import org.numbiex.project.theme.NumbiexColors
import org.numbiex.project.theme.NumbiexTheme

internal val Ink = NumbiexColors.Ink
internal val Night = NumbiexColors.Paper
internal val Panel = NumbiexColors.Surface
internal val Muted = NumbiexColors.Muted
internal val TemperatureColor = NumbiexColors.Teal
internal val HumidityColor = NumbiexColors.Blue
internal val EventColor = NumbiexColors.Alert
private const val HOLD_MILLIS = 2200L
internal const val LOGO_LOOP_PAUSE_MILLIS = 700L

@Composable
fun App(
    isDesktop: Boolean = false,
    workbenchController: WorkbenchController? = null,
    workbenchViewModel: WorkbenchViewModel? = null,
    importedSessionBytes: ByteArray? = null,
    onImportSession: () -> Unit = {},
    onImportedSessionConsumed: () -> Unit = {},
    onSaveSession: (suggestedName: String, bytes: ByteArray) -> Unit = { _, _ -> },
    importedCsvPresetBytes: ByteArray? = null,
    onImportCsvPreset: () -> Unit = {},
    onImportedCsvPresetConsumed: () -> Unit = {},
    onSaveCsvPreset: (suggestedName: String, bytes: ByteArray) -> Unit = { _, _ -> },
    experimentNotebookStorage: ExperimentNotebookStorage = remember { MemoryExperimentNotebookStorage() },
    serialPortNames: List<String> = emptyList(),
    onRefreshSerialPorts: () -> List<String> = { serialPortNames },
    onConnectSerial: (
        portName: String,
        baudRate: Int,
        preset: NumericCsvPreset?,
        onUpdate: (SourceUpdate) -> Unit,
    ) -> Unit = { _, _, _, _ -> },
    onDisconnectSerial: () -> Unit = {},
    arcadeRoomController: ArcadeRoomController? = null,
    arcadeJoinInvitation: String? = null,
    onArcadeJoinInvitationConsumed: () -> Unit = {},
    initialArcadeSoundMuted: Boolean = false,
    onArcadeSoundMutedChange: (Boolean) -> Unit = {},
    androidSignalSensors: List<String> = emptyList(),
    onCreateAndroidSignalSource: (String) -> SignalSource? = { null },
    publishSettingsStorage: PublishSettingsStorage = remember { MemoryPublishSettingsStorage() },
) {
    val inspection = LocalInspectionMode.current
    val controller = workbenchController ?: remember { WorkbenchController() }
    val uiModel = workbenchViewModel ?: remember { WorkbenchViewModel() }
    var showSplash by rememberSaveable { mutableStateOf(!SplashPlayback.finished && !inspection) }

    LaunchedEffect(importedSessionBytes) {
        if (importedSessionBytes != null) {
            runCatching { controller.openSessionBytes(importedSessionBytes) }
                .onFailure { controller.reportWarning("Could not open session: ${it.message ?: "invalid file"}") }
            onImportedSessionConsumed()
        }
    }

    NumbiexTheme {
        if (showSplash) {
            SplashScreen {
                SplashPlayback.finished = true
                showSplash = false
            }
        } else {
            SignalWorkbench(
                controller = controller,
                viewModel = uiModel,
                isDesktop = isDesktop,
                serialPortNames = serialPortNames,
                onImportSession = onImportSession,
                onSaveSession = onSaveSession,
                importedCsvPresetBytes = importedCsvPresetBytes,
                onImportCsvPreset = onImportCsvPreset,
                onImportedCsvPresetConsumed = onImportedCsvPresetConsumed,
                onSaveCsvPreset = onSaveCsvPreset,
                experimentNotebookStorage = experimentNotebookStorage,
                onRefreshSerialPorts = onRefreshSerialPorts,
                onConnectSerial = onConnectSerial,
                onDisconnectSerial = onDisconnectSerial,
                arcadeRoomController = arcadeRoomController,
                arcadeJoinInvitation = arcadeJoinInvitation,
                onArcadeJoinInvitationConsumed = onArcadeJoinInvitationConsumed,
                initialArcadeSoundMuted = initialArcadeSoundMuted,
                onArcadeSoundMutedChange = onArcadeSoundMutedChange,
                androidSignalSensors = androidSignalSensors,
                onCreateAndroidSignalSource = onCreateAndroidSignalSource,
                publishSettingsStorage = publishSettingsStorage,
            )
        }
    }
}

@Composable
internal fun SplashScreen(onFinished: () -> Unit) {
    val timeline = remember { Animatable(SplashPlayback.elapsedSeconds) }
    val focusRequester = remember { FocusRequester() }
    var skipped by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (systemPrefersReducedMotion()) {
            timeline.snapTo(LOGO_REVEAL_SECONDS)
            SplashPlayback.elapsedSeconds = LOGO_REVEAL_SECONDS
            delay(HOLD_MILLIS)
            onFinished()
        } else {
            val start = timeline.value.coerceIn(0f, LOGO_REVEAL_SECONDS)
            if (start < LOGO_REVEAL_SECONDS) {
                timeline.animateTo(
                    LOGO_REVEAL_SECONDS,
                    tween(((LOGO_REVEAL_SECONDS - start) * 1000).toInt(), easing = LinearEasing),
                )
            }
            SplashPlayback.elapsedSeconds = LOGO_REVEAL_SECONDS
            delay(HOLD_MILLIS)
            if (!skipped) onFinished()
        }
    }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    fun skip() {
        skipped = true
        SplashPlayback.elapsedSeconds = LOGO_REVEAL_SECONDS
        SplashPlayback.finished = true
        onFinished()
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent {
                if (it.type == KeyEventType.KeyUp && (it.key == Key.Enter || it.key == Key.Escape)) {
                    skip()
                    true
                } else {
                    false
                }
            }.clickable { skip() },
        contentAlignment = Alignment.Center,
    ) {
        val logoWidth = minOf(maxWidth * .82f, maxHeight * .72f, 820.dp)
        NumbiexLogo(Modifier.width(logoWidth), timeline.value, ink = LogoInk)
    }
}

private object SplashPlayback {
    var finished = false
    var elapsedSeconds = 0f
}
