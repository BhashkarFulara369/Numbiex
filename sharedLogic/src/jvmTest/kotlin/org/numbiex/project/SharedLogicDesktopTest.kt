package org.numbiex.project

import org.numbiex.project.signal.DetectorSettings
import org.numbiex.project.signal.GeneratedFixture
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

class SharedLogicDesktopTest {
    @Test
    fun fixtureSessionCodecPreservesDesktopCompatibleReadings() {
        val original = GeneratedFixture.createSession()
        val decoded = SessionCodec.decode(SessionCodec.encode(original)).session

        assertEquals(original.sourceLabel, decoded.sourceLabel)
        assertEquals(
            original.records.filterIsInstance<ReadingRecord>().map {
                it.sample
            },
            decoded.records.filterIsInstance<ReadingRecord>().map { it.sample },
        )
    }

    @Test
    fun desktopJvmSmokeRoundTripsAndDetectsFractionalVoltage() {
        val session =
            SignalSession(
                "Desktop voltage",
                TimestampOrigin.RECORDING_START,
                250,
                DetectorSettings("Battery voltage", ThresholdComparison.LESS_OR_EQUAL, 3.4, 1),
                listOf(ReadingRecord(SensorSample(12, 4_000_000L, channels = listOf(TelemetryChannelValue("Battery voltage", 3.35, "V"))))),
            )
        val decoded = SessionCodec.decode(SessionCodec.encode(session))
        val sample = (decoded.session.records.single() as ReadingRecord).sample
        val detector = ThresholdDetector(decoded.session.detectorSettings)

        assertEquals("verified", decoded.integrity.name.lowercase())
        assertEquals(3.35, sample.channelValue("Battery voltage")?.value)
        assertEquals(3.35, detector.accept(sample, 0)?.value)
        assertTrue(System.getProperty("java.vm.name").orEmpty().isNotBlank())
    }
}
