package org.numbiex.project

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import org.numbiex.project.signal.MemoryExperimentNotebookStorage
import org.numbiex.project.signal.WorkbenchController
import org.numbiex.project.theme.NumbiexTheme
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class WorkbenchComposeUiTest {
    @Test
    fun homeOpensSampleAndAlertRowSeeksToItsRecordedReading() =
        runComposeUiTest {
            val controller = WorkbenchController()
            val model = WorkbenchViewModel()
            setContent { NumbiexTheme { workbench(controller, model) } }

            onNodeWithText("Open sample alert").performClick()
            waitForIdle()
            onAllNodesWithText("Library").assertCountEquals(2)
            onNodeWithText("Selected — seq 15", substring = true).assertIsDisplayed()
            onNodeWithText("Sample 16 of 24 — 33.0 °C").performClick()
            waitForIdle()
            onNodeWithText("Selected — seq 15", substring = true).assertIsDisplayed()
        }

    @Test
    fun pipelineLabSwitchesBetweenPermissiveAndSustainedResults() =
        runComposeUiTest {
            val controller = WorkbenchController()
            val model = WorkbenchViewModel()
            setContent { NumbiexTheme { workbench(controller, model) } }

            onNodeWithText("Open sample alert").performClick()
            waitForIdle()
            onNodeWithText("Compare").performClick()
            waitForIdle()
            onNodeWithText("Rule comparison").assertIsDisplayed()
            onNodeWithText("Sustained — 1").performClick()
            waitForIdle()
            onNodeWithText("3 readings").assertIsDisplayed()
            onNodeWithText("Permissive — 4").performClick()
            waitForIdle()
            onNodeWithText("1 reading").assertIsDisplayed()
        }

    @Test
    fun arcadePracticeRoundReachesDebrief() =
        runComposeUiTest {
            setContent {
                NumbiexTheme {
                    ArcadeExperience(false, {}, null, true, {}, {})
                }
            }
            onNodeWithText("Play this case").performClick()
            onNodeWithText("Choose a role").performClick()
            onAllNodesWithText("Choose")[0].performClick()
            repeat(7) { onNodeWithText("Play the next moment").performClick() }
            onNodeWithText("See your round report").performClick()
            onNodeWithText("Round report — Solo practice").assertIsDisplayed()
        }

    @Composable
    private fun workbench(
        controller: WorkbenchController,
        model: WorkbenchViewModel,
    ) = SignalWorkbench(
        controller = controller,
        viewModel = model,
        isDesktop = false,
        serialPortNames = emptyList(),
        onImportSession = {},
        onSaveSession = { _, _ -> },
        importedCsvPresetBytes = null,
        onImportCsvPreset = {},
        onImportedCsvPresetConsumed = {},
        onSaveCsvPreset = { _, _ -> },
        experimentNotebookStorage = MemoryExperimentNotebookStorage(),
        onRefreshSerialPorts = { emptyList() },
        onConnectSerial = { _, _, _, _ -> },
        onDisconnectSerial = {},
        arcadeRoomController = null,
        initialArcadeSoundMuted = true,
        onArcadeSoundMutedChange = {},
        androidSignalSensors = emptyList(),
        onCreateAndroidSignalSource = { null },
        publishSettingsStorage = MemoryPublishSettingsStorage(),
    )
}
