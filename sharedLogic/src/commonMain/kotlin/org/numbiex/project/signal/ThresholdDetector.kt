package org.numbiex.project.signal

/** Equality meets the threshold. A sustained run fires once, and rearms below threshold. */
class ThresholdDetector(
    private val settings: DetectorSettings,
) {
    private var consecutiveSamples = 0
    private var alertActive = false

    init {
        require(settings.requiredConsecutiveSamples > 0)
    }

    fun accept(
        sample: SensorSample,
        sampleIndex: Int,
    ): DetectorAlert? {
        if (!sample.isValid()) {
            reset()
            return null
        }
        val reading = sample.channelValue(settings.channelName)
        if (reading == null || !settings.comparison.matches(reading.value, settings.threshold)) {
            reset()
            return null
        }
        consecutiveSamples += 1
        if (!alertActive && consecutiveSamples >= settings.requiredConsecutiveSamples) {
            alertActive = true
            return DetectorAlert(
                sampleIndex = sampleIndex,
                sampleSequence = sample.sampleSequence,
                capturedAtNanos = sample.capturedAtNanos,
                temperatureCelsius = sample.temperatureCelsius,
                channelName = reading.name,
                value = reading.value,
                unit = reading.unit,
                comparison = settings.comparison,
            )
        }
        return null
    }

    /** A missing reading breaks a consecutive run and permits a later alert to fire. */
    fun reset() {
        consecutiveSamples = 0
        alertActive = false
    }
}

fun deriveAlerts(session: SignalSession): List<DetectorAlert> {
    val detector = ThresholdDetector(session.detectorSettings)
    val alerts = mutableListOf<DetectorAlert>()
    var sampleIndex = 0
    var previousSequence: Long? = null

    session.records.forEach { record ->
        when (record) {
            is SequenceGap -> {
                detector.reset()
                previousSequence = record.nextSequence - 1
            }

            is DataLossMarker -> {
                detector.reset()
            }

            is ReadingRecord -> {
                val sample = record.sample
                if (previousSequence?.let { sample.sampleSequence != it + 1L } == true) {
                    detector.reset()
                }
                detector.accept(sample, sampleIndex)?.let(alerts::add)
                previousSequence = sample.sampleSequence
                sampleIndex += 1
            }
        }
    }
    return alerts
}
