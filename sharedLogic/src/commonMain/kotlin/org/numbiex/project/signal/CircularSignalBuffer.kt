package org.numbiex.project.signal

data class PlotSample(
    val sampleSequence: Long,
    val capturedAtNanos: Long,
    val temperatureCelsius: Int,
    val humidityPercent: Int,
    val channels: List<TelemetryChannelValue> = emptyList(),
)

/** Fixed-capacity ring owned by one recorder/controller; append and oldest-item eviction are O(1). */
class CircularSignalBuffer(private val capacity: Int) {
    private val sequences = LongArray(capacity)
    private val timestamps = LongArray(capacity)
    private val temperatures = IntArray(capacity)
    private val humidities = IntArray(capacity)
    private val channels = arrayOfNulls<List<TelemetryChannelValue>>(capacity)
    private var nextWrite = 0
    private var count = 0

    init { require(capacity > 0) }

    val size get() = count

    fun clear() {
        nextWrite = 0
        count = 0
        channels.fill(null)
    }

    fun append(sample: SensorSample) {
        sequences[nextWrite] = sample.sampleSequence
        timestamps[nextWrite] = sample.capturedAtNanos
        temperatures[nextWrite] = sample.temperatureCelsius
        humidities[nextWrite] = sample.humidityPercent
        channels[nextWrite] = sample.channels.toList()
        nextWrite = (nextWrite + 1) % capacity
        if (count < capacity) count++
    }

    fun snapshot(): List<PlotSample> {
        val oldest = (nextWrite - count + capacity) % capacity
        return List(count) { offset ->
            val index = (oldest + offset) % capacity
            PlotSample(sequences[index], timestamps[index], temperatures[index], humidities[index], channels[index].orEmpty())
        }
    }
}

