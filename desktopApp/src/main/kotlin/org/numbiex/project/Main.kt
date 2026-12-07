package org.numbiex.project

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.numbiex.project.signal.ExperimentNotebookStorage
import org.numbiex.project.signal.NumericCsvPreset
import org.numbiex.project.signal.SessionCodec
import org.numbiex.project.signal.SourceUpdate
import org.numbiex.project.signal.WorkbenchController
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

fun main() =
    application {
        val arcadeRooms = remember { DesktopArcadeRoomController() }
        val controller = remember { WorkbenchController() }
        val scope = rememberCoroutineScope()
        var activeSource by remember { mutableStateOf<ArduinoSerialSource?>(null) }
        var sourceJob by remember { mutableStateOf<Job?>(null) }
        Window(
            state = rememberWindowState(size = DpSize(1240.dp, 820.dp)),
            onCloseRequest = {
                val mayClose =
                    !controller.state.value.recording ||
                        javax.swing.JOptionPane.showConfirmDialog(
                            null,
                            "A recording is active. Closing now will stop the capture and discard unsaved data. Close Numbiex?",
                            "Recording in progress",
                            javax.swing.JOptionPane.YES_NO_OPTION,
                            javax.swing.JOptionPane.WARNING_MESSAGE,
                        ) == javax.swing.JOptionPane.YES_OPTION
                if (mayClose) {
                    sourceJob?.cancel()
                    activeSource?.let { source -> runCatching { runBlocking { source.close() } } }
                    if (controller.state.value.recording) controller.finishRecording()
                    arcadeRooms.close()
                    exitApplication()
                }
            },
            title = "Numbiex — Signal Workbench",
            icon = painterResource("numbiex.png"),
        ) {
            var importedBytes by remember { mutableStateOf<ByteArray?>(null) }
            var importedCsvPresetBytes by remember { mutableStateOf<ByteArray?>(null) }
            val initialPorts =
                remember {
                    runCatching(::availableSerialPorts).getOrElse {
                        controller.reportWarning("Could not list serial ports: ${it.message ?: "port enumeration failed"}")
                        emptyList()
                    }
                }
            val notebookStorage = remember { DesktopExperimentNotebookStorage() }
            val publishSettingsStorage = remember { DesktopPublishSettingsStorage() }
            val audioPreferences =
                remember {
                    java.util.prefs.Preferences
                        .userRoot()
                        .node("org/numbiex/settings")
                }
            val workbenchUiModel = remember { WorkbenchViewModel() }

            App(
                isDesktop = true,
                workbenchController = controller,
                workbenchViewModel = workbenchUiModel,
                arcadeRoomController = arcadeRooms,
                importedSessionBytes = importedBytes,
                experimentNotebookStorage = notebookStorage,
                publishSettingsStorage = publishSettingsStorage,
                initialArcadeSoundMuted = audioPreferences.getBoolean("arcade_sound_muted", true),
                onArcadeSoundMutedChange = { muted -> audioPreferences.putBoolean("arcade_sound_muted", muted) },
                onImportSession = {
                    val chooser = sessionChooser()
                    if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                        runCatching { chooser.selectedFile.readBytes().also(SessionCodec::decode) }
                            .onSuccess { importedBytes = it }
                            .onFailure { reportFileError(controller, "Could not open recording", it) }
                    }
                },
                onImportedSessionConsumed = { importedBytes = null },
                importedCsvPresetBytes = importedCsvPresetBytes,
                onImportCsvPreset = {
                    val chooser = presetChooser()
                    if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                        runCatching {
                            chooser.selectedFile.readBytes().also { bytes ->
                                org.numbiex.project.signal.CsvPresetPackageCodec
                                    .decode(bytes)
                            }
                        }.onSuccess { importedCsvPresetBytes = it }
                            .onFailure { reportFileError(controller, "Could not open CSV preset", it) }
                    }
                },
                onImportedCsvPresetConsumed = { importedCsvPresetBytes = null },
                onSaveCsvPreset = { suggestedName, bytes ->
                    val chooser = presetChooser().apply { selectedFile = File(suggestedName) }
                    if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                        val selected = chooser.selectedFile
                        val destination =
                            if (selected.extension.equals("nmbxp", ignoreCase = true)) {
                                selected
                            } else {
                                File(selected.parentFile, "${selected.nameWithoutExtension}.nmbxp")
                            }
                        runCatching {
                            destination.writeBytes(
                                bytes,
                            )
                        }.onFailure { reportFileError(controller, "Could not save CSV preset", it) }
                    }
                },
                onSaveSession = { suggestedName, bytes ->
                    val chooser = sessionChooser().apply { selectedFile = File(suggestedName) }
                    if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                        val selected = chooser.selectedFile
                        val destination =
                            if (selected.extension.equals("nmbx", ignoreCase = true)) {
                                selected
                            } else {
                                File(selected.parentFile, "${selected.nameWithoutExtension}.nmbx")
                            }
                        runCatching {
                            destination.writeBytes(
                                bytes,
                            )
                        }.onFailure { reportFileError(controller, "Could not save recording", it) }
                    }
                },
                serialPortNames = initialPorts,
                onRefreshSerialPorts = {
                    runCatching(::availableSerialPorts).getOrElse {
                        controller.reportWarning("Could not refresh serial ports: ${it.message ?: "port enumeration failed"}")
                        emptyList()
                    }
                },
                onConnectSerial = { portName, baudRate, preset, onUpdate ->
                    val previousSource = activeSource
                    sourceJob?.cancel()
                    val source = ArduinoSerialSource(portName, baudRate, preset)
                    activeSource = source
                    sourceJob =
                        scope.launch {
                            runCatching { previousSource?.close() }
                            try {
                                source.collect { update ->
                                    withContext(Dispatchers.Main.immediate) { onUpdate(update) }
                                }
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                withContext(Dispatchers.Main.immediate) {
                                    controller.accept(SourceUpdate.Connection(false, "Serial connection stopped after an error"))
                                    controller.reportWarning(
                                        "Serial connection on $portName failed: ${failure.message ?: "port could not be read"}",
                                    )
                                }
                            } finally {
                                runCatching { source.close() }
                                if (activeSource === source) activeSource = null
                            }
                        }
                },
                onDisconnectSerial = {
                    val source = activeSource
                    if (source != null) scope.launch { source.close() }
                    sourceJob?.cancel()
                    activeSource = null
                    sourceJob = null
                },
            )
        }
    }

private fun reportFileError(
    controller: WorkbenchController,
    title: String,
    failure: Throwable,
) {
    controller.reportWarning("$title: ${failure.message ?: "file access failed"}")
    javax.swing.JOptionPane.showMessageDialog(
        null,
        failure.message ?: "The file could not be processed.",
        title,
        javax.swing.JOptionPane.ERROR_MESSAGE,
    )
}

private class DesktopExperimentNotebookStorage : ExperimentNotebookStorage {
    private val directory = File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "Numbiex/notebook")

    override fun loadIndex(): ByteArray? = File(directory, "experiments.nbnb").takeIf(File::isFile)?.readBytes()

    override fun saveIndex(bytes: ByteArray) {
        directory.mkdirs()
        val temporary = File(directory, "experiments.nbnb.tmp")
        val destination = File(directory, "experiments.nbnb")
        temporary.writeBytes(bytes)
        try {
            java.nio.file.Files.move(
                temporary.toPath(),
                destination.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: Exception) {
            java.nio.file.Files
                .move(temporary.toPath(), destination.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
    }

    override fun saveRecording(
        fileName: String,
        bytes: ByteArray,
    ) {
        requireSafeNotebookName(fileName)
        directory.mkdirs()
        File(directory, fileName).writeBytes(bytes)
    }

    override fun loadRecording(fileName: String): ByteArray? {
        requireSafeNotebookName(fileName)
        return File(directory, fileName).takeIf(File::isFile)?.readBytes()
    }
}

private fun requireSafeNotebookName(name: String) {
    require(name.matches(Regex("[a-f0-9]{32}\\.nmbx"))) { "Invalid notebook recording name" }
}

private fun sessionChooser() =
    JFileChooser().apply {
        dialogTitle = "Numbiex session"
        fileFilter = FileNameExtensionFilter("Numbiex session (*.nmbx)", "nmbx")
    }

private fun presetChooser() =
    JFileChooser().apply {
        dialogTitle = "Numbiex CSV preset"
        fileFilter = FileNameExtensionFilter("Numbiex CSV preset (*.nmbxp)", "nmbxp")
    }
