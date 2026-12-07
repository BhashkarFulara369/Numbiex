package org.numbiex.project.arcade

import org.numbiex.project.signal.DataLossMarker
import org.numbiex.project.signal.DetectorSettings
import org.numbiex.project.signal.ReadingRecord
import org.numbiex.project.signal.SensorSample
import org.numbiex.project.signal.SequenceGap
import org.numbiex.project.signal.SessionRecord
import org.numbiex.project.signal.SignalSession
import org.numbiex.project.signal.TelemetryChannelValue
import org.numbiex.project.signal.ThresholdComparison
import org.numbiex.project.signal.TimestampOrigin

fun ArcadeSnapshot.toTelemetrySession(): SignalSession {
    val isGreenhouse = game == ArcadeGame.GREENHOUSE_SHIFT
    val history = ArcadeEngine.history(this)
    val records =
        if (isGreenhouse) {
            history.map { moment ->
                val tick = moment.tick
                ReadingRecord(
                    SensorSample(
                        sampleSequence = tick.toLong(),
                        capturedAtNanos = tick * 1_000_000_000L,
                        temperatureCelsius = moment.greenhouseTemperature.toInt(),
                        humidityPercent = if (moment.mistOn) 52 else 44,
                        channels =
                            listOf(
                                TelemetryChannelValue("Greenhouse", moment.greenhouseTemperature, "°C"),
                                TelemetryChannelValue("Primary Probe", moment.primaryTemperature, "°C"),
                                TelemetryChannelValue("Backup Probe", moment.backupTemperature, "°C"),
                                TelemetryChannelValue("Fan", if (moment.fanOn) 1.0 else 0.0, "on/off"),
                                TelemetryChannelValue("Mist", if (moment.mistOn) 1.0 else 0.0, "on/off"),
                            ),
                    ),
                )
            }
        } else {
            val packetRecords = mutableListOf<SessionRecord>()
            history.forEach { moment ->
                val lost = moment.tick in moment.lostPacketTicks
                val timestamp = moment.tick * 1_000_000_000L
                if (lost) {
                    packetRecords +=
                        SequenceGap(
                            firstMissingSequence = moment.tick.toLong(),
                            missingSampleCount = 1,
                            nextSequence = moment.tick.toLong() + 1L,
                            capturedAtNanos = timestamp,
                        )
                    packetRecords +=
                        DataLossMarker(
                            afterSequence = (moment.tick - 1).takeIf { it >= 0 }?.toLong(),
                            capturedAtNanos = timestamp,
                            reason = "Arcade packet lost at tick ${moment.tick}",
                        )
                } else {
                    packetRecords +=
                        ReadingRecord(
                            SensorSample(
                                sampleSequence = moment.tick.toLong(),
                                capturedAtNanos = timestamp,
                                temperatureCelsius = moment.greenhouseTemperature.toInt(),
                                channels =
                                    listOf(
                                        TelemetryChannelValue("Actual", moment.greenhouseTemperature, "°C"),
                                        TelemetryChannelValue(
                                            "Last Received",
                                            moment.lastReceivedTemperature ?: moment.greenhouseTemperature,
                                            "°C",
                                        ),
                                    ),
                            ),
                        )
                }
            }
            packetRecords
        }
    return SignalSession(
        sourceLabel = "Generated game data — ${if (isGreenhouse) "Greenhouse Shift" else "Packet Post"}",
        timestampOrigin = TimestampOrigin.RECORDING_START,
        sampleIntervalMillis = 1_000,
        detectorSettings =
            if (isGreenhouse) {
                DetectorSettings(
                    channelName = "Greenhouse",
                    comparison = ThresholdComparison.GREATER_OR_EQUAL,
                    threshold = 28.0,
                    requiredConsecutiveSamples = 1,
                )
            } else {
                DetectorSettings(
                    channelName = "Actual",
                    comparison = ThresholdComparison.GREATER_OR_EQUAL,
                    threshold = 30.0,
                    requiredConsecutiveSamples = 1,
                )
            },
        records = records,
        generatedData = true,
    )
}
