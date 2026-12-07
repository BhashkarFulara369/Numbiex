package org.numbiex.project.signal

private val LEGACY_SESSION_MAGIC = byteArrayOf(78, 85, 77, 66, 73, 69, 88, 49) // NUMBIEX1
private val SESSION_MAGIC = byteArrayOf(78, 85, 77, 66, 73, 69, 88, 50) // NUMBIEX2
private val CHANNEL_SESSION_MAGIC = byteArrayOf(78, 85, 77, 66, 73, 69, 88, 51) // NUMBIEX3
private val FOOTER_MAGIC = byteArrayOf(69, 78, 68, 33) // END!
private const val READING_TAG = 1
private const val GAP_TAG = 2
private const val DATA_LOSS_TAG = 3
private const val READING_BYTES = 25
private const val GAP_BYTES = 29
private const val MAX_LABEL_BYTES = 1024
private const val MAX_RECORDS = 1_000_000
private const val MAX_CHANNELS_PER_SAMPLE = 16
private const val MAX_CHANNEL_NAME_BYTES = 160
private const val MAX_CHANNEL_UNIT_BYTES = 64

enum class SessionIntegrity { VERIFIED, RECOVERED, CORRUPTED }

data class SessionDecodeResult(
    val session: SignalSession,
    val warnings: List<String>,
    val integrity: SessionIntegrity,
)

class SessionFormatException(
    message: String,
) : IllegalArgumentException(message)

/** Versioned, big-endian, self-contained session format. Incomplete files recover complete records. */
object SessionCodec {
    fun encode(session: SignalSession): ByteArray {
        require(session.records.size <= MAX_RECORDS)
        val label = session.sourceLabel.encodeToByteArray()
        require(label.size <= MAX_LABEL_BYTES)
        val hasArbitraryChannels =
            session.records.filterIsInstance<ReadingRecord>().any { record ->
                record.sample.channels.any { channel -> !channelIsLegacyProjection(channel, record.sample) }
            }
        val requiresExtendedSettings = !session.detectorSettings.isLegacyRepresentable()
        val hasChannels = hasArbitraryChannels || requiresExtendedSettings
        val writer = ByteWriter()
        writer.bytes(if (hasChannels) CHANNEL_SESSION_MAGIC else SESSION_MAGIC)
        writer.byte(session.timestampOrigin.ordinal)
        writer.byte(if (session.generatedData) 1 else 0)
        writer.int(session.sampleIntervalMillis)
        val legacyThreshold =
            session.detectorSettings
                .takeIf {
                    canonicalTelemetryChannel(it.channelName) == "Temperature" &&
                        it.comparison == ThresholdComparison.GREATER_OR_EQUAL &&
                        it.threshold.isFinite() && it.threshold % 1.0 == 0.0 &&
                        it.threshold >= Int.MIN_VALUE.toDouble() && it.threshold <= Int.MAX_VALUE.toDouble()
                }?.threshold
                ?.toInt() ?: 30
        writer.int(legacyThreshold)
        writer.int(session.detectorSettings.requiredConsecutiveSamples)
        writer.int(session.records.size)
        writer.short(label.size)
        writer.bytes(label)
        val settingsMetadata = if (requiresExtendedSettings) listOf(encodeSettingsMetadata(session.detectorSettings)) else emptyList()
        val history =
            (
                session.integrityHistory.ifEmpty {
                    if (session.complete) emptyList() else listOf("Original capture is incomplete; this export has no completion checksum")
                }
            ).filterNot { it.startsWith(SETTINGS_METADATA_PREFIX) }.take(if (settingsMetadata.isEmpty()) 16 else 15) + settingsMetadata
        writer.short(history.size)
        history.forEach { note ->
            val encoded = note.take(1024).encodeToByteArray()
            writer.short(encoded.size)
            writer.bytes(encoded)
        }
        session.records.forEach { record ->
            when (record) {
                is ReadingRecord -> {
                    require(record.sample.channels.size <= MAX_CHANNELS_PER_SAMPLE)
                    writer.byte(READING_TAG)
                    writer.long(record.sample.sampleSequence)
                    writer.long(record.sample.capturedAtNanos)
                    writer.int(record.sample.temperatureCelsius)
                    writer.int(record.sample.humidityPercent)
                    if (hasChannels) {
                        writer.short(record.sample.channels.size)
                        record.sample.channels.forEach { channel ->
                            val name = channel.name.encodeToByteArray()
                            val unit = channel.unit.encodeToByteArray()
                            require(name.size in 1..MAX_CHANNEL_NAME_BYTES && unit.size <= MAX_CHANNEL_UNIT_BYTES)
                            require(channel.value.isFinite())
                            writer.short(name.size)
                            writer.bytes(name)
                            writer.short(unit.size)
                            writer.bytes(unit)
                            writer.long(channel.value.toBits())
                        }
                    }
                }

                is SequenceGap -> {
                    writer.byte(GAP_TAG)
                    writer.long(record.firstMissingSequence)
                    writer.int(record.missingSampleCount)
                    writer.long(record.nextSequence)
                    writer.long(record.capturedAtNanos)
                }

                is DataLossMarker -> {
                    val reason = record.reason.take(256).encodeToByteArray()
                    writer.byte(DATA_LOSS_TAG)
                    writer.long(record.afterSequence ?: -1L)
                    writer.long(record.capturedAtNanos ?: -1L)
                    writer.short(reason.size)
                    writer.bytes(reason)
                }
            }
        }
        val body = writer.toByteArray()
        if (session.complete) {
            writer.bytes(FOOTER_MAGIC)
            writer.int(session.records.size)
            writer.int(crc32(body))
        }
        return writer.toByteArray()
    }

    fun decode(bytes: ByteArray): SessionDecodeResult {
        val reader = ByteReader(bytes)
        if (bytes.size < SESSION_MAGIC.size) throw SessionFormatException("Not a Numbiex session")
        val magic = reader.readBytes(SESSION_MAGIC.size)
        val hasChannels = magic.contentEquals(CHANNEL_SESSION_MAGIC)
        val hasIntegrityHistory = magic.contentEquals(SESSION_MAGIC) || hasChannels
        if (!hasIntegrityHistory && !magic.contentEquals(LEGACY_SESSION_MAGIC)) {
            throw SessionFormatException("Not a Numbiex session")
        }
        val timestampOrigin =
            TimestampOrigin.entries.getOrNull(reader.readUnsignedByte())
                ?: throw SessionFormatException("Unknown timestamp origin")
        val generatedData = reader.readUnsignedByte() == 1
        val sampleIntervalMillis = reader.readInt()
        val threshold = reader.readInt()
        val consecutive = reader.readInt()
        val expectedRecordCount = reader.readInt()
        val labelLength = reader.readUnsignedShort()
        if (labelLength > MAX_LABEL_BYTES || expectedRecordCount !in 0..MAX_RECORDS || consecutive < 1) {
            throw SessionFormatException("Invalid session header")
        }
        val sourceLabel = reader.readBytes(labelLength).decodeToString()
        val encodedHistory =
            if (hasIntegrityHistory) {
                val noteCount = reader.readUnsignedShort()
                if (noteCount > 16) throw SessionFormatException("Too many integrity history notes")
                List(noteCount) {
                    val noteLength = reader.readUnsignedShort()
                    if (noteLength > 1024) throw SessionFormatException("Invalid integrity history note")
                    reader.readBytes(noteLength).decodeToString()
                }
            } else {
                emptyList()
            }
        val settings =
            encodedHistory.firstNotNullOfOrNull(::decodeSettingsMetadata)
                ?: DetectorSettings(threshold, consecutive)
        val integrityHistory = encodedHistory.filterNot { it.startsWith(SETTINGS_METADATA_PREFIX) }
        val records = ArrayList<SessionRecord>(minOf(expectedRecordCount, 4096))
        val warnings = mutableListOf<String>()
        var complete = false
        var footerFound = false
        var corrupted = false

        while (reader.remaining > 0) {
            if (reader.remaining < FOOTER_MAGIC.size &&
                reader.nextBytes(reader.remaining).contentEquals(FOOTER_MAGIC.copyOfRange(0, reader.remaining))
            ) {
                warnings += "Session footer is truncated"
                break
            }
            if (reader.remaining >= 4 && reader.nextBytes(4).contentEquals(FOOTER_MAGIC)) {
                reader.skip(4)
                if (reader.remaining < 8) {
                    warnings += "Session footer is truncated"
                    break
                }
                val footerCount = reader.readInt()
                val expectedCrc = reader.readInt()
                footerFound = true
                val bodyEnd = reader.position - 12
                complete = footerCount == records.size &&
                    footerCount == expectedRecordCount &&
                    expectedCrc == crc32(bytes.copyOfRange(0, bodyEnd)) &&
                    reader.remaining == 0
                if (!complete && reader.remaining == 0) {
                    corrupted = true
                    warnings += "Session footer count or checksum does not match"
                } else if (reader.remaining != 0) {
                    corrupted = true
                    warnings += "Unexpected data follows the session footer"
                }
                break
            }
            val tag = reader.readUnsignedByte()
            when (tag) {
                READING_TAG -> {
                    if (reader.remaining < READING_BYTES - 1) {
                        warnings += "Truncated sample record; complete records were recovered"
                        break
                    }
                    val sampleSequence = reader.readLong()
                    val capturedAtNanos = reader.readLong()
                    val temperatureCelsius = reader.readInt()
                    val humidityPercent = reader.readInt()
                    val decodedChannels =
                        try {
                            if (hasChannels) {
                                val channelCount = reader.readUnsignedShort()
                                if (channelCount > MAX_CHANNELS_PER_SAMPLE) throw SessionFormatException("Too many channels in sample")
                                List(channelCount) {
                                    val nameLength = reader.readUnsignedShort()
                                    if (nameLength !in 1..MAX_CHANNEL_NAME_BYTES) throw SessionFormatException("Invalid channel name")
                                    val name = reader.readBytes(nameLength).decodeToString()
                                    val unitLength = reader.readUnsignedShort()
                                    if (unitLength > MAX_CHANNEL_UNIT_BYTES) throw SessionFormatException("Invalid channel unit")
                                    val unit = reader.readBytes(unitLength).decodeToString()
                                    val value = Double.fromBits(reader.readLong())
                                    TelemetryChannelValue(name, value, unit)
                                }
                            } else {
                                emptyList()
                            }
                        } catch (truncated: SessionFormatException) {
                            if (truncated.message != "Truncated session header") throw truncated
                            warnings += "Truncated sample channel data; complete records were recovered"
                            break
                        }
                    if (!hasChannels && (temperatureCelsius !in -40..85 || humidityPercent !in 0..100)) {
                        corrupted = true
                        warnings += "Invalid legacy sensor sample; complete records before it were recovered"
                        break
                    }
                    val channels =
                        decodedChannels.ifEmpty {
                            buildList {
                                if (temperatureCelsius in
                                    -40..85
                                ) {
                                    add(TelemetryChannelValue("Temperature", temperatureCelsius.toDouble(), "°C"))
                                }
                                if (humidityPercent in 0..100) add(TelemetryChannelValue("Humidity", humidityPercent.toDouble(), "%"))
                            }
                        }
                    val sample = SensorSample(sampleSequence, capturedAtNanos, temperatureCelsius, humidityPercent, channels)
                    if (!sample.isValid()) {
                        corrupted = true
                        warnings += "Invalid sensor sample; complete records before it were recovered"
                        break
                    }
                    records += ReadingRecord(sample)
                }

                GAP_TAG -> {
                    if (reader.remaining < GAP_BYTES - 1) {
                        warnings += "Truncated gap record; complete records were recovered"
                        break
                    }
                    val gap =
                        SequenceGap(
                            firstMissingSequence = reader.readLong(),
                            missingSampleCount = reader.readInt(),
                            nextSequence = reader.readLong(),
                            capturedAtNanos = reader.readLong(),
                        )
                    if (gap.missingSampleCount < 1) {
                        corrupted = true
                        warnings += "Invalid gap record; complete records were recovered"
                        break
                    }
                    records += gap
                }

                DATA_LOSS_TAG -> {
                    if (reader.remaining < 18) {
                        warnings += "Truncated data-loss record; complete records were recovered"
                        break
                    }
                    val afterSequence = reader.readLong()
                    val capturedAtNanos = reader.readLong()
                    val reasonLength = reader.readUnsignedShort()
                    if (reasonLength > 1024 || reader.remaining < reasonLength) {
                        corrupted = true
                        warnings += "Invalid data-loss record; complete records were recovered"
                        break
                    }
                    records +=
                        DataLossMarker(
                            afterSequence = afterSequence.takeIf { it >= 0L },
                            capturedAtNanos = capturedAtNanos.takeIf { it >= 0L },
                            reason = reader.readBytes(reasonLength).decodeToString(),
                        )
                }

                else -> {
                    corrupted = true
                    warnings += "Unknown record tag $tag; complete records were recovered"
                    break
                }
            }
        }
        if (records.size != expectedRecordCount && warnings.isEmpty()) {
            warnings += "Session ended before all $expectedRecordCount records were read"
        }
        if (!footerFound && warnings.isEmpty()) warnings += "Session has no completion footer; recovered ${records.size} records"

        val integrity =
            when {
                complete -> SessionIntegrity.VERIFIED
                corrupted -> SessionIntegrity.CORRUPTED
                else -> SessionIntegrity.RECOVERED
            }

        return SessionDecodeResult(
            session =
                SignalSession(
                    sourceLabel = sourceLabel,
                    timestampOrigin = timestampOrigin,
                    sampleIntervalMillis = sampleIntervalMillis,
                    detectorSettings = settings,
                    records = records,
                    generatedData = generatedData,
                    complete = complete,
                    integrityHistory = integrityHistory,
                ),
            warnings = warnings,
            integrity = integrity,
        )
    }
}

private const val SETTINGS_METADATA_PREFIX = "NMBX-SETTINGS-1:"

private fun encodeSettingsMetadata(settings: DetectorSettings): String {
    val nameHex = settings.channelName.encodeToByteArray().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    return "$SETTINGS_METADATA_PREFIX$nameHex:${settings.comparison.name}:${settings.threshold.toBits().toString(
        16,
    )}:${settings.requiredConsecutiveSamples}"
}

private fun decodeSettingsMetadata(note: String): DetectorSettings? =
    runCatching {
        if (!note.startsWith(SETTINGS_METADATA_PREFIX)) return null
        val parts = note.removePrefix(SETTINGS_METADATA_PREFIX).split(':')
        require(parts.size == 4 && parts[0].length % 2 == 0)
        val nameBytes = ByteArray(parts[0].length / 2) { index -> parts[0].substring(index * 2, index * 2 + 2).toInt(16).toByte() }
        DetectorSettings(
            channelName = nameBytes.decodeToString(),
            comparison = ThresholdComparison.valueOf(parts[1]),
            threshold = Double.fromBits(parts[2].toLong(16)),
            requiredConsecutiveSamples = parts[3].toInt(),
        )
    }.getOrNull()

private fun channelIsLegacyProjection(
    channel: TelemetryChannelValue,
    sample: SensorSample,
): Boolean =
    when (canonicalTelemetryChannel(channel.name)) {
        "Temperature" -> {
            channel.unit == "°C" && channel.value == sample.temperatureCelsius.toDouble() &&
                sample.temperatureCelsius in -40..85
        }

        "Humidity" -> {
            channel.unit == "%" && channel.value == sample.humidityPercent.toDouble() && sample.humidityPercent in 0..100
        }

        else -> {
            false
        }
    }

private fun DetectorSettings.isLegacyRepresentable(): Boolean =
    canonicalTelemetryChannel(channelName) == "Temperature" &&
        comparison == ThresholdComparison.GREATER_OR_EQUAL &&
        threshold.isFinite() && threshold % 1.0 == 0.0 &&
        threshold >= Int.MIN_VALUE.toDouble() && threshold <= Int.MAX_VALUE.toDouble()

private class ByteWriter {
    private val output = ArrayList<Byte>()

    fun byte(value: Int) {
        output += value.toByte()
    }

    fun short(value: Int) {
        byte(value ushr 8)
        byte(value)
    }

    fun int(value: Int) {
        for (shift in 24 downTo 0 step 8) byte(value ushr shift)
    }

    fun long(value: Long) {
        for (shift in 56 downTo 0 step 8) byte((value ushr shift).toInt())
    }

    fun bytes(value: ByteArray) {
        value.forEach(output::add)
    }

    fun toByteArray() = ByteArray(output.size) { output[it] }
}

private class ByteReader(
    private val bytes: ByteArray,
) {
    var position: Int = 0
        private set
    val remaining get() = bytes.size - position

    fun readUnsignedByte(): Int {
        requireRemaining(1)
        return bytes[position++].toInt() and 0xff
    }

    fun readUnsignedShort(): Int = (readUnsignedByte() shl 8) or readUnsignedByte()

    fun readInt(): Int {
        var result = 0
        repeat(4) { result = (result shl 8) or readUnsignedByte() }
        return result
    }

    fun readLong(): Long {
        var result = 0L
        repeat(8) { result = (result shl 8) or readUnsignedByte().toLong() }
        return result
    }

    fun readBytes(count: Int): ByteArray {
        requireRemaining(count)
        return bytes.copyOfRange(position, position + count).also { position += count }
    }

    fun nextBytes(count: Int) = bytes.copyOfRange(position, (position + count).coerceAtMost(bytes.size))

    fun skip(count: Int) {
        requireRemaining(count)
        position += count
    }

    private fun requireRemaining(count: Int) {
        if (count < 0 || remaining < count) throw SessionFormatException("Truncated session header")
    }
}

private fun crc32(bytes: ByteArray): Int {
    var crc = -1
    bytes.forEach { value ->
        crc = crc xor (value.toInt() and 0xff)
        repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xedb88320.toInt() else crc ushr 1 }
    }
    return crc.inv()
}
