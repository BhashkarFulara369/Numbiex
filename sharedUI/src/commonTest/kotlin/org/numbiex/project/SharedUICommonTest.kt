package org.numbiex.project

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.numbiex.project.signal.DetectorAlert

class SharedUICommonTest {

    @Test
    fun newSessionResetsReplayAndCanSelectItsFirstAlert() {
        val viewModel = WorkbenchViewModel()
        viewModel.seekTo(7, 18)
        viewModel.togglePlayback(lastIndex = 12)
        viewModel.showSampleRecording()
        viewModel.onSessionChanged(3, DetectorAlert(4, 9, 12_000, 33))

        assertEquals("Library", viewModel.state.value.activePage)
        assertEquals("Recordings", viewModel.state.value.librarySection)
        assertEquals(4, viewModel.state.value.currentSampleIndex)
        assertEquals(9, viewModel.state.value.selectedSampleSequence)
        assertEquals(false, viewModel.state.value.isPlaying)
    }

    @Test
    fun ordinarySessionChangeResetsSelectionAndPlayback() {
        val viewModel = WorkbenchViewModel()
        viewModel.seekTo(7, 18)
        viewModel.togglePlayback(lastIndex = 12)
        viewModel.onSessionChanged(4, DetectorAlert(4, 9, 12_000, 33))

        assertEquals(0, viewModel.state.value.currentSampleIndex)
        assertEquals(null, viewModel.state.value.selectedSampleSequence)
        assertEquals(false, viewModel.state.value.isPlaying)
    }

    @Test
    fun arcadeCuePcmIsGeneratedOnceByTheSharedImplementation() {
        ArcadeCue.entries.forEach { cue ->
            val first = cue.pcm()
            val second = cue.pcm()
            assertTrue(first.isNotEmpty())
            assertEquals(0, first.size % 2)
            assertTrue(first.contentEquals(second))
        }
    }
}
