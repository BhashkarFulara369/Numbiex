package org.numbiex.project.signal

data class ThresholdPipeline(
    val name: String,
    val settings: DetectorSettings,
    val alerts: List<DetectorAlert>,
)

data class SampleComparison(
    val sampleIndex: Int,
    val sample: SensorSample,
    val firstSettings: DetectorSettings,
    val secondSettings: DetectorSettings,
    val firstAlert: DetectorAlert?,
    val secondAlert: DetectorAlert?,
) {
    val firedByBothOnThisSample: Boolean get() = firstAlert != null && secondAlert != null
}

data class ComparisonEpisode(
    val firstSampleIndex: Int,
    val lastSampleIndex: Int,
    val firstAlerts: List<DetectorAlert>,
    val secondAlerts: List<DetectorAlert>,
) {
    val firstCaught: Boolean get() = firstAlerts.isNotEmpty()
    val secondCaught: Boolean get() = secondAlerts.isNotEmpty()
}

data class PipelineComparisonResult(
    val first: ThresholdPipeline,
    val second: ThresholdPipeline,
    val sampleResults: List<SampleComparison>,
    val episodes: List<ComparisonEpisode>,
)

object PipelineComparisonEngine {
    fun compare(
        session: SignalSession,
        firstName: String,
        firstSettings: DetectorSettings,
        secondName: String,
        secondSettings: DetectorSettings,
    ): PipelineComparisonResult {
        require(firstSettings.threshold.isFinite())
        require(secondSettings.threshold.isFinite())
        require(canonicalTelemetryChannel(firstSettings.channelName) == canonicalTelemetryChannel(secondSettings.channelName)) {
            "Both rules must analyze the same channel"
        }
        require(firstSettings.requiredConsecutiveSamples > 0)
        require(secondSettings.requiredConsecutiveSamples > 0)

        val firstAlerts = deriveAlerts(session.copy(detectorSettings = firstSettings))
        val secondAlerts = deriveAlerts(session.copy(detectorSettings = secondSettings))
        val samples = session.records.filterIsInstance<ReadingRecord>().map { it.sample }
        val firstByIndex = firstAlerts.associateBy { it.sampleIndex }
        val secondByIndex = secondAlerts.associateBy { it.sampleIndex }
        val resultIndices = (firstByIndex.keys + secondByIndex.keys).sorted()
        val episodes =
            buildEpisodes(
                session,
                firstSettings,
                secondSettings,
            ).map { indices ->
                ComparisonEpisode(
                    firstSampleIndex = indices.first(),
                    lastSampleIndex = indices.last(),
                    firstAlerts = firstAlerts.filter { it.sampleIndex in indices.first()..indices.last() },
                    secondAlerts = secondAlerts.filter { it.sampleIndex in indices.first()..indices.last() },
                )
            }

        return PipelineComparisonResult(
            first = ThresholdPipeline(firstName, firstSettings, firstAlerts),
            second = ThresholdPipeline(secondName, secondSettings, secondAlerts),
            sampleResults =
                resultIndices.map { index ->
                    SampleComparison(
                        sampleIndex = index,
                        sample = samples[index],
                        firstSettings = firstSettings,
                        secondSettings = secondSettings,
                        firstAlert = firstByIndex[index],
                        secondAlert = secondByIndex[index],
                    )
                },
            episodes = episodes,
        )
    }

    private fun buildEpisodes(
        session: SignalSession,
        firstSettings: DetectorSettings,
        secondSettings: DetectorSettings,
    ): List<List<Int>> {
        val episodes = mutableListOf<List<Int>>()
        var current = mutableListOf<Int>()
        var sampleIndex = 0
        var previousSequence: Long? = null

        fun finishEpisode() {
            if (current.isNotEmpty()) episodes += current.toList()
            current = mutableListOf()
        }

        session.records.forEach { record ->
            when (record) {
                is SequenceGap -> {
                    finishEpisode()
                    previousSequence = record.nextSequence - 1L
                }

                is DataLossMarker -> {
                    finishEpisode()
                    previousSequence = null
                }

                is ReadingRecord -> {
                    val sample = record.sample
                    if (previousSequence?.let { sample.sampleSequence != it + 1L } == true) {
                        finishEpisode()
                    }
                    val firstValue = sample.channelValue(firstSettings.channelName)?.value
                    val secondValue = sample.channelValue(secondSettings.channelName)?.value
                    val isInEpisode =
                        firstValue?.let { firstSettings.comparison.matches(it, firstSettings.threshold) } == true ||
                            secondValue?.let { secondSettings.comparison.matches(it, secondSettings.threshold) } == true
                    if (!sample.isValid() || !isInEpisode) {
                        finishEpisode()
                    } else {
                        current += sampleIndex
                    }
                    previousSequence = sample.sampleSequence
                    sampleIndex++
                }
            }
        }
        finishEpisode()
        return episodes
    }
}

/** Matches the serial decoder's accepted sensor and clock domain. */
fun SensorSample.isValid(): Boolean =
    sampleSequence >= 0L && capturedAtNanos >= 0L &&
        when {
            channels.isNotEmpty() -> {
                channels.all { it.name.isNotBlank() && it.unit.isNotBlank() && it.value.isFinite() } &&
                    channels.map { canonicalTelemetryChannel(it.name).lowercase() }.distinct().size == channels.size
            }

            else -> {
                false
            }
        }

object PipelinePresets {
    val permissive = DetectorSettings(threshold = 30.0, requiredConsecutiveSamples = 1)
    val sustained = DetectorSettings(threshold = 30.0, requiredConsecutiveSamples = 3)
}
