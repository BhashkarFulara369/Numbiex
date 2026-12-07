package org.numbiex.project

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collect
import org.numbiex.project.signal.SensorSample
import org.numbiex.project.signal.SignalSource
import org.numbiex.project.signal.SourceUpdate
import org.numbiex.project.signal.TelemetryChannelValue

/** Streams a built-in, permission-free Android sensor into the shared recording pipeline. */
class AndroidSensorSource(
    private val context: Context,
    private val sensor: Sensor,
) : SignalSource {
    override val displayName: String = "Android · ${sensor.name}"
    private var activeManager: SensorManager? = null
    private var activeListener: SensorEventListener? = null

    override suspend fun collect(emit: suspend (SourceUpdate) -> Unit) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        var sequence = 0L
        emit(SourceUpdate.Connection(true, "Reading ${sensor.name}"))
        callbackFlow {
            val listener =
                object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        val values = event.values.copyOf()
                        trySend(values to event.timestamp)
                    }

                    override fun onAccuracyChanged(
                        sensor: Sensor?,
                        accuracy: Int,
                    ) = Unit
                }
            activeManager = manager
            activeListener = listener
            if (!manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)) {
                close(IllegalStateException("Could not register ${sensor.name}"))
            }
            awaitClose {
                manager.unregisterListener(listener)
                activeManager = null
                activeListener = null
            }
        }.collect { (values, _) ->
            val (channel, value, unit) =
                when (sensor.type) {
                    Sensor.TYPE_LIGHT -> {
                        Triple("Ambient light", values.firstOrNull()?.toDouble() ?: 0.0, "lx")
                    }

                    Sensor.TYPE_PRESSURE -> {
                        Triple("Air pressure", values.firstOrNull()?.toDouble() ?: 0.0, "hPa")
                    }

                    Sensor.TYPE_ACCELEROMETER -> {
                        val magnitude = kotlin.math.sqrt(values.take(3).sumOf { it.toDouble() * it })
                        Triple("Acceleration magnitude", magnitude, "m/s²")
                    }

                    else -> {
                        Triple(sensor.name, values.firstOrNull()?.toDouble() ?: 0.0, "")
                    }
                }
            emit(
                SourceUpdate.Reading(
                    SensorSample(
                        sampleSequence = sequence++,
                        capturedAtNanos = SystemClock.elapsedRealtimeNanos(),
                        channels = listOf(TelemetryChannelValue(channel, value, unit)),
                    ),
                ),
            )
        }
        emit(SourceUpdate.Connection(false, "${sensor.name} stopped"))
    }

    override suspend fun close() {
        val manager = activeManager
        val listener = activeListener
        if (manager != null && listener != null) manager.unregisterListener(listener)
        activeManager = null
        activeListener = null
    }

    companion object {
        fun availableSensors(context: Context): List<Sensor> {
            val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            return listOfNotNull(
                manager.getDefaultSensor(Sensor.TYPE_LIGHT),
                manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER),
                manager.getDefaultSensor(Sensor.TYPE_PRESSURE),
            ).distinctBy { it.type }
        }
    }
}
