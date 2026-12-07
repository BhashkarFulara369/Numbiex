package org.numbiex.project.signal

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SessionReplayJvmTest {
    @Test
    fun malformedSerialInputIsSavedAsLossAndBreaksReplayContinuity() =
        runBlocking {
            val controller = WorkbenchController()
            controller.beginRecording("test serial", TimestampOrigin.DEVICE_UPTIME, 2_000, GeneratedFixture.settings)
            controller.accept(SourceUpdate.Reading(sample(0, 30)))
            controller.accept(SourceUpdate.Reading(sample(1, 31)))
            controller.accept(SourceUpdate.MalformedFrame("CRC mismatch"))
            controller.accept(SourceUpdate.Reading(sample(2, 32)))
            controller.finishRecording()

            val session = controller.state.value.session!!
            assertTrue(session.records.any { it is DataLossMarker })
            assertTrue(deriveAlerts(session).isEmpty())
            assertEquals(session, SessionCodec.decode(SessionCodec.encode(session)).session)

            val replayUpdates = mutableListOf<SourceUpdate>()
            SessionSampleSource(session).collect { replayUpdates += it }
            assertTrue(replayUpdates.any { it is SourceUpdate.MalformedFrame })
        }

    private fun sample(
        sequence: Long,
        temperature: Int,
    ) = SensorSample(sequence, sequence * 2_000_000_000L, temperature, 45)
}
