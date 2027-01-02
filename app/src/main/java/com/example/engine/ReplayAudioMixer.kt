package com.example.engine

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/**
 * PCM16 stereo playback + mono microphone. Only the audio thread owns this state.
 * Team chat, if capturable, is already mixed into playback along with effects and music.
 */
internal class ReplayAudioMixer(private val sampleRate: Int) {
    companion object {
        const val BLOCK_FRAMES = 1024
    }

    private val voice = FloatArray(BLOCK_FRAMES)
    private val hpAlpha = sampleRate / (sampleRate + 2f * Math.PI.toFloat() * 90f)
    private var previousInput = 0f
    private var previousOutput = 0f
    private var envelope = 0f
    private var gate = 0.22f
    private var speechLevel = 3500f
    private val playbackLevel = Leveler(0.75f, 2.5f)
    private val voiceLevel = Leveler(3f, 7.5f)
    private var limiter = 1f
    private val limiterRelease = 1f - exp(-1f / (sampleRate * 0.08f))

    // Adapt on active blocks only. A pause must never turn into a request for maximum gain.
    // The sliders trim the result, so automatic gain never undoes a user's adjustment.
    private inner class Leveler(val nominal: Float, val maxGain: Float) {
        var gain = nominal
        private var quietFrames = sampleRate

        fun update(rms: Float, frames: Int, automatic: Boolean) {
            if (!automatic) {
                gain = nominal
                quietFrames = 0
                return
            }
            val onset = quietFrames >= sampleRate / 2
            val target = if (rms >= 220f) {
                quietFrames = 0
                // About -19 dBFS RMS per input. Fade in extra boost above the noise floor.
                val desired = (3600f / rms).coerceIn(0.12f, maxGain)
                val confidence = ((rms - 220f) / 260f).coerceIn(0f, 1f)
                if (desired <= nominal) desired else nominal + (desired - nominal) * confidence
            } else {
                quietFrames = (quietFrames + frames).coerceAtMost(sampleRate)
                if (quietFrames < sampleRate / 2) return
                minOf(gain, nominal)
            }
            // The complete block is available before encoding. Catch a loud first syllable
            // after a pause without spending the next few blocks in the stereo limiter.
            if (onset && rms >= 220f) gain = minOf(gain, target)
            // Reduce loud inputs quickly, lift quiet ones slowly to avoid pumping between words.
            val seconds = if (target < gain) 0.065f else 0.42f
            gain += (target - gain) * (1f - exp(-frames / (sampleRate * seconds)))
        }
    }

    private fun filterMic(raw: Float): Float {
        val filtered = hpAlpha * (previousOutput + raw - previousInput)
        previousInput = raw
        previousOutput = filtered
        val magnitude = abs(filtered)
        envelope += (magnitude - envelope) * if (magnitude > envelope) 0.006f else 0.00012f
        val target = if (envelope > 110f) 1f else 0.22f
        gate += (target - gate) * if (target > gate) 0.025f else 0.0005f
        return filtered * gate
    }

    /** Preserve the original microphone-only gain curve. */
    fun micOnly(raw: Float, gain: Float): Int {
        val filtered = filterMic(raw)
        if (envelope > 220f) speechLevel += (envelope - speechLevel) * 0.0004f
        val sample = filtered * gain * (5200f / speechLevel).coerceIn(0.85f, 1.65f)
        return (sample * limitGain(abs(sample))).toInt()
    }

    /** Same peak reduction on left and right keeps the stereo image stable. */
    private fun limitGain(peak: Float): Float {
        val excess = peak - 27000f
        val safe = if (excess <= 0f) 1f else (27000f + 5000f * excess / (5000f + excess)) / peak
        limiter = minOf(safe, limiter + (1f - limiter) * limiterRelease)
        return limiter
    }

    private fun read(pcm: ByteArray, offset: Int): Float =
        ((pcm[offset].toInt() and 255) or (pcm[offset + 1].toInt() shl 8)).toFloat()

    private fun write(pcm: ByteArray, offset: Int, sample: Float) {
        val value = sample.toInt().coerceIn(-32768, 32767)
        pcm[offset] = value.toByte()
        pcm[offset + 1] = (value shr 8).toByte()
    }

    /** [micRing] is a power-of-two ring, or null while silenced / waiting for samples. */
    fun mix(
        pcm: ByteArray, frames: Int, micRing: ShortArray?, micOffset: Int,
        playbackVolume: Float, micGain: Float, automatic: Boolean, fadeIn: Boolean = false
    ) {
        if (frames == 0) return
        var playbackEnergy = 0f
        var micEnergy = 0f
        if (micRing == null) {
            previousInput = 0f
            previousOutput = 0f
            envelope = 0f
            gate = 0.22f
        }
        for (i in 0 until frames) {
            val left = read(pcm, i * 4)
            val right = read(pcm, i * 4 + 2)
            playbackEnergy += left * left + right * right
            val sample = if (micRing == null) 0f else {
                filterMic(micRing[(micOffset + i) and (micRing.size - 1)].toFloat())
            }
            micEnergy += sample * sample
            voice[i] = if (fadeIn && i < 64) sample * (i / 64f) else sample
        }

        val playbackRms = sqrt(playbackEnergy / (2 * frames))
        val micRms = sqrt(micEnergy / frames)
        val oldPlayback = playbackLevel.gain
        val oldMic = voiceLevel.gain
        playbackLevel.update(playbackRms, frames, automatic)
        voiceLevel.update(micRms, frames, automatic)
        // Cap the start of the ramp on large downward changes.
        val startPlayback = minOf(oldPlayback, playbackLevel.gain * 1.5f)
        val startMic = minOf(oldMic, voiceLevel.gain * 1.5f)
        val playbackTrim = playbackVolume / playbackLevel.nominal
        val micTrim = micGain / voiceLevel.nominal
        for (i in 0 until frames) {
            val fraction = (i + 1f) / frames
            val gain = (startPlayback + (playbackLevel.gain - startPlayback) * fraction) * playbackTrim
            val vocal = voice[i] * (startMic + (voiceLevel.gain - startMic) * fraction) * micTrim
            val offset = i * 4
            val left = read(pcm, offset) * gain + vocal
            val right = read(pcm, offset + 2) * gain + vocal
            val reduction = limitGain(max(abs(left), abs(right)))
            write(pcm, offset, left * reduction)
            write(pcm, offset + 2, right * reduction)
        }
    }
}
