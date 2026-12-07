package org.numbiex.project.signal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A named numeric output column in a line-delimited CSV device protocol. */
data class CsvChannelMapping(
    val name: String,
    val unit: String,
    val columnIndex: Int,
)

data class NumericCsvPreset(
    val name: String,
    val delimiter: Char = ',',
    val sequenceColumn: Int? = null,
    val deviceTimeMillisColumn: Int? = null,
    val channels: List<CsvChannelMapping>,
)

data class DecodedCsvRow(
    val sequence: Long?,
    val deviceTimeMillis: Long?,
    val channels: List<CsvChannelValue>,
)

data class CsvChannelValue(
    val name: String,
    val value: Double,
    val unit: String,
)

data class CsvPresetFailure(
    val lineIndex: Int,
    val field: String,
    val message: String,
)

data class CsvPresetEvaluation(
    val decodedRows: List<DecodedCsvRow>,
    val failure: CsvPresetFailure? = null,
) {
    val passed: Boolean get() = failure == null
}

data class CsvPresetPackage(
    val version: Int = 1,
    val preset: NumericCsvPreset,
    val exampleLines: List<String>,
    val expectedRows: List<DecodedCsvRow>,
)

object CsvPresetPackageCodec {
    fun create(
        preset: NumericCsvPreset,
        exampleLines: List<String>,
    ): CsvPresetPackage {
        val evaluation = NumericCsvPresetEngine.evaluate(preset, exampleLines)
        require(evaluation.passed) {
            val issue = evaluation.failure!!
            "Line ${issue.lineIndex}: ${issue.message}"
        }
        return CsvPresetPackage(preset = preset, exampleLines = exampleLines.toList(), expectedRows = evaluation.decodedRows)
    }

    fun encode(packageData: CsvPresetPackage): ByteArray {
        require(packageData.version == 1) { "Unsupported preset package version" }
        val validated = create(packageData.preset, packageData.exampleLines)
        require(validated.expectedRows == packageData.expectedRows) { "Expected output does not match the sample lines" }
        val preset = packageData.preset
        return buildJsonObject {
            put("format", JsonPrimitive("NumbiexCsvPreset"))
            put("version", JsonPrimitive(1))
            put("name", JsonPrimitive(preset.name))
            put("delimiter", JsonPrimitive(preset.delimiter.toString()))
            put("sequenceColumn", preset.sequenceColumn?.let(::JsonPrimitive) ?: JsonNull)
            put("deviceTimeMillisColumn", preset.deviceTimeMillisColumn?.let(::JsonPrimitive) ?: JsonNull)
            put(
                "channels",
                buildJsonArray {
                    preset.channels.forEach { channel ->
                        add(
                            buildJsonObject {
                                put("name", JsonPrimitive(channel.name))
                                put("unit", JsonPrimitive(channel.unit))
                                put("columnIndex", JsonPrimitive(channel.columnIndex))
                            },
                        )
                    }
                },
            )
            put(
                "examples",
                buildJsonArray {
                    packageData.exampleLines.forEachIndexed { index, line ->
                        add(
                            buildJsonObject {
                                put("input", JsonPrimitive(line))
                                put("expected", rowJson(packageData.expectedRows[index]))
                            },
                        )
                    }
                },
            )
        }.toString().encodeToByteArray()
    }

    fun decode(bytes: ByteArray): CsvPresetPackage {
        val root = Json.parseToJsonElement(bytes.decodeToString()).jsonObject
        require(root.getValue("format").jsonPrimitive.content == "NumbiexCsvPreset") { "Not a Numbiex CSV preset package" }
        require(root.getValue("version").jsonPrimitive.int == 1) { "Unsupported preset package version" }
        val delimiterText = root.getValue("delimiter").jsonPrimitive.content
        require(delimiterText.length == 1) { "Invalid delimiter" }
        val preset =
            NumericCsvPreset(
                name = root.getValue("name").jsonPrimitive.content,
                delimiter = delimiterText.single(),
                sequenceColumn = root["sequenceColumn"]?.takeUnless { it == JsonNull }?.jsonPrimitive?.int,
                deviceTimeMillisColumn = root["deviceTimeMillisColumn"]?.takeUnless { it == JsonNull }?.jsonPrimitive?.int,
                channels =
                    root.getValue("channels").jsonArray.map { channelJson ->
                        val channel = channelJson.jsonObject
                        CsvChannelMapping(
                            name = channel.getValue("name").jsonPrimitive.content,
                            unit = channel.getValue("unit").jsonPrimitive.content,
                            columnIndex = channel.getValue("columnIndex").jsonPrimitive.int,
                        )
                    },
            )
        val examples =
            root.getValue("examples").jsonArray.map {
                it.jsonObject
                    .getValue("input")
                    .jsonPrimitive.content
            }
        val expected = root.getValue("examples").jsonArray.map { parseRow(it.jsonObject.getValue("expected").jsonObject) }
        val packageData = CsvPresetPackage(1, preset, examples, expected)
        val actual = create(preset, examples)
        require(actual.expectedRows == expected) { "Preset test output does not match its expected values" }
        return packageData
    }

    private fun rowJson(row: DecodedCsvRow) =
        buildJsonObject {
            put("sequence", row.sequence?.let(::JsonPrimitive) ?: JsonNull)
            put("deviceTimeMillis", row.deviceTimeMillis?.let(::JsonPrimitive) ?: JsonNull)
            put(
                "channels",
                buildJsonArray {
                    row.channels.forEach { channel ->
                        add(
                            buildJsonObject {
                                put("name", JsonPrimitive(channel.name))
                                put("value", JsonPrimitive(channel.value))
                                put("unit", JsonPrimitive(channel.unit))
                            },
                        )
                    }
                },
            )
        }

    private fun parseRow(json: JsonObject) =
        DecodedCsvRow(
            sequence =
                json["sequence"]
                    ?.takeUnless { it == JsonNull }
                    ?.jsonPrimitive
                    ?.content
                    ?.toLong(),
            deviceTimeMillis =
                json["deviceTimeMillis"]
                    ?.takeUnless { it == JsonNull }
                    ?.jsonPrimitive
                    ?.content
                    ?.toLong(),
            channels =
                json.getValue("channels").jsonArray.map { channelJson ->
                    val channel = channelJson.jsonObject
                    CsvChannelValue(
                        name = channel.getValue("name").jsonPrimitive.content,
                        value = channel.getValue("value").jsonPrimitive.double,
                        unit = channel.getValue("unit").jsonPrimitive.content,
                    )
                },
        )
}

/**
 * Supports bounded, unquoted, line-delimited numeric CSV. Device timestamps are milliseconds;
 * host arrival time is supplied by the platform adapter when no timestamp column is mapped.
 */
object NumericCsvPresetEngine {
    const val MAX_LINE_LENGTH = 512
    const val MAX_COLUMNS = 32
    const val MAX_CHANNELS = 16
    const val MIN_EXAMPLE_LINES = 3
    const val MAX_EXAMPLE_LINES = 10

    fun validate(preset: NumericCsvPreset) {
        require(preset.name.isNotBlank() && preset.name.length <= 80) { "Preset name must be 1–80 characters" }
        require(preset.delimiter in listOf(',', ';', '\t')) { "Delimiter must be comma, semicolon, or tab" }
        require(preset.channels.isNotEmpty() && preset.channels.size <= MAX_CHANNELS) {
            "Map between 1 and $MAX_CHANNELS numeric channels"
        }
        val columns =
            buildList {
                preset.sequenceColumn?.let(::add)
                preset.deviceTimeMillisColumn?.let(::add)
                preset.channels.forEach { add(it.columnIndex) }
            }
        require(columns.all { it in 0 until MAX_COLUMNS }) { "Column indexes must be between 0 and ${MAX_COLUMNS - 1}" }
        require(columns.distinct().size == columns.size) { "Each sequence, time, and channel mapping must use a different column" }
        require(
            preset.channels.all { channel ->
                channel.name.isNotBlank() && channel.name.length <= 40 && channel.unit.length <= 16
            },
        ) { "Channel names must be 1–40 characters and units at most 16 characters" }
        require(
            preset.channels
                .map { it.name.trim().lowercase() }
                .distinct()
                .size == preset.channels.size,
        ) {
            "Channel names must be unique"
        }
    }

    fun decodeLine(
        preset: NumericCsvPreset,
        line: String,
    ): DecodedCsvRow {
        validate(preset)
        require(line.isNotBlank()) { "Line is empty" }
        require(line.length <= MAX_LINE_LENGTH) { "Line exceeds $MAX_LINE_LENGTH characters" }
        require('"' !in line && '\r' !in line && '\n' !in line) { "Quoted or multi-line CSV is not supported" }
        val fields = line.split(preset.delimiter)
        require(fields.size <= MAX_COLUMNS) { "Line has more than $MAX_COLUMNS columns" }
        val maximumMappedColumn =
            buildList {
                preset.sequenceColumn?.let(::add)
                preset.deviceTimeMillisColumn?.let(::add)
                preset.channels.forEach { add(it.columnIndex) }
            }.maxOrNull() ?: 0
        require(fields.size > maximumMappedColumn) { "Line is missing mapped column ${maximumMappedColumn + 1}" }

        val sequence =
            preset.sequenceColumn?.let { column ->
                fields[column].trim().toLongOrNull()?.takeIf { it >= 0L }
                    ?: throw IllegalArgumentException("Column ${column + 1} must be a non-negative integer sequence")
            }
        val deviceTime =
            preset.deviceTimeMillisColumn?.let { column ->
                fields[column].trim().toLongOrNull()?.takeIf { it >= 0L }
                    ?: throw IllegalArgumentException("Column ${column + 1} must be non-negative device time in milliseconds")
            }
        val channels =
            preset.channels.map { mapping ->
                val value =
                    fields[mapping.columnIndex].trim().toDoubleOrNull()
                        ?: throw IllegalArgumentException("Column ${mapping.columnIndex + 1} is not numeric")
                require(value.isFinite()) { "Column ${mapping.columnIndex + 1} must be finite" }
                CsvChannelValue(mapping.name.trim(), value, mapping.unit.trim())
            }
        return DecodedCsvRow(sequence, deviceTime, channels)
    }

    /** Evaluate 3–10 sample lines and report the exact one-based input line that failed. */
    fun evaluate(
        preset: NumericCsvPreset,
        lines: List<String>,
    ): CsvPresetEvaluation {
        validate(preset)
        if (lines.size !in MIN_EXAMPLE_LINES..MAX_EXAMPLE_LINES) {
            return CsvPresetEvaluation(
                emptyList(),
                CsvPresetFailure(0, "examples", "Provide $MIN_EXAMPLE_LINES–$MAX_EXAMPLE_LINES sample lines"),
            )
        }
        val rows = ArrayList<DecodedCsvRow>(lines.size)
        lines.forEachIndexed { index, line ->
            try {
                rows += decodeLine(preset, line)
            } catch (failure: IllegalArgumentException) {
                val field = failure.message?.substringBefore(" ") ?: "line"
                return CsvPresetEvaluation(emptyList(), CsvPresetFailure(index + 1, field, failure.message ?: "Invalid CSV line"))
            }
        }
        return CsvPresetEvaluation(rows)
    }
}

/** Stateful line adapter that preserves sequence gaps and distinguishes device ERR records. */
class NumericCsvStreamDecoder(
    private val preset: NumericCsvPreset,
) {
    private var previousSequence: Long? = null
    private var syntheticSequence = 0L

    init {
        NumericCsvPresetEngine.validate(preset)
    }

    fun decodeLine(
        line: String,
        hostArrivalNanos: Long,
    ): List<SourceUpdate> {
        val fields = line.split(preset.delimiter)
        val sequence =
            preset.sequenceColumn?.let { fields.getOrNull(it)?.trim()?.toLongOrNull() }
                ?: syntheticSequence
        val deviceTime = preset.deviceTimeMillisColumn?.let { fields.getOrNull(it)?.trim()?.toLongOrNull() }
        val timestampNanos =
            deviceTime?.takeIf { it >= 0 && it <= Long.MAX_VALUE / 1_000_000L }?.times(1_000_000L)
                ?: hostArrivalNanos
        val deviceError = fields.firstOrNull { it.trim().equals("ERR", ignoreCase = true) }
        if (deviceError != null) {
            val sequenceResult = sequenceUpdates(sequence, timestampNanos)
            if (sequenceResult.any { it is SourceUpdate.MalformedFrame }) return sequenceResult
            return sequenceResult + SourceUpdate.SensorFailure(sequence, timestampNanos, deviceError.trim())
        }
        val row =
            try {
                NumericCsvPresetEngine.decodeLine(preset, line)
            } catch (failure: IllegalArgumentException) {
                return listOf(SourceUpdate.MalformedFrame(failure.message ?: "Invalid CSV line"))
            }
        val safeSequence = row.sequence ?: syntheticSequence
        val safeTimestamp =
            row.deviceTimeMillis
                ?.takeIf { it <= Long.MAX_VALUE / 1_000_000L }
                ?.times(1_000_000L)
                ?: hostArrivalNanos
        val sample =
            SensorSample(
                sampleSequence = safeSequence,
                capturedAtNanos = safeTimestamp,
                channels = row.channels.map { TelemetryChannelValue(it.name, it.value, it.unit) },
            )
        return sequenceUpdates(safeSequence, safeTimestamp) + SourceUpdate.Reading(sample)
    }

    private fun sequenceUpdates(
        sequence: Long,
        timestampNanos: Long,
    ): List<SourceUpdate> {
        if (sequence < 0L ||
            sequence == Long.MAX_VALUE
        ) {
            return listOf(SourceUpdate.MalformedFrame("Sequence must be between 0 and ${Long.MAX_VALUE - 1}"))
        }
        val previous = previousSequence
        if (previous != null && sequence <= previous) {
            return listOf(SourceUpdate.MalformedFrame("Duplicate or out-of-order sequence $sequence"))
        }
        val updates = mutableListOf<SourceUpdate>()
        if (previous != null && sequence > previous + 1L) {
            val missing = (sequence - previous - 1L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            updates += SourceUpdate.Gap(SequenceGap(previous + 1L, missing, sequence, timestampNanos))
        }
        previousSequence = sequence
        syntheticSequence = sequence + 1L
        return updates
    }
}
