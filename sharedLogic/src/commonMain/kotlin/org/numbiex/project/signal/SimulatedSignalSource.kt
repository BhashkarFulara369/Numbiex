package org.numbiex.project.signal

import kotlinx.coroutines.delay
import kotlin.math.sin

/** A live, deterministic multi-channel source for learning and testing without a device. */
class SimulatedSignalSource(
    private val intervalMillis: Long = 500L,
) : SignalSource {
    override val displayName: String = "Numbiex signal simulator"

    private var closed = false
    private var spikePending = false
    private var frozen = false
    private var packetsToDrop = 0
    private var noise = 0.0
    private var lastTemperature = 22.0
    private var sequence = 0L

    init {
        require(intervalMillis >= 100L)
    }

    fun injectSpike() {
        spikePending = true
    }

    fun toggleFreezeProbe(): Boolean {
        frozen = !frozen
        return frozen
    }

    fun dropNextPackets(count: Int) {
        packetsToDrop = (packetsToDrop + count.coerceAtLeast(0)).coerceAtMost(100)
    }

    fun setNoise(amount: Double) {
        noise = amount.coerceIn(0.0, 5.0)
    }

    override suspend fun collect(emit: suspend (SourceUpdate) -> Unit) {
        closed = false
        emit(SourceUpdate.Connection(true, "Live simulated telemetry"))
        var tick = 0
        while (!closed) {
            delay(intervalMillis)
            if (closed) break
            if (packetsToDrop > 0) {
                val first = sequence
                val count = packetsToDrop
                packetsToDrop = 0
                sequence += count
                emit(SourceUpdate.Gap(SequenceGap(first, count, sequence, tick * intervalMillis * 1_000_000L)))
            }
            val phase = tick / 5.0
            val jitter = sin(tick * 2.17) * noise
            val baseline = 22.0 + sin(phase) * 1.8 + jitter
            val temperature =
                when {
                    frozen -> lastTemperature
                    spikePending -> 38.0 + jitter
                    else -> baseline
                }
            if (!frozen) lastTemperature = temperature
            spikePending = false
            val timestamp = tick * intervalMillis * 1_000_000L
            emit(
                SourceUpdate.Reading(
                    SensorSample(
                        sampleSequence = sequence++,
                        capturedAtNanos = timestamp,
                        channels =
                            listOf(
                                TelemetryChannelValue("Temperature", temperature, "°C"),
                                TelemetryChannelValue("Humidity", 48.0 + sin(phase * .7) * 7.0, "%"),
                                TelemetryChannelValue("Signal strength", 70.0 + sin(phase * 1.3) * 18.0 + jitter, "%"),
                            ),
                    ),
                ),
            )
            tick++
        }
        emit(SourceUpdate.Connection(false, "Simulation stopped"))
    }

    override suspend fun close() {
        closed = true
    }
}
