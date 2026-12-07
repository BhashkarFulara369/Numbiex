package org.numbiex.project.signal

/**
 * Incrementally parses readings and failures from the `NMBX1` serial protocol.
 * CRC-16/CCITT-FALSE covers the ASCII payload before `*`; an oversized line is skipped to LF.
 */
class SerialFrameDecoder(
    private val maximumFrameBytes: Int = 96,
    private val onRawFrame: (String) -> Unit = {},
    private val validateProtocol: Boolean = true,
) {
    private val currentFrame = StringBuilder()
    private var droppingOversizedFrame = false
    private var expectedSequence: Long? = null

    init {
        require(maximumFrameBytes >= 32)
    }

    fun feed(
        bytes: ByteArray,
        offset: Int = 0,
        length: Int = bytes.size - offset,
    ): List<SourceUpdate> {
        require(offset >= 0 && length >= 0 && offset + length <= bytes.size)
        val updates = mutableListOf<SourceUpdate>()
        for (index in offset until offset + length) {
            val value = bytes[index].toInt() and 0xff
            if (value == '\n'.code) {
                if (droppingOversizedFrame) {
                    updates += SourceUpdate.MalformedFrame("Frame exceeded $maximumFrameBytes bytes")
                } else if (currentFrame.isNotEmpty()) {
                    updates += decodeLine(currentFrame.toString().trimEnd('\r'))
                }
                currentFrame.clear()
                droppingOversizedFrame = false
            } else if (!droppingOversizedFrame) {
                if (currentFrame.length >= maximumFrameBytes) {
                    currentFrame.clear()
                    droppingOversizedFrame = true
                } else {
                    currentFrame.append(value.toChar())
                }
            }
        }
        return updates
    }

    private fun decodeLine(line: String): List<SourceUpdate> {
        onRawFrame(line)
        if (!validateProtocol) return emptyList()
        if (line == "ERR") return listOf(SourceUpdate.MalformedFrame("Sensor failure: ERR (sequence and timestamp unavailable)"))
        val separator = line.lastIndexOf('*')
        if (separator <= 0 || separator == line.lastIndex) {
            return listOf(SourceUpdate.MalformedFrame("Missing CRC field"))
        }
        val payload = line.substring(0, separator)
        val transmittedCrc =
            line.substring(separator + 1).toIntOrNull(16)
                ?: return listOf(SourceUpdate.MalformedFrame("CRC is not hexadecimal"))
        if (transmittedCrc != crc16Ccitt(payload)) {
            return listOf(SourceUpdate.MalformedFrame("CRC mismatch"))
        }
        val fields = payload.split(',')
        if (fields[0] != "NMBX1") {
            return listOf(SourceUpdate.MalformedFrame("Unexpected frame fields or protocol version"))
        }
        val sequence = fields[1].toLongOrNull()
        val uptimeMillis = fields[2].toLongOrNull()
        if (sequence == null || uptimeMillis == null || sequence < 0L || uptimeMillis < 0L ||
            uptimeMillis > Long.MAX_VALUE / 1_000_000L
        ) {
            return listOf(SourceUpdate.MalformedFrame("Invalid sequence or device uptime"))
        }
        if (fields.size == 4 && fields[3] == "ERR") {
            val expected = expectedSequence
            if (expected != null && sequence < expected) {
                return listOf(SourceUpdate.MalformedFrame("Duplicate or out-of-order sequence $sequence"))
            }
            val result = mutableListOf<SourceUpdate>()
            if (expected != null && sequence > expected) {
                result +=
                    SourceUpdate.Gap(
                        SequenceGap(
                            expected,
                            (sequence - expected).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                            sequence,
                            uptimeMillis * 1_000_000L,
                        ),
                    )
            }
            result += SourceUpdate.SensorFailure(sequence, uptimeMillis * 1_000_000L, "ERR")
            expectedSequence = sequence + 1L
            return result
        }
        if (fields.size != 5) return listOf(SourceUpdate.MalformedFrame("Unexpected frame fields or protocol version"))
        val temperatureCelsius = fields[3].toIntOrNull()
        val humidityPercent = fields[4].toIntOrNull()
        if (temperatureCelsius == null || humidityPercent == null ||
            temperatureCelsius !in -40..85 || humidityPercent !in 0..100
        ) {
            return listOf(SourceUpdate.MalformedFrame("Reading value is outside its valid range"))
        }
        val expected = expectedSequence
        if (expected != null && sequence < expected) {
            return listOf(SourceUpdate.MalformedFrame("Duplicate or out-of-order sequence $sequence"))
        }
        val result = mutableListOf<SourceUpdate>()
        if (expected != null && sequence > expected) {
            result +=
                SourceUpdate.Gap(
                    SequenceGap(
                        firstMissingSequence = expected,
                        missingSampleCount = (sequence - expected).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                        nextSequence = sequence,
                        capturedAtNanos = uptimeMillis * 1_000_000L,
                    ),
                )
        }
        val sample =
            SensorSample(
                sampleSequence = sequence,
                capturedAtNanos = uptimeMillis * 1_000_000L,
                temperatureCelsius = temperatureCelsius,
                humidityPercent = humidityPercent,
            )
        result += SourceUpdate.Reading(sample)
        expectedSequence = sequence + 1
        return result
    }
}

/** Bounded newline framing for non-NMBX protocols; deliberately performs no CRC or protocol parsing. */
class SerialLineFramer(
    private val maximumLineBytes: Int = 512,
) {
    private val line = StringBuilder()
    private var dropping = false

    init {
        require(maximumLineBytes >= 1)
    }

    fun feed(
        bytes: ByteArray,
        offset: Int = 0,
        length: Int = bytes.size - offset,
    ): List<SourceUpdate> {
        require(offset >= 0 && length >= 0 && offset + length <= bytes.size)
        val result = mutableListOf<SourceUpdate>()
        for (index in offset until offset + length) {
            val value = bytes[index].toInt() and 0xff
            if (value == '\n'.code) {
                if (dropping) {
                    result += SourceUpdate.MalformedFrame("Frame exceeded $maximumLineBytes bytes")
                } else if (line.isNotEmpty()) {
                    result += SourceUpdate.RawFrame(line.toString().trimEnd('\r'))
                }
                line.clear()
                dropping = false
            } else if (!dropping) {
                if (line.length >= maximumLineBytes) {
                    line.clear()
                    dropping = true
                } else {
                    line.append(value.toChar())
                }
            }
        }
        return result
    }
}

fun crc16Ccitt(payload: String): Int {
    var crc = 0xffff
    payload.encodeToByteArray().forEach { byte ->
        crc = crc xor ((byte.toInt() and 0xff) shl 8)
        repeat(8) { crc = if (crc and 0x8000 != 0) ((crc shl 1) xor 0x1021) and 0xffff else (crc shl 1) and 0xffff }
    }
    return crc
}
