package org.numbiex.project.signal

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

class SessionReplay(
    private val session: SignalSession,
) {
    val samples: List<SensorSample> = session.records.mapNotNull { (it as? ReadingRecord)?.sample }
    val alerts: List<DetectorAlert> = deriveAlerts(session)
    val durationNanos: Long = if (samples.size < 2) 0L else samples.last().capturedAtNanos - samples.first().capturedAtNanos

    fun sampleIndexAt(elapsedNanos: Long): Int {
        if (samples.isEmpty()) return -1
        val target = samples.first().capturedAtNanos + elapsedNanos.coerceIn(0L, durationNanos)
        var low = 0
        var high = samples.lastIndex
        while (low < high) {
            val mid = (low + high + 1) ushr 1
            if (samples[mid].capturedAtNanos <= target) low = mid else high = mid - 1
        }
        return low
    }

    fun elapsedAtSample(sampleIndex: Int): Long {
        if (samples.isEmpty()) return 0L
        return samples[sampleIndex.coerceIn(samples.indices)].capturedAtNanos - samples.first().capturedAtNanos
    }
}

/** Replays recorded updates on a source clock; presentation speed never changes detector results. */
class SessionSampleSource(
    private val session: SignalSession,
    private val presentationSpeed: Double = 1.0,
) : SignalSource {
    override val displayName = session.sourceLabel
    private val closed = MutableStateFlow(false)

    init {
        require(presentationSpeed > 0.0)
    }

    override suspend fun collect(emit: suspend (SourceUpdate) -> Unit) {
        closed.value = false
        emit(SourceUpdate.Connection(true, displayName))
        var previousTime: Long? = null
        for (record in session.records) {
            if (closed.value) break
            val time =
                when (record) {
                    is ReadingRecord -> record.sample.capturedAtNanos
                    is SequenceGap -> record.capturedAtNanos
                    is DataLossMarker -> record.capturedAtNanos ?: previousTime ?: 0L
                }
            previousTime?.let { prior ->
                val intervalMillis = ((time - prior).coerceAtLeast(0L) / 1_000_000.0 / presentationSpeed).toLong()
                if (intervalMillis > 0L) delay(intervalMillis)
            }
            when (record) {
                is ReadingRecord -> {
                    emit(SourceUpdate.Reading(record.sample))
                }

                is SequenceGap -> {
                    emit(SourceUpdate.Gap(record))
                }

                is DataLossMarker -> {
                    if (record.reason.startsWith("Sensor failure:") && record.afterSequence != null && record.capturedAtNanos != null) {
                        emit(
                            SourceUpdate.SensorFailure(
                                record.afterSequence,
                                record.capturedAtNanos,
                                record.reason.removePrefix("Sensor failure:").trim(),
                            ),
                        )
                    } else {
                        emit(SourceUpdate.MalformedFrame(record.reason))
                    }
                }
            }
            previousTime = time
        }
        emit(SourceUpdate.Connection(false, if (closed.value) "Replay stopped" else "Replay complete"))
    }

    override suspend fun close() {
        closed.value = true
    }
}
