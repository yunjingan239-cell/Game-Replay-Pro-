package com.example.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayAudioMixerTest {
    private val pcm = ByteArray(4096)
    private val samples = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
    private val mic = ShortArray(1024)

    // Opposite playback phase on L/R lets us measure each source independently AFTER mixing.
    private fun block(
        mixer: ReplayAudioMixer, playback: Int, voice: Int?, volume: Float = 0.75f,
        gain: Float = 3f, automatic: Boolean = true
    ): Pair<Double, Double> {
        for (i in mic.indices) {
            val game = (playback * sin(2 * PI * 19 * i / mic.size)).toInt()
            samples.put(i * 2, game.toShort())
            samples.put(i * 2 + 1, (-game).toShort())
            mic[i] = ((voice ?: 0) * sin(2 * PI * 9 * i / mic.size)).toInt().toShort()
        }
        mixer.mix(pcm, mic.size, if (voice != null) mic else null, 0, volume, gain, automatic)
        var gameEnergy = 0.0
        var micEnergy = 0.0
        for (i in mic.indices) {
            val left = samples.get(2 * i)
            val right = samples.get(2 * i + 1)
            val game = (left - right) * 0.5
            val vocal = (left + right) * 0.5
            gameEnergy += game * game
            micEnergy += vocal * vocal
        }
        return sqrt(gameEnergy / mic.size) to sqrt(micEnergy / mic.size)
    }

    @Test fun balancesBothDirectionsAndTracksChanges() {
        for (rate in listOf(44100, 48000)) {
            val mixer = ReplayAudioMixer(rate)
            for ((game, voice) in listOf(2400 to 16000, 16000 to 850, 4800 to 4800)) {
                repeat(110) { block(mixer, game, voice) }
                val (internal, local) = block(mixer, game, voice)
                val delta = abs(20 * log10(local / internal))
                println("rate=$rate playback=$game mic=$voice output difference=$delta dB")
                assertTrue(delta < 1.0)
                assertTrue(internal in 3300.0..3900.0)
            }
        }
    }

    @Test fun speakingDoesNotDuckPlaybackAndMissingMicDoesNotReplayOldSpeech() {
        val mixer = ReplayAudioMixer(48000)
        repeat(100) { block(mixer, 3000, 0) }
        val reference = block(mixer, 3000, 0).first
        repeat(80) { assertEquals(reference, block(mixer, 3000, 1800).first, 20.0) }
        repeat(50) {
            val (playback, voice) = block(mixer, 3000, null)
            assertEquals(reference, playback, 20.0)
            assertEquals(0.0, voice, 0.0)
        }
        assertTrue(block(mixer, 3000, 1800).second > 500)
    }

    @Test fun automaticBalanceHonorsBothTrimsAndMute() {
        val mixer = ReplayAudioMixer(48000)
        repeat(100) { block(mixer, 5000, 1600) }
        val (game, vocal) = block(mixer, 5000, 1600)
        val (halfGame, halfVocal) = block(mixer, 5000, 1600, 0.375f, 1.5f)
        assertEquals(game / 2, halfGame, 2.0)
        assertEquals(vocal / 2, halfVocal, 2.0)
        assertEquals(0.0, block(mixer, 5000, 1600, volume = 0f).first, 0.0)
        assertEquals(0.0, block(mixer, 5000, 1600, gain = 0f).second, 0.0)
        repeat(3) { block(mixer, 5000, 1600, automatic = false) }
        assertEquals(5000 * 0.75 / sqrt(2.0), block(mixer, 5000, 1600, automatic = false).first, 2.0)
    }

    @Test fun silenceAndQuietNoiseDoNotGetBoosted() {
        val mixer = ReplayAudioMixer(48000)
        repeat(120) {
            val (game, voice) = block(mixer, 60, 60)
            assertTrue(game < 34 && voice < 32)
        }
        assertEquals(0.0 to 0.0, block(mixer, 0, null))
    }

    @Test fun loudSyllableAfterAPauseDoesNotDrownOutTheOtherSource() {
        val mixer = ReplayAudioMixer(48000)
        repeat(80) { block(mixer, 5000, 900) }
        repeat(40) { block(mixer, 5000, 0) }
        val (game, voice) = block(mixer, 5000, 16000)
        assertTrue(game in 3400.0..3800.0)
        assertTrue(voice in 3000.0..5200.0)
    }

    @Test fun simultaneousPeaksDoNotWrapAndRingOffsetIsRespected() {
        val mixer = ReplayAudioMixer(48000)
        samples.put(0, 32767)
        samples.put(1, 32767)
        samples.put(2, -32768)
        samples.put(3, -32768)
        mic[1023] = 32767
        mic[0] = -32768
        mixer.mix(pcm, 2, mic, 1023, 1f, 4.5f, false)
        assertTrue(samples.get(0).toInt() in 30000..32000)
        assertTrue(samples.get(2).toInt() in -32000..-30000)
        assertEquals(samples.get(0), samples.get(1))
        assertEquals(samples.get(2), samples.get(3))
    }
}
