package org.numbiex.project.signal

import kotlin.math.roundToInt

const val MISSING_LEGACY_CHANNEL_VALUE = Int.MIN_VALUE

enum class ThresholdComparison {
    GREATER_OR_EQUAL,
    LESS_OR_EQUAL,
}

fun ThresholdComparison.matches(
    value: Double,
    threshold: Double,
): Boolean =
    when (this) {
        ThresholdComparison.GREATER_OR_EQUAL -> value >= threshold
        ThresholdComparison.LESS_OR_EQUAL -> value <= threshold
    }

val ThresholdComparison.symbol: String
    get() =
        when (this) {
            ThresholdComparison.GREATER_OR_EQUAL -> "≥"
            ThresholdComparison.LESS_OR_EQUAL -> "≤"
        }

enum class TimestampOrigin { RECORDING_START, DEVICE_UPTIME, HOST_ARRIVAL }

data class DetectorSettings(
    val channelName: String = "Temperature",
    val comparison: ThresholdComparison = ThresholdComparison.GREATER_OR_EQUAL,
    val threshold: Double = 30.0,
    val requiredConsecutiveSamples: Int = 3,
) {
    init {
        require(channelName.isNotBlank()) { "A detector channel is required" }
        require(threshold.isFinite()) { "Threshold must be finite" }
        require(requiredConsecutiveSamples > 0) { "At least one consecutive sample is required" }
    }

    /** Compatibility for callers that still describe a DHT temperature threshold. */
    constructor(temperatureThresholdCelsius: Int, requiredConsecutiveSamples: Int) : this(
        channelName = "Temperature",
        comparison = ThresholdComparison.GREATER_OR_EQUAL,
        threshold = temperatureThresholdCelsius.toDouble(),
        requiredConsecutiveSamples = requiredConsecutiveSamples,
    )

    @Deprecated("Use threshold and channelName")
    val temperatureThresholdCelsius: Int get() = threshold.roundToInt()
}

data class SensorSample(
    val sampleSequence: Long,
    val capturedAtNanos: Long,
    val temperatureCelsius: Int = MISSING_LEGACY_CHANNEL_VALUE,
    val humidityPercent: Int = MISSING_LEGACY_CHANNEL_VALUE,
    val channels: List<TelemetryChannelValue> = legacyTelemetryChannels(temperatureCelsius, humidityPercent),
)

data class TelemetryChannelValue(
    val name: String,
    val value: Double,
    val unit: String,
)

fun canonicalTelemetryChannel(name: String): String =
    when (name.trim().lowercase().filter(Char::isLetterOrDigit)) {
        "temperature", "temp", "temperaturec", "temperaturecelsius", "tempc" -> "Temperature"
        "humidity", "humiditypercent", "relativehumidity", "relativehumiditypercent", "rh" -> "Humidity"
        else -> name.trim()
    }

private fun legacyTelemetryChannels(
    temperature: Int,
    humidity: Int,
): List<TelemetryChannelValue> =
    buildList {
        if (temperature in -40..85) add(TelemetryChannelValue("Temperature", temperature.toDouble(), "°C"))
        if (humidity in 0..100) add(TelemetryChannelValue("Humidity", humidity.toDouble(), "%"))
    }

/** Channels are authoritative; legacy binary records are projected into this list at decode time. */
fun SensorSample.channelValue(channelName: String): TelemetryChannelValue? {
    val canonical = canonicalTelemetryChannel(channelName)
    return channels
        .firstOrNull { canonicalTelemetryChannel(it.name).equals(canonical, ignoreCase = true) }
        ?.takeIf { it.value.isFinite() }
        ?.copy(name = canonical)
}

fun SensorSample.withChannelValue(
    channelName: String,
    value: Double,
    unit: String,
): SensorSample {
    require(value.isFinite())
    val canonical = canonicalTelemetryChannel(channelName)
    val nextChannels =
        channels.filterNot { canonicalTelemetryChannel(it.name).equals(canonical, ignoreCase = true) } +
            TelemetryChannelValue(canonical, value, unit)
    return when (canonical) {
        "Temperature" -> {
            copy(
                temperatureCelsius = value.roundToInt().takeIf { it in -40..85 } ?: MISSING_LEGACY_CHANNEL_VALUE,
                channels = nextChannels,
            )
        }

        "Humidity" -> {
            copy(
                humidityPercent = value.roundToInt().takeIf { it in 0..100 } ?: MISSING_LEGACY_CHANNEL_VALUE,
                channels = nextChannels,
            )
        }

        else -> {
            copy(channels = nextChannels)
        }
    }
}

fun PlotSample.channelValue(channelName: String): TelemetryChannelValue? =
    channels
        .firstOrNull {
            canonicalTelemetryChannel(it.name).equals(canonicalTelemetryChannel(channelName), ignoreCase = true)
        }?.takeIf { it.value.isFinite() }

fun availableTelemetryChannels(session: SignalSession): List<TelemetryChannelValue> {
    val readings = session.records.filterIsInstance<ReadingRecord>().map { it.sample }
    val explicit =
        readings
            .flatMap { it.channels }
            .filter { it.name.isNotBlank() && it.value.isFinite() }
            .distinctBy { canonicalTelemetryChannel(it.name).lowercase() }
            .map { it.copy(name = canonicalTelemetryChannel(it.name)) }
    if (explicit.isNotEmpty()) return explicit
    val legacy =
        buildList {
            if (readings.any { it.channelValue("Temperature") != null }) add(TelemetryChannelValue("Temperature", 0.0, "°C"))
            if (readings.any { it.channelValue("Humidity") != null }) add(TelemetryChannelValue("Humidity", 0.0, "%"))
        }
    return legacy.ifEmpty {
        if (readings.isEmpty()) {
            listOf(TelemetryChannelValue("Temperature", 0.0, "°C"), TelemetryChannelValue("Humidity", 0.0, "%"))
        } else {
            emptyList()
        }
    }
}

sealed interface SessionRecord

data class ReadingRecord(
    val sample: SensorSample,
) : SessionRecord

data class SequenceGap(
    val firstMissingSequence: Long,
    val missingSampleCount: Int,
    val nextSequence: Long,
    val capturedAtNanos: Long,
) : SessionRecord

data class DataLossMarker(
    val afterSequence: Long?,
    val capturedAtNanos: Long?,
    val reason: String,
) : SessionRecord

data class SignalSession(
    val sourceLabel: String,
    val timestampOrigin: TimestampOrigin,
    val sampleIntervalMillis: Int,
    val detectorSettings: DetectorSettings,
    val records: List<SessionRecord>,
    val generatedData: Boolean = false,
    val complete: Boolean = true,
    val integrityHistory: List<String> = emptyList(),
)

data class DetectorAlert(
    val sampleIndex: Int,
    val sampleSequence: Long,
    val capturedAtNanos: Long,
    val temperatureCelsius: Int,
    val channelName: String = "Temperature",
    val value: Double = temperatureCelsius.toDouble(),
    val unit: String = "°C",
    val comparison: ThresholdComparison = ThresholdComparison.GREATER_OR_EQUAL,
)

sealed interface SourceUpdate {
    data class Reading(
        val sample: SensorSample,
    ) : SourceUpdate

    data class RawFrame(
        val line: String,
    ) : SourceUpdate

    data class BytesReceived(
        val count: Int,
    ) : SourceUpdate

    data class Gap(
        val gap: SequenceGap,
    ) : SourceUpdate

    data class SensorFailure(
        val sampleSequence: Long,
        val capturedAtNanos: Long,
        val reason: String,
    ) : SourceUpdate

    data class MalformedFrame(
        val reason: String,
    ) : SourceUpdate

    data class Connection(
        val connected: Boolean,
        val message: String,
    ) : SourceUpdate
}

/** A source emits already-decoded updates and owns its platform connection until close. */
interface SignalSource {
    val displayName: String

    suspend fun collect(emit: suspend (SourceUpdate) -> Unit)

    suspend fun close()
}
