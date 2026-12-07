package org.numbiex.project

import org.numbiex.project.signal.DetectorSettings
import org.numbiex.project.signal.ReadingRecord
import org.numbiex.project.signal.SensorSample
import org.numbiex.project.signal.SessionCodec
import org.numbiex.project.signal.SignalSession
import org.numbiex.project.signal.TelemetryChannelValue
import org.numbiex.project.signal.ThresholdComparison
import org.numbiex.project.signal.ThresholdDetector
import org.numbiex.project.signal.TimestampOrigin
import org.numbiex.project.signal.channelValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SharedLogicAndroidHostTest {
    @Test
    fun androidHostCodecPreservesFractionalCustomChannel() {
        val original =
            SignalSession(
                "Android host sample",
                TimestampOrigin.RECORDING_START,
                250,
                DetectorSettings(),
                listOf(ReadingRecord(SensorSample(4, 1_000_000L, 0, 0, listOf(TelemetryChannelValue("Soil moisture", 37.25, "%"))))),
            )
        val decoded = SessionCodec.decode(SessionCodec.encode(original)).session

        assertEquals(
            37.25,
            (decoded.records.single() as ReadingRecord)
                .sample.channels
                .single()
                .value,
        )
    }

    @Test
    fun androidHostSmokeRoundTripsAndDetectsLowBatteryVoltage() {
        val original =
            SignalSession(
                "Android host battery",
                TimestampOrigin.DEVICE_UPTIME,
                1_000,
                DetectorSettings("Battery voltage", ThresholdComparison.LESS_OR_EQUAL, 3.5, 1),
                listOf(ReadingRecord(SensorSample(5, 8_000_000L, channels = listOf(TelemetryChannelValue("Battery voltage", 3.42, "V"))))),
            )
        val result = SessionCodec.decode(SessionCodec.encode(original))
        val sample = (result.session.records.single() as ReadingRecord).sample

        assertEquals("verified", result.integrity.name.lowercase())
        assertEquals(3.42, sample.channelValue("Battery voltage")?.value)
        assertEquals(3.42, ThresholdDetector(result.session.detectorSettings).accept(sample, 0)?.value)
        assertTrue(System.getProperty("java.vm.name").orEmpty().isNotBlank())
    }
}
