package org.numbiex.project

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import numbiex.sharedui.generated.resources.Res
import org.jetbrains.compose.resources.InternalResourceApi
import kotlin.math.PI
import kotlin.math.sin

enum class ArcadeCue { SWITCH, FAN_START, MIST, PACKET_SEND, PACKET_RECEIVE, ROUND_END }

internal fun ArcadeCue.assetFileName(): String =
    when (this) {
        ArcadeCue.SWITCH -> "arcade_switch.wav"
        ArcadeCue.FAN_START -> "arcade_fan_start.wav"
        ArcadeCue.MIST -> "arcade_mist.wav"
        ArcadeCue.PACKET_SEND -> "arcade_packet_send.wav"
        ArcadeCue.PACKET_RECEIVE -> "arcade_packet_receive.wav"
        ArcadeCue.ROUND_END -> "arcade_round_end.wav"
    }

internal expect fun playPlatformPcm(
    bytes: ByteArray,
    sampleRate: Int = ARCADE_SAMPLE_RATE,
)

private data class PcmCue(
    val samples: ByteArray,
    val sampleRate: Int,
)

private val arcadeSoundScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
private val arcadeSoundMutex = Mutex()
private val arcadeSounds = mutableMapOf<ArcadeCue, PcmCue>()

@OptIn(InternalResourceApi::class)
internal fun playPlatformArcadeCue(cue: ArcadeCue) {
    arcadeSoundScope.launch {
        val sound =
            arcadeSoundMutex.withLock {
                arcadeSounds[cue] ?: runCatching {
                    decodePcmWav(Res.readBytes("files/audio/${cue.assetFileName()}"))
                }.getOrElse {
                    PcmCue(cue.pcm(), ARCADE_SAMPLE_RATE)
                }.also { arcadeSounds[cue] = it }
            }
        playPlatformPcm(sound.samples, sound.sampleRate)
    }
}

private fun decodePcmWav(wav: ByteArray): PcmCue {
    require(wav.hasAscii(0, "RIFF") && wav.hasAscii(8, "WAVE")) { "Arcade sound must be a WAV file" }
    var offset = 12
    var format = 0
    var channels = 0
    var sampleRate = 0
    var bitsPerSample = 0
    var sampleData: ByteArray? = null

    while (offset + 8 <= wav.size) {
        val chunkSize = wav.readIntLe(offset + 4)
        val chunkData = offset + 8
        require(chunkSize >= 0 && chunkData + chunkSize <= wav.size) { "Invalid WAV chunk" }
        when {
            wav.hasAscii(offset, "fmt ") && chunkSize >= 16 -> {
                format = wav.readShortLe(chunkData)
                channels = wav.readShortLe(chunkData + 2)
                sampleRate = wav.readIntLe(chunkData + 4)
                bitsPerSample = wav.readShortLe(chunkData + 14)
            }

            wav.hasAscii(offset, "data") -> {
                sampleData = wav.copyOfRange(chunkData, chunkData + chunkSize)
            }
        }
        offset = chunkData + chunkSize + (chunkSize and 1)
    }

    require(format == 1 && channels == 1 && bitsPerSample == 16 && sampleRate > 0) {
        "Arcade sounds must be mono 16-bit PCM WAV files"
    }
    return PcmCue(requireNotNull(sampleData) { "WAV has no sample data" }, sampleRate)
}

private fun ByteArray.hasAscii(
    offset: Int,
    value: String,
): Boolean = value.indices.all { this[offset + it] == value[it].code.toByte() }

private fun ByteArray.readShortLe(offset: Int): Int = (this[offset].toInt() and 0xff) or ((this[offset + 1].toInt() and 0xff) shl 8)

private fun ByteArray.readIntLe(offset: Int): Int = readShortLe(offset) or (readShortLe(offset + 2) shl 16)

internal const val ARCADE_SAMPLE_RATE = 22_050

internal fun ArcadeCue.pcm(): ByteArray {
    val notes =
        when (this) {
            ArcadeCue.SWITCH -> listOf(1_050 to 45)
            ArcadeCue.FAN_START -> listOf(155 to 95, 220 to 140)
            ArcadeCue.MIST -> listOf(2_500 to 120)
            ArcadeCue.PACKET_SEND -> listOf(620 to 55, 850 to 55)
            ArcadeCue.PACKET_RECEIVE -> listOf(900 to 60, 1_200 to 75)
            ArcadeCue.ROUND_END -> listOf(520 to 100, 660 to 100, 790 to 180)
        }
    val totalFrames = notes.sumOf { it.second } * ARCADE_SAMPLE_RATE / 1_000
    val bytes = ByteArray(totalFrames * 2)
    var offset = 0
    notes.forEach { (frequency, millis) ->
        val frames = ARCADE_SAMPLE_RATE * millis / 1_000
        repeat(frames) { index ->
            val progress = index.toDouble() / frames
            val envelope = minOf(1.0, progress * 14, (1.0 - progress) * 12).coerceAtLeast(0.0)
            val value = (sin(2.0 * PI * frequency * index / ARCADE_SAMPLE_RATE) * envelope * 5_000).toInt()
            bytes[offset++] = value.toByte()
            bytes[offset++] = (value shr 8).toByte()
        }
    }
    return bytes
}

internal fun signalPitchPcm(
    frequencyHz: Double,
    durationMillis: Int = 65,
    gain: Double = .12,
): ByteArray {
    val frames = (ARCADE_SAMPLE_RATE * durationMillis.coerceIn(20, 180) / 1_000).coerceAtLeast(1)
    val bytes = ByteArray(frames * 2)
    repeat(frames) { index ->
        val progress = index.toDouble() / frames
        val envelope = minOf(1.0, progress * 18, (1.0 - progress) * 14).coerceAtLeast(0.0)
        val value =
            (
                sin(2.0 * PI * frequencyHz.coerceIn(90.0, 1_800.0) * index / ARCADE_SAMPLE_RATE) * envelope * gain.coerceIn(0.0, .3) *
                    Short.MAX_VALUE
            ).toInt()
        bytes[index * 2] = value.toByte()
        bytes[index * 2 + 1] = (value shr 8).toByte()
    }
    return bytes
}
