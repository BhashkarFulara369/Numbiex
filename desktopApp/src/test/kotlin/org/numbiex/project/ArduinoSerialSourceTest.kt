package org.numbiex.project

import org.numbiex.project.signal.CsvChannelMapping
import org.numbiex.project.signal.NumericCsvPreset
import org.numbiex.project.signal.SerialFrameDecoder
import org.numbiex.project.signal.SourceUpdate
import org.numbiex.project.signal.TelemetryChannelValue
import org.numbiex.project.signal.channelValue
import org.numbiex.project.signal.crc16Ccitt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ArduinoSerialSourceTest {
    @Test
    fun csvCaptureUsesMappedChannelsAndSequenceWithoutNmbxCrcParsing() {
        val preset =
            NumericCsvPreset(
                name = "Battery CSV",
                sequenceColumn = 0,
                deviceTimeMillisColumn = 1,
                channels = listOf(CsvChannelMapping("Voltage", "V", 2)),
            )
        val processor = ArduinoSerialFrameProcessor(preset, 5_000L, monotonicNanos = { 15_000L })
        val first = processor.feed("0,1000,4.12\n1,1500,4.08\n".encodeToByteArray())
        assertEquals(listOf("0,1000,4.12", "1,1500,4.08"), first.filterIsInstance<SourceUpdate.RawFrame>().map { it.line })
        val readings = first.filterIsInstance<SourceUpdate.Reading>().map { it.sample }
        assertEquals(listOf(0L, 1L), readings.map { it.sampleSequence })
        assertEquals(listOf(1_000_000_000L, 1_500_000_000L), readings.map { it.capturedAtNanos })
        assertEquals(TelemetryChannelValue("Voltage", 4.12, "V"), readings.first().channels.single())
        assertEquals(emptyList(), first.filterIsInstance<SourceUpdate.MalformedFrame>())
    }

    @Test
    fun nmbx1CaptureValidatesCrcAndDecodesDhtReading() {
        val payload = "NMBX1,7,2200,33,48"
        val frame = "$payload*${crc16Ccitt(payload).toString(16).uppercase().padStart(4, '0')}\n"
        val processor = ArduinoSerialFrameProcessor(null, 0L)
        val updates = processor.feed(frame.encodeToByteArray())
        assertEquals(frame.trim(), updates.filterIsInstance<SourceUpdate.RawFrame>().single().line)
        val reading = assertIs<SourceUpdate.Reading>(updates.filterIsInstance<SourceUpdate.Reading>().single())
        assertEquals(7L, reading.sample.sampleSequence)
        assertEquals(33.0, reading.sample.channelValue("Temperature")?.value)
        assertEquals(48.0, reading.sample.channelValue("Humidity")?.value)

        val corrupt = SerialFrameDecoder().feed("$payload*0000\n".encodeToByteArray()).single()
        assertIs<SourceUpdate.MalformedFrame>(corrupt)
    }
}
