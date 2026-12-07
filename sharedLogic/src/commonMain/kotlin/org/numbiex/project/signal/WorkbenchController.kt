package org.numbiex.project.signal

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class WorkbenchState(
    val connectionMessage: String = "Disconnected",
    val connected: Boolean = false,
    val sourceLabel: String = "No source",
    val recording: Boolean = false,
    val recordedRecordCount: Int = 0,
    val latestSample: SensorSample? = null,
    val plotSamples: List<PlotSample> = emptyList(),
    val session: SignalSession? = null,
    val alerts: List<DetectorAlert> = emptyList(),
    val warnings: List<String> = emptyList(),
    val rawFrames: List<String> = emptyList(),
    val rawByteCount: Long = 0L,
    val sessionIntegrity: SessionIntegrity? = null,
    val sessionRevision: Long = 0L,
)

/** Owns acquisition-to-recording state. Platform adapters feed decoded source updates here. */
class WorkbenchController(
    private val plotCapacity: Int = 1_200,
    private val maximumRecordedRecords: Int = 100_000,
) {
    private val mutableState = MutableStateFlow(WorkbenchState())
    val state: StateFlow<WorkbenchState> = mutableState.asStateFlow()
    private val plot = CircularSignalBuffer(plotCapacity)
    private val recordedEntries = ArrayList<SessionRecord>()
    private var recordingSourceLabel = ""
    private var recordingTimestampOrigin = TimestampOrigin.RECORDING_START
    private var recordingIntervalMillis = 2_000
    private var recordingSettings = DetectorSettings()
    private var previousSequence: Long? = null
    private var liveDetector: ThresholdDetector? = null
    private var recordedSampleCount = 0
    private var recordingTruncated = false
    private var lastPlotPublishMillis = Long.MIN_VALUE
    private var sessionRevision = 0L
    private var originalSessionBytes: ByteArray? = null

    fun openGeneratedFixture() = openSession(GeneratedFixture.createSession())

    fun openSessionBytes(bytes: ByteArray) {
        val decoded = SessionCodec.decode(bytes)
        val history =
            if (decoded.integrity == SessionIntegrity.VERIFIED || decoded.session.integrityHistory.isNotEmpty()) {
                decoded.session.integrityHistory
            } else {
                decoded.session.integrityHistory + "Imported source integrity: ${decoded.integrity.name.lowercase()}"
            }
        openSession(decoded.session.copy(integrityHistory = history), decoded.warnings, decoded.integrity)
        originalSessionBytes = bytes.copyOf()
    }

    fun openSession(
        session: SignalSession,
        warnings: List<String> = emptyList(),
        integrity: SessionIntegrity = if (session.complete) SessionIntegrity.VERIFIED else SessionIntegrity.RECOVERED,
    ) {
        originalSessionBytes = null
        sessionRevision += 1L
        recordedEntries.clear()
        plot.clear()
        session.records.forEach { record ->
            if (record is ReadingRecord) plot.append(record.sample)
        }
        mutableState.value =
            WorkbenchState(
                connectionMessage =
                    when (integrity) {
                        SessionIntegrity.VERIFIED -> "Recording verified"
                        SessionIntegrity.RECOVERED -> "Recovered incomplete recording"
                        SessionIntegrity.CORRUPTED -> "Corrupt session · recovered readable records"
                    },
                sourceLabel = session.sourceLabel,
                latestSample =
                    session.records
                        .filterIsInstance<ReadingRecord>()
                        .lastOrNull()
                        ?.sample,
                plotSamples = plot.snapshot(),
                session = session,
                alerts = deriveAlerts(session),
                warnings = warnings,
                sessionIntegrity = integrity,
                sessionRevision = sessionRevision,
            )
    }

    fun beginRecording(
        sourceLabel: String,
        timestampOrigin: TimestampOrigin,
        sampleIntervalMillis: Int,
        detectorSettings: DetectorSettings,
    ) {
        originalSessionBytes = null
        require(sampleIntervalMillis >= 1)
        recordedEntries.clear()
        plot.clear()
        previousSequence = null
        liveDetector = ThresholdDetector(detectorSettings)
        recordedSampleCount = 0
        recordingTruncated = false
        recordingSourceLabel = sourceLabel
        recordingTimestampOrigin = timestampOrigin
        recordingIntervalMillis = sampleIntervalMillis
        recordingSettings = detectorSettings
        mutableState.value =
            WorkbenchState(
                connectionMessage = "Recording from $sourceLabel",
                connected = true,
                sourceLabel = sourceLabel,
                recording = true,
            )
    }

    fun accept(update: SourceUpdate) {
        val old = mutableState.value
        when (update) {
            is SourceUpdate.BytesReceived -> {
                mutableState.value = old.copy(rawByteCount = old.rawByteCount + update.count.coerceAtLeast(0))
            }

            is SourceUpdate.RawFrame -> {
                mutableState.value = old.copy(rawFrames = (old.rawFrames + update.line).takeLast(100))
            }

            is SourceUpdate.Connection -> {
                if (!update.connected && old.recording) {
                    finishRecording()
                    mutableState.value =
                        mutableState.value.copy(
                            connectionMessage = update.message,
                            connected = false,
                        )
                } else {
                    mutableState.value =
                        old.copy(
                            connectionMessage = update.message,
                            connected = update.connected,
                        )
                }
            }

            is SourceUpdate.MalformedFrame -> {
                if (old.recording) {
                    appendRecord(DataLossMarker(previousSequence, old.latestSample?.capturedAtNanos, update.reason))
                    liveDetector?.reset()
                }
                mutableState.value =
                    mutableState.value.copy(
                        connectionMessage = update.reason,
                        recordedRecordCount = recordedEntries.size,
                        warnings = (mutableState.value.warnings + update.reason).takeLast(20),
                    )
            }

            is SourceUpdate.Gap -> {
                if (old.recording) {
                    appendRecord(update.gap)
                    liveDetector?.reset()
                }
                previousSequence = update.gap.nextSequence - 1L
                mutableState.value =
                    mutableState.value.copy(
                        connectionMessage = "Missing ${update.gap.missingSampleCount} sample(s)",
                        recordedRecordCount = recordedEntries.size,
                    )
            }

            is SourceUpdate.SensorFailure -> {
                if (old.recording) {
                    appendRecord(DataLossMarker(update.sampleSequence, update.capturedAtNanos, "Sensor failure: ${update.reason}"))
                    liveDetector?.reset()
                }
                previousSequence = update.sampleSequence
                mutableState.value =
                    mutableState.value.copy(
                        connectionMessage = "Sensor reading failed: ${update.reason}",
                        recordedRecordCount = recordedEntries.size,
                        warnings =
                            (
                                mutableState.value.warnings +
                                    "Sensor reading failed at sequence ${update.sampleSequence}: ${update.reason}"
                            ).takeLast(
                                20,
                            ),
                    )
            }

            is SourceUpdate.Reading -> {
                val displayClockMillis = update.sample.capturedAtNanos / 1_000_000L
                val prior = previousSequence
                if (old.recording && prior != null && update.sample.sampleSequence > prior + 1L) {
                    val missing = (update.sample.sampleSequence - prior - 1L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    appendRecord(
                        SequenceGap(prior + 1L, missing, update.sample.sampleSequence, update.sample.capturedAtNanos),
                    )
                    liveDetector?.reset()
                }
                if (old.recording) appendRecord(ReadingRecord(update.sample))
                val newAlert = if (old.recording) liveDetector?.accept(update.sample, recordedSampleCount) else null
                if (old.recording) recordedSampleCount++
                previousSequence = update.sample.sampleSequence
                plot.append(update.sample)
                val shouldPublishPlot =
                    lastPlotPublishMillis == Long.MIN_VALUE ||
                        displayClockMillis - lastPlotPublishMillis >= 100L
                if (shouldPublishPlot) lastPlotPublishMillis = displayClockMillis
                mutableState.value =
                    mutableState.value.copy(
                        latestSample = update.sample,
                        plotSamples = if (shouldPublishPlot) plot.snapshot() else old.plotSamples,
                        recordedRecordCount = recordedEntries.size,
                        alerts = newAlert?.let { mutableState.value.alerts + it } ?: mutableState.value.alerts,
                    )
            }
        }
    }

    fun finishRecording() {
        if (!mutableState.value.recording && !recordingTruncated) return
        val result =
            SignalSession(
                sourceLabel = recordingSourceLabel,
                timestampOrigin = recordingTimestampOrigin,
                sampleIntervalMillis = recordingIntervalMillis,
                detectorSettings = recordingSettings,
                records = recordedEntries.toList(),
                generatedData = false,
                complete = !recordingTruncated,
            )
        sessionRevision += 1L
        mutableState.value =
            mutableState.value.copy(
                recording = false,
                connectionMessage = if (recordingTruncated) "Recording reached its size limit" else "Recording saved in memory",
                session = result,
                alerts = deriveAlerts(result),
                plotSamples = plot.snapshot(),
                sessionIntegrity = if (result.complete) SessionIntegrity.VERIFIED else SessionIntegrity.RECOVERED,
                sessionRevision = sessionRevision,
            )
    }

    fun exportCurrentSession(): ByteArray? {
        val current = mutableState.value
        val session = current.session ?: return null
        if (current.sessionIntegrity == SessionIntegrity.VERIFIED) {
            originalSessionBytes?.let { return it.copyOf() }
        }
        val exportHistory =
            when (current.sessionIntegrity) {
                SessionIntegrity.RECOVERED -> session.integrityHistory + "Re-exported from an incomplete capture"
                SessionIntegrity.CORRUPTED -> session.integrityHistory + "Re-exported from a corrupted capture"
                else -> session.integrityHistory
            }.distinct().take(16)
        return SessionCodec.encode(session.copy(integrityHistory = exportHistory))
    }

    /** Notebook attachments preserve imported bytes; ordinary capture sessions use the normal encoder. */
    fun recordingBytesForArchive(): ByteArray? = originalSessionBytes?.copyOf() ?: exportCurrentSession()

    fun reportWarning(message: String) {
        mutableState.value =
            mutableState.value.copy(
                connectionMessage = message,
                warnings = (mutableState.value.warnings + message).takeLast(20),
            )
    }

    private fun appendRecord(record: SessionRecord) {
        if (recordedEntries.size >= maximumRecordedRecords) {
            recordingTruncated = true
            mutableState.value =
                mutableState.value.copy(
                    recording = false,
                    connectionMessage = "Recording stopped at the configured size limit",
                    warnings = mutableState.value.warnings + "Recording hit the $maximumRecordedRecords-record limit",
                )
            return
        }
        recordedEntries += record
    }
}
