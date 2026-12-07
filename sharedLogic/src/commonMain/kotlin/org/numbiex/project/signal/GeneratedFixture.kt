package org.numbiex.project.signal

object GeneratedFixture {
    const val SAMPLE_INTERVAL_MILLIS = 2_000
    val settings = DetectorSettings(temperatureThresholdCelsius = 30, requiredConsecutiveSamples = 3)

    val builtInSessions: List<SignalSession>
        get() = listOf(createSession(), createLiPoBatteryVoltageSagSession(), createHydroponicPumpCycleSession())

    fun createSession(): SignalSession {
        val entries = mutableListOf<SessionRecord>()
        val temperatures = listOf(23, 23, 24, 24, 25, 24, 38, 24, 23, 23, 24, 25, 27, 30, 31, 33)
        temperatures.forEachIndexed { index, temperature ->
            entries += ReadingRecord(sample(index.toLong(), temperature, 46 + index % 3))
        }
        entries +=
            SequenceGap(
                firstMissingSequence = 16,
                missingSampleCount = 2,
                nextSequence = 18,
                capturedAtNanos = nanosAt(18),
            )
        listOf(30, 32, 27, 31, 32, 25, 24, 23).forEachIndexed { offset, temperature ->
            val sequence = 18L + offset
            entries += ReadingRecord(sample(sequence, temperature, 49 + offset % 2))
        }
        return SignalSession(
            sourceLabel = "Generated DHT11 fixture",
            timestampOrigin = TimestampOrigin.RECORDING_START,
            sampleIntervalMillis = SAMPLE_INTERVAL_MILLIS,
            detectorSettings = settings,
            records = entries,
            generatedData = true,
        )
    }

    fun createLiPoBatteryVoltageSagSession(): SignalSession {
        val records = mutableListOf<SessionRecord>()
        val values = listOf(4.18, 4.17, 4.16, 4.15, 4.14, 4.12)
        values.forEachIndexed { index, voltage ->
            records += ReadingRecord(telemetrySample(index.toLong(), "Battery voltage" to (voltage to "V")))
        }
        records += SequenceGap(6, 2, 8, nanosAt(8))
        listOf(4.09, 3.82, 3.61, 3.48, 3.42, 3.39).forEachIndexed { offset, voltage ->
            records += ReadingRecord(telemetrySample(8L + offset, "Battery voltage" to (voltage to "V")))
        }
        return SignalSession(
            sourceLabel = "LiPo battery voltage sag",
            timestampOrigin = TimestampOrigin.RECORDING_START,
            sampleIntervalMillis = SAMPLE_INTERVAL_MILLIS,
            detectorSettings = DetectorSettings("Battery voltage", ThresholdComparison.LESS_OR_EQUAL, 3.5, 2),
            records = records,
            generatedData = true,
        )
    }

    fun createHydroponicPumpCycleSession(): SignalSession {
        val records =
            (0..17).map { index ->
                val pumpOn = index % 6 in 0..2
                val moisture =
                    when (index % 6) {
                        0 -> 41.5
                        1 -> 40.8
                        2 -> 40.2
                        3 -> 45.7
                        4 -> 48.9
                        else -> 50.1
                    }
                val channels =
                    listOf(
                        TelemetryChannelValue("Soil moisture", moisture + (index % 2) * 0.15, "%"),
                        TelemetryChannelValue("Pump current", if (pumpOn) 0.72 + (index % 2) * 0.03 else 0.04, "A"),
                        TelemetryChannelValue("Reservoir level", 78.0 - index * 0.65, "%"),
                    )
                ReadingRecord(SensorSample(index.toLong(), nanosAt(index.toLong()), channels = channels))
            }
        return SignalSession(
            sourceLabel = "Hydroponic pump cycle",
            timestampOrigin = TimestampOrigin.RECORDING_START,
            sampleIntervalMillis = SAMPLE_INTERVAL_MILLIS,
            detectorSettings = DetectorSettings("Pump current", ThresholdComparison.GREATER_OR_EQUAL, 0.5, 2),
            records = records,
            generatedData = true,
        )
    }

    private fun sample(
        sequence: Long,
        temperature: Int,
        humidity: Int,
    ) = SensorSample(
        sampleSequence = sequence,
        capturedAtNanos = nanosAt(sequence),
        temperatureCelsius = temperature,
        humidityPercent = humidity,
    )

    private fun telemetrySample(
        sequence: Long,
        channel: Pair<String, Pair<Double, String>>,
    ) = SensorSample(
        sampleSequence = sequence,
        capturedAtNanos = nanosAt(sequence),
        channels = listOf(TelemetryChannelValue(channel.first, channel.second.first, channel.second.second)),
    )

    private fun nanosAt(sequence: Long) = sequence * SAMPLE_INTERVAL_MILLIS * 1_000_000L
}
