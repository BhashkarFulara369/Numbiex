package org.numbiex.project

import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem

internal actual fun playPlatformPcm(
    bytes: ByteArray,
    sampleRate: Int,
) {
    Thread {
        runCatching {
            val format = AudioFormat(sampleRate.toFloat(), 16, 1, true, false)
            val line = AudioSystem.getSourceDataLine(format)
            line.open(format)
            line.start()
            line.write(bytes, 0, bytes.size)
            line.drain()
            line.stop()
            line.close()
        }
    }.apply {
        isDaemon = true
        name = "numbiex-arcade-cue"
    }.start()
}
