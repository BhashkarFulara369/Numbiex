package org.numbiex.project

import com.fazecast.jSerialComm.SerialPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.numbiex.project.signal.NumericCsvPreset
import org.numbiex.project.signal.NumericCsvPresetEngine
import org.numbiex.project.signal.NumericCsvStreamDecoder
import org.numbiex.project.signal.SerialFrameDecoder
import org.numbiex.project.signal.SerialLineFramer
import org.numbiex.project.signal.SignalSource
import org.numbiex.project.signal.SourceUpdate

class ArduinoSerialSource(
    private val portName: String,
    private val baudRate: Int = 115200,
    private val csvPreset: NumericCsvPreset? = null,
) : SignalSource {
    override val displayName = "Arduino Mega + DHT11 ($portName)"

    @Volatile private var closed = false
    private var serialPort: SerialPort? = null

    override suspend fun collect(emit: suspend (SourceUpdate) -> Unit) =
        withContext(Dispatchers.IO) {
            val port = SerialPort.getCommPort(portName)
            serialPort = port
            port.setComPortParameters(baudRate, 8, SerialPort.ONE_STOP_BIT, SerialPort.NO_PARITY)
            port.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, 250, 0)
            if (!port.openPort()) {
                serialPort = null
                emit(
                    SourceUpdate.Connection(
                        false,
                        "Could not open $portName. It may be in use; close Arduino Serial Monitor or another serial app, then retry.",
                    ),
                )
                return@withContext
            }

            val readBuffer = ByteArray(256)
            val hostArrivalOriginNanos = System.nanoTime()
            val frameProcessor = ArduinoSerialFrameProcessor(csvPreset, hostArrivalOriginNanos)
            var disconnectMessage = "Disconnected from $portName"
            try {
                emit(SourceUpdate.Connection(true, "Connected to $displayName at $baudRate baud"))
                while (!closed && port.isOpen) {
                    val bytesRead = port.readBytes(readBuffer, readBuffer.size)
                    if (bytesRead < 0) {
                        disconnectMessage = "Serial read failed on $portName"
                        break
                    }
                    if (bytesRead > 0) {
                        emit(SourceUpdate.BytesReceived(bytesRead))
                        frameProcessor.feed(readBuffer, 0, bytesRead).forEach { emit(it) }
                    }
                }
            } catch (exception: Exception) {
                disconnectMessage = exception.message?.let { "Serial connection on $portName failed: $it" }
                    ?: "Serial connection on $portName failed"
            } finally {
                if (port.isOpen) port.closePort()
                serialPort = null
                emit(SourceUpdate.Connection(false, disconnectMessage))
            }
        }

    override suspend fun close() {
        closed = true
        serialPort?.takeIf { it.isOpen }?.closePort()
    }
}

/** Framing/decoding seam shared by the serial adapter and deterministic protocol tests. */
internal class ArduinoSerialFrameProcessor(
    private val csvPreset: NumericCsvPreset?,
    private val hostArrivalOriginNanos: Long,
    private val monotonicNanos: () -> Long = System::nanoTime,
) {
    private val rawFrames = mutableListOf<String>()
    private val protocolDecoder = if (csvPreset == null) SerialFrameDecoder(maximumFrameBytes = 96, onRawFrame = rawFrames::add) else null
    private val csvFramer = csvPreset?.let { SerialLineFramer(NumericCsvPresetEngine.MAX_LINE_LENGTH) }
    private val csvDecoder = csvPreset?.let(::NumericCsvStreamDecoder)

    fun feed(
        bytes: ByteArray,
        offset: Int = 0,
        length: Int = bytes.size - offset,
    ): List<SourceUpdate> {
        val result = mutableListOf<SourceUpdate>()
        if (csvDecoder == null) {
            val decoded = protocolDecoder!!.feed(bytes, offset, length)
            rawFrames.forEach { result += SourceUpdate.RawFrame(it) }
            rawFrames.clear()
            result += decoded
        } else {
            csvFramer!!.feed(bytes, offset, length).forEach { update ->
                if (update is SourceUpdate.RawFrame) {
                    result += update
                    val arrival = (monotonicNanos() - hostArrivalOriginNanos).coerceAtLeast(0L)
                    result += csvDecoder.decodeLine(update.line, arrival)
                } else {
                    result += update
                }
            }
        }
        return result
    }
}

fun availableSerialPorts(): List<String> = SerialPort.getCommPorts().map(SerialPort::getSystemPortName).sorted()
