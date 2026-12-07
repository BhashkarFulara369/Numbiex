package org.numbiex.project

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import org.numbiex.project.signal.ExperimentNotebookStorage
import java.io.File

class MainActivity : ComponentActivity() {
    private val workbenchHolder by lazy { ViewModelProvider(this)[WorkbenchHolder::class.java] }
    private var arcadeJoinInvitation by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.rgb(246, 244, 238), android.graphics.Color.BLACK),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.rgb(246, 244, 238), android.graphics.Color.BLACK),
        )
        super.onCreate(savedInstanceState)
        arcadeJoinInvitation = invitationFrom(intent)

        setContent {
            val context = LocalContext.current
            val availableSensors = remember(context) { AndroidSensorSource.availableSensors(context) }
            val notebookStorage = remember(context) { AndroidExperimentNotebookStorage(File(context.filesDir, "numbiex/notebook")) }
            val publishSettingsStorage = remember(context) { AndroidPublishSettingsStorage(context) }
            val audioPreferences = remember(context) { context.getSharedPreferences("numbiex_settings", MODE_PRIVATE) }
            var importedBytes by remember { mutableStateOf<ByteArray?>(null) }
            var pendingExportBytes by remember { mutableStateOf<ByteArray?>(null) }
            var importedPresetBytes by remember { mutableStateOf<ByteArray?>(null) }
            var pendingPresetBytes by remember { mutableStateOf<ByteArray?>(null) }
            val openSession =
                rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) {
                        runCatching {
                            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: error("The selected recording could not be opened")
                        }.onSuccess { importedBytes = it }
                            .onFailure {
                                workbenchHolder.controller.reportWarning(
                                    "Could not open recording: ${it.message ?: "file access failed"}",
                                )
                            }
                    }
                }
            val saveSession =
                rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
                    val bytes = pendingExportBytes
                    if (uri != null && bytes != null) {
                        runCatching {
                            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                                ?: error("Could not write the session file")
                        }.onFailure {
                            workbenchHolder.controller.reportWarning(
                                "Could not save recording: ${it.message ?: "file access failed"}",
                            )
                        }
                    }
                    pendingExportBytes = null
                }
            val openPreset =
                rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) {
                        runCatching {
                            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: error("The selected CSV preset could not be opened")
                        }.onSuccess { importedPresetBytes = it }
                            .onFailure {
                                workbenchHolder.controller.reportWarning(
                                    "Could not open CSV preset: ${it.message ?: "file access failed"}",
                                )
                            }
                    }
                }
            val savePreset =
                rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                    val bytes = pendingPresetBytes
                    if (uri != null && bytes != null) {
                        runCatching {
                            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                                ?: error("Could not write the preset file")
                        }.onFailure {
                            workbenchHolder.controller.reportWarning(
                                "Could not save CSV preset: ${it.message ?: "file access failed"}",
                            )
                        }
                    }
                    pendingPresetBytes = null
                }
            App(
                workbenchController = workbenchHolder.controller,
                workbenchViewModel = workbenchHolder.uiModel,
                arcadeRoomController = workbenchHolder.arcadeRooms,
                arcadeJoinInvitation = arcadeJoinInvitation,
                onArcadeJoinInvitationConsumed = { arcadeJoinInvitation = null },
                experimentNotebookStorage = notebookStorage,
                initialArcadeSoundMuted = audioPreferences.getBoolean("arcade_sound_muted", true),
                onArcadeSoundMutedChange = { muted -> audioPreferences.edit().putBoolean("arcade_sound_muted", muted).apply() },
                importedSessionBytes = importedBytes,
                onImportSession = { openSession.launch(arrayOf("application/octet-stream", "*/*")) },
                onImportedSessionConsumed = { importedBytes = null },
                onSaveSession = { suggestedName, bytes ->
                    pendingExportBytes = bytes
                    saveSession.launch(suggestedName)
                },
                importedCsvPresetBytes = importedPresetBytes,
                onImportCsvPreset = { openPreset.launch(arrayOf("application/json", "application/octet-stream", "*/*")) },
                onImportedCsvPresetConsumed = { importedPresetBytes = null },
                onSaveCsvPreset = { suggestedName, bytes ->
                    pendingPresetBytes = bytes
                    savePreset.launch(suggestedName)
                },
                androidSignalSensors = availableSensors.map { it.name },
                onCreateAndroidSignalSource = { name ->
                    availableSensors.firstOrNull { it.name == name }?.let { AndroidSensorSource(context, it) }
                },
                publishSettingsStorage = publishSettingsStorage,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        arcadeJoinInvitation = invitationFrom(intent)
    }

    private fun invitationFrom(intent: Intent?): String? =
        intent
            ?.data
            ?.takeIf { it.scheme == "numbiex" && it.host == "arcade" && it.path == "/join" }
            ?.getQueryParameter("invite")
            ?.takeIf(String::isNotBlank)
}

private class AndroidExperimentNotebookStorage(
    private val directory: File,
) : ExperimentNotebookStorage {
    override fun loadIndex(): ByteArray? = File(directory, "experiments.nbnb").takeIf(File::isFile)?.readBytes()

    override fun saveIndex(bytes: ByteArray) {
        directory.mkdirs()
        val temp = File(directory, "experiments.nbnb.tmp")
        temp.writeBytes(bytes)
        val target = File(directory, "experiments.nbnb")
        if (target.exists() && !target.delete()) error("Could not replace saved notebook")
        if (!temp.renameTo(target)) error("Could not save notebook index")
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

class WorkbenchHolder : ViewModel() {
    val controller =
        org.numbiex.project.signal
            .WorkbenchController()
    val uiModel = WorkbenchViewModel()
    val arcadeRooms = AndroidArcadeRoomController()

    override fun onCleared() {
        arcadeRooms.close()
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    App()
}
