package fr.blockwork.ui

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import fr.blockwork.app.SoundPlaying
import fr.blockwork.blocks.SoundId
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Sons synthétisés : aucun fichier audio. */
class SoundPlayer : SoundPlaying {
    /** Note glissant d'une fréquence à une autre, suivie d'un silence. Durées en secondes. */
    private class Segment(val from: Double, val to: Double, val duration: Double, val gap: Double = 0.0)

    private val playing: MutableSet<AudioTrack> = ConcurrentHashMap.newKeySet()

    override suspend fun play(sound: SoundId) = withContext(Dispatchers.Default) {
        val samples = samples(segments(sound))
        // Un appareil sans sortie audio ne doit pas arrêter le programme.
        val track = runCatching { makeTrack(samples) }.getOrNull() ?: return@withContext
        playing += track
        try {
            track.play()
            delay(samples.size * 1000L / RATE + 40)
        } finally {
            playing -= track
            track.release()
        }
    }

    override fun stopAll() {
        // La piste peut être libérée au même moment par `play`.
        for (track in playing) runCatching { track.pause() }
    }

    private fun makeTrack(samples: ShortArray): AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setTransferMode(AudioTrack.MODE_STATIC)
        .setBufferSizeInBytes(samples.size * 2)
        .build()
        .apply { write(samples, 0, samples.size) }

    private fun segments(sound: SoundId): List<Segment> = when (sound) {
        SoundId.beep -> listOf(Segment(880.0, 880.0, 0.18))
        SoundId.doubleBeep -> listOf(Segment(880.0, 880.0, 0.10, 0.07), Segment(880.0, 880.0, 0.10))
        SoundId.rise -> listOf(Segment(300.0, 1200.0, 0.40))
        SoundId.fall -> listOf(Segment(1200.0, 300.0, 0.40))
        SoundId.success -> listOf(Segment(523.0, 523.0, 0.12), Segment(659.0, 659.0, 0.12), Segment(784.0, 784.0, 0.28))
        SoundId.error -> listOf(Segment(220.0, 220.0, 0.18, 0.04), Segment(160.0, 150.0, 0.35))
        SoundId.laser -> listOf(Segment(1800.0, 200.0, 0.25))
        SoundId.robot -> listOf(440.0, 620.0, 350.0, 760.0, 500.0, 290.0).map { Segment(it, it, 0.07, 0.01) }
    }

    private fun samples(segments: List<Segment>): ShortArray {
        val result = ArrayList<Short>()
        var phase = 0.0
        val fade = 0.006 * RATE
        for (segment in segments) {
            val count = (segment.duration * RATE).toInt()
            for (step in 0 until count) {
                phase += 2 * PI * (segment.from + (segment.to - segment.from) * step / count) / RATE
                // Fondu d'entrée et de sortie pour éviter les claquements.
                val envelope = min(1.0, min(step / fade, (count - step) / fade))
                result += (sin(phase) * 0.35 * envelope * Short.MAX_VALUE).toInt().toShort()
            }
            repeat((segment.gap * RATE).toInt()) { result += 0 }
        }
        return result.toShortArray()
    }

    private companion object {
        const val RATE = 44_100
    }
}
