package org.numbiex.project

import kotlin.math.PI
import kotlin.math.sin

enum class ArcadeCue { SWITCH, FAN_START, MIST, PACKET_SEND, PACKET_RECEIVE, ROUND_END }

internal expect fun playPlatformPcm(bytes: ByteArray)

internal fun playPlatformArcadeCue(cue: ArcadeCue) = playPlatformPcm(cue.pcm())

internal const val ArcadeSampleRate = 22_050

internal fun ArcadeCue.pcm(): ByteArray {
    val notes = when (this) {
        ArcadeCue.SWITCH -> listOf(1_050 to 45)
        ArcadeCue.FAN_START -> listOf(155 to 95, 220 to 140)
        ArcadeCue.MIST -> listOf(2_500 to 120)
        ArcadeCue.PACKET_SEND -> listOf(620 to 55, 850 to 55)
        ArcadeCue.PACKET_RECEIVE -> listOf(900 to 60, 1_200 to 75)
        ArcadeCue.ROUND_END -> listOf(520 to 100, 660 to 100, 790 to 180)
    }
    val totalFrames = notes.sumOf { it.second } * ArcadeSampleRate / 1_000
    val bytes = ByteArray(totalFrames * 2)
    var offset = 0
    notes.forEach { (frequency, millis) ->
        val frames = ArcadeSampleRate * millis / 1_000
        repeat(frames) { index ->
            val progress = index.toDouble() / frames
            val envelope = minOf(1.0, progress * 14, (1.0 - progress) * 12).coerceAtLeast(0.0)
            val value = (sin(2.0 * PI * frequency * index / ArcadeSampleRate) * envelope * 5_000).toInt()
            bytes[offset++] = value.toByte()
            bytes[offset++] = (value shr 8).toByte()
        }
    }
    return bytes
}

internal fun signalPitchPcm(frequencyHz: Double, durationMillis: Int = 65, gain: Double = .12): ByteArray {
    val frames = (ArcadeSampleRate * durationMillis.coerceIn(20, 180) / 1_000).coerceAtLeast(1)
    val bytes = ByteArray(frames * 2)
    repeat(frames) { index ->
        val progress = index.toDouble() / frames
        val envelope = minOf(1.0, progress * 18, (1.0 - progress) * 14).coerceAtLeast(0.0)
        val value = (sin(2.0 * PI * frequencyHz.coerceIn(90.0, 1_800.0) * index / ArcadeSampleRate) * envelope * gain.coerceIn(0.0, .3) * Short.MAX_VALUE).toInt()
        bytes[index * 2] = value.toByte()
        bytes[index * 2 + 1] = (value shr 8).toByte()
    }
    return bytes
}
