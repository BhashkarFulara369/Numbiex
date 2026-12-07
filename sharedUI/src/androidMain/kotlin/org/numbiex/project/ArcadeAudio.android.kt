package org.numbiex.project

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack

internal actual fun playPlatformPcm(
    bytes: ByteArray,
    sampleRate: Int,
) {
    Thread {
        runCatching {
            val format =
                AudioFormat
                    .Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            val track =
                AudioTrack
                    .Builder()
                    .setAudioAttributes(
                        AudioAttributes
                            .Builder()
                            .setUsage(
                                AudioAttributes.USAGE_GAME,
                            ).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    ).setAudioFormat(format)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(bytes.size)
                    .build()
            track.write(bytes, 0, bytes.size)
            track.play()
            Thread.sleep((bytes.size * 1_000L / (sampleRate * 2)).coerceAtMost(1_000L))
            track.stop()
            track.release()
        }
    }.apply {
        isDaemon = true
        name = "numbiex-arcade-cue"
    }.start()
}
