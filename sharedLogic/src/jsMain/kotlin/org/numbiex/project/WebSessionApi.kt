@file:OptIn(kotlin.js.ExperimentalJsExport::class)

package org.numbiex.project

import org.numbiex.project.signal.DetectorSettings
import org.numbiex.project.signal.ExperimentComparisonEngine
import org.numbiex.project.signal.ReadingRecord
import org.numbiex.project.signal.SessionCodec
import org.numbiex.project.signal.SessionDecodeResult
import org.numbiex.project.signal.SignalSession
import org.numbiex.project.signal.ThresholdComparison
import org.numbiex.project.signal.availableTelemetryChannels
import org.numbiex.project.signal.channelValue
import org.numbiex.project.signal.deriveAlerts
import org.numbiex.project.signal.symbol
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport

@JsExport
class WebTelemetryChannel(
    val name: String,
    val unit: String,
)

@JsExport
class WebTelemetrySample(
    val index: Int,
    val sequence: String,
    val timestampNanos: String,
    val elapsedNanos: Double,
    val value: Double,
    val unit: String,
    val breakBefore: Boolean,
)

@JsExport
class WebRunSummary(
    val first: Double,
    val last: Double,
    val change: Double,
)

@JsExport
class WebSessionResult(
    val sourceLabel: String,
    val integrity: String,
    val complete: Boolean,
    val warnings: Array<String>,
    val channels: Array<WebTelemetryChannel>,
    val samples: Array<WebTelemetrySample>,
    val summary: WebRunSummary?,
)

@JsExport
class WebComparisonResult(
    val channelName: String,
    val unit: String,
    val first: Array<WebTelemetrySample>,
    val second: Array<WebTelemetrySample>,
    val firstSummary: WebRunSummary?,
    val secondSummary: WebRunSummary?,
)

@JsExport
class WebThresholdAlert(
    val index: Int,
    val sequence: String,
    val timestampNanos: String,
    val channel: String,
    val value: Double,
    val unit: String,
    val comparison: String,
)

/** Browser boundary that delegates decoding and analysis to the common Kotlin engines. */
@JsExport
fun decodeSessionForWeb(
    encodedBase64: String,
    channelName: String,
): WebSessionResult {
    val decoded = SessionCodec.decode(decodeBase64(encodedBase64))
    return decoded.toWebSession(channelName)
}

@JsExport
fun compareSessionsForWeb(
    firstBase64: String,
    secondBase64: String,
    channelName: String,
): WebComparisonResult {
    val first = SessionCodec.decode(decodeBase64(firstBase64)).session
    val second = SessionCodec.decode(decodeBase64(secondBase64)).session
    val comparison = ExperimentComparisonEngine.compare(first, second, channelName)
    return WebComparisonResult(
        channelName = comparison.channelName,
        unit = comparison.unit,
        first =
            comparison.first.points
                .map { it.toWebSample(comparison.unit) }
                .toTypedArray(),
        second =
            comparison.second.points
                .map { it.toWebSample(comparison.unit) }
                .toTypedArray(),
        firstSummary = comparison.first.summary?.let { WebRunSummary(it.first, it.last, it.change) },
        secondSummary = comparison.second.summary?.let { WebRunSummary(it.first, it.last, it.change) },
    )
}

@JsExport
fun thresholdAlertsForWeb(
    encodedBase64: String,
    channelName: String,
    threshold: Double,
    consecutiveSamples: Int,
    comparison: String = ThresholdComparison.GREATER_OR_EQUAL.name,
): Array<WebThresholdAlert> {
    val detectorSettings =
        DetectorSettings(
            channelName = channelName,
            comparison = ThresholdComparison.valueOf(comparison),
            threshold = threshold,
            requiredConsecutiveSamples = consecutiveSamples,
        )
    val session = SessionCodec.decode(decodeBase64(encodedBase64)).session
    return deriveAlerts(session.copy(detectorSettings = detectorSettings))
        .map { alert ->
            WebThresholdAlert(
                index = alert.sampleIndex,
                sequence = alert.sampleSequence.toString(),
                timestampNanos = alert.capturedAtNanos.toString(),
                channel = alert.channelName,
                value = alert.value,
                unit = alert.unit,
                comparison = alert.comparison.symbol,
            )
        }.toTypedArray()
}

private fun SessionDecodeResult.toWebSession(channelName: String): WebSessionResult {
    val decodedSession = session
    val readings = decodedSession.records.filterIsInstance<ReadingRecord>()
    val channels = availableTelemetryChannels(decodedSession).map { WebTelemetryChannel(it.name, it.unit) }.toTypedArray()
    val origin =
        readings.firstNotNullOfOrNull { reading ->
            if (reading.sample.channelValue(channelName) != null) reading.sample.capturedAtNanos else null
        } ?: 0L
    var sampleIndex = 0
    var pendingBreak = true
    var previousSequence: Long? = null
    val samples =
        buildList {
            decodedSession.records.forEach { record ->
                when (record) {
                    is org.numbiex.project.signal.SequenceGap,
                    is org.numbiex.project.signal.DataLossMarker,
                    -> {
                        pendingBreak = true
                    }

                    is ReadingRecord -> {
                        val sample = record.sample
                        val currentIndex = sampleIndex++
                        val reading = sample.channelValue(channelName)
                        val hasSequenceGap = previousSequence?.let { sample.sampleSequence != it + 1L } == true
                        if (reading == null) {
                            pendingBreak = true
                        } else {
                            add(
                                WebTelemetrySample(
                                    index = currentIndex,
                                    sequence = sample.sampleSequence.toString(),
                                    timestampNanos = sample.capturedAtNanos.toString(),
                                    elapsedNanos = (sample.capturedAtNanos - origin).coerceAtLeast(0L).toDouble(),
                                    value = reading.value,
                                    unit = reading.unit,
                                    breakBefore = pendingBreak || hasSequenceGap,
                                ),
                            )
                            pendingBreak = false
                        }
                        previousSequence = sample.sampleSequence
                    }
                }
            }
        }
    val summary =
        samples.takeIf { it.isNotEmpty() }?.let { values ->
            WebRunSummary(values.first().value, values.last().value, values.last().value - values.first().value)
        }
    return WebSessionResult(
        sourceLabel = decodedSession.sourceLabel,
        integrity = integrity.name.lowercase(),
        complete = decodedSession.complete,
        warnings = warnings.toTypedArray(),
        channels = channels,
        samples = samples.toTypedArray(),
        summary = summary,
    )
}

private fun org.numbiex.project.signal.AlignedRunPoint.toWebSample(unit: String) =
    WebTelemetrySample(
        index = sampleIndex,
        sequence = sequence.toString(),
        timestampNanos = originalTimestampNanos.toString(),
        elapsedNanos = elapsedNanos.toDouble(),
        value = value,
        unit = unit,
        breakBefore = breakBefore,
    )

private fun decodeBase64(encoded: String): ByteArray {
    val binary = (js("globalThis.atob(encoded)") as String)
    return ByteArray(binary.length) { index -> binary[index].code.toByte() }
}
