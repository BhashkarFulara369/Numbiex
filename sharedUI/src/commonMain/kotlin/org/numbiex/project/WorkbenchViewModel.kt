package org.numbiex.project

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.numbiex.project.signal.DetectorAlert

data class WorkbenchUiState(
    val activePage: String = "Home",
    val librarySection: String = "Recordings",
    val currentSampleIndex: Int = 0,
    val selectedSampleSequence: Long? = null,
    val isPlaying: Boolean = false,
    val playbackSpeed: Float = 4f,
    val sessionRevision: Long = -1L,
)

/** Shared presentation state. Compose renders this state and sends user actions back as events. */
class WorkbenchViewModel {
    private val mutableState = MutableStateFlow(WorkbenchUiState())
    val state: StateFlow<WorkbenchUiState> = mutableState.asStateFlow()
    private var selectFirstAlertOnNextSession = false

    fun navigate(page: String) {
        mutableState.value = mutableState.value.copy(activePage = page)
    }

    fun selectLibrarySection(section: String) {
        mutableState.value = mutableState.value.copy(librarySection = section)
    }

    fun showSampleRecording() {
        selectFirstAlertOnNextSession = true
        mutableState.value =
            mutableState.value.copy(
                activePage = "Library",
                librarySection = "Recordings",
                isPlaying = false,
            )
    }

    fun onSessionChanged(
        revision: Long,
        firstAlert: DetectorAlert?,
    ) {
        if (mutableState.value.sessionRevision == revision) return
        val alert = if (selectFirstAlertOnNextSession) firstAlert else null
        selectFirstAlertOnNextSession = false
        mutableState.value =
            mutableState.value.copy(
                sessionRevision = revision,
                currentSampleIndex = alert?.sampleIndex ?: 0,
                selectedSampleSequence = alert?.sampleSequence,
                isPlaying = false,
            )
    }

    fun seekTo(
        index: Int,
        sequence: Long?,
    ) {
        mutableState.value =
            mutableState.value.copy(
                currentSampleIndex = index.coerceAtLeast(0),
                selectedSampleSequence = sequence,
                isPlaying = false,
            )
    }

    fun togglePlayback(lastIndex: Int) {
        val current = mutableState.value
        val index = if (!current.isPlaying && current.currentSampleIndex >= lastIndex) 0 else current.currentSampleIndex
        mutableState.value = current.copy(currentSampleIndex = index, isPlaying = !current.isPlaying)
    }

    fun setPlaybackPosition(index: Int) {
        mutableState.value = mutableState.value.copy(currentSampleIndex = index.coerceAtLeast(0))
    }

    fun finishPlayback() {
        mutableState.value = mutableState.value.copy(isPlaying = false)
    }

    fun setPlaybackSpeed(speed: Float) {
        mutableState.value = mutableState.value.copy(playbackSpeed = speed.coerceIn(0.25f, 16f))
    }
}
