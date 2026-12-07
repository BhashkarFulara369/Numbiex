package org.numbiex.project

import kotlin.js.js
import kotlin.test.Test
import kotlin.test.assertEquals
import org.numbiex.project.signal.DetectorSettings
import org.numbiex.project.signal.ReadingRecord
import org.numbiex.project.signal.SensorSample
import org.numbiex.project.signal.SignalSession
import org.numbiex.project.signal.SessionCodec
import org.numbiex.project.signal.SessionIntegrity
import org.numbiex.project.signal.TelemetryChannelValue
import org.numbiex.project.signal.ThresholdComparison
import org.numbiex.project.signal.ThresholdDetector
import org.numbiex.project.signal.TimestampOrigin

class SharedLogicWebTest {

    @Test
    fun jsRuntimeRoundTripsAndDetectsNamedDoubleChannel() {
        val detectorSettings = DetectorSettings("Voltage", ThresholdComparison.GREATER_OR_EQUAL, 2.5, 1)
        val sample = SensorSample(9, 2_000L, channels = listOf(TelemetryChannelValue("Voltage", 3.3, "V")))
        val session = SignalSession("Web", TimestampOrigin.RECORDING_START, 1, detectorSettings, listOf(ReadingRecord(sample)))
        val decoded = SessionCodec.decode(SessionCodec.encode(session))
        val restoredSample = (decoded.session.records.single() as ReadingRecord).sample

        assertEquals("object", js("typeof globalThis") as String)
        assertEquals(SessionIntegrity.VERIFIED, decoded.integrity)
        assertEquals(3.3, ThresholdDetector(decoded.session.detectorSettings).accept(restoredSample, 0)?.value)
    }
}
