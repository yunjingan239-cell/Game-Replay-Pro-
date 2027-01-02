package com.example.engine

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.model.ReplaySettings
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong

/**
 * Dual-Stream Game Audio Recording Engine (Internal Game/Team Audio + Crystal-Clear Microphone Voice).
 * Features:
 * - Native 48kHz (or 44.1kHz fallback) end-to-end pipeline + 192kbps AAC-LC to avoid OS resampling blur.
 * - Uses VOICE_RECOGNITION primary front-mic tuning first (flat wideband response, no rear-mic
 *   beamforming attenuation or telephony low-pass muddiness), falling back to MIC/CAMCORDER/DEFAULT.
 * - Independent playback and microphone leveling, stereo-linked limiting and no voice ducking.
 * - Bidirectional cushion controller keeps internal audio & mic tightly synced with zero dropped blocks.
 */
class AudioRecordingEngine(
    private val context: Context,
    private val onAudioFormatAvailable: (MediaFormat) -> Unit,
    private val onAudioSampleAvailable: (ByteBuffer, MediaCodec.BufferInfo) -> Unit,
    private val onError: (String) -> Unit,
    private val onMicSilencedChanged: (Boolean) -> Unit = {}
) {
    private val tag = "AudioRecordingEngine"
    private val audioManager: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var playbackRecord: AudioRecord? = null
    @Volatile
    private var micRecord: AudioRecord? = null
    private val micLifecycleLock = Any()
    private var audioCodec: MediaCodec? = null

    @Volatile
    private var isRecording = false

    @Volatile
    private var isMicEnabled = false

    @Volatile
    private var isMicSilencedBySystem = false

    @Volatile
    private var wasEverSilencedBySystem = false

    @Volatile
    private var lastMicRecoveryAttemptMs = 0L

    private var audioThread: Thread? = null
    private var micCaptureThread: Thread? = null
    private var cachedFormat: MediaFormat? = null
    private var micRecordingCallback: AudioManager.AudioRecordingCallback? = null
    private var audioModeListener: Any? = null

    // Lock-free SPSC ring buffer (~682ms at 48kHz mono, power-of-2 capacity)
    private val micRingCapacity = 32768
    private val micRingMask = micRingCapacity - 1
    private val micRingBuffer = ShortArray(micRingCapacity)
    private val micWriteCount = AtomicLong(0L)

    val channelConfig = AudioFormat.CHANNEL_IN_STEREO
    val audioEncoding = AudioFormat.ENCODING_PCM_16BIT
    val channelCount = 2
    val bitrate = 192_000
    val sampleRate: Int = resolvePreferredSampleRate()

    // Live-adjustable mix balance (thread-safe via @Volatile)
    @Volatile
    private var internalVolumeGain: Float = 0.75f

    @Volatile
    private var micGainMultiplier: Float = 3.0f

    @Volatile
    private var autoBalance = true

    private lateinit var mixer: ReplayAudioMixer

    fun updateMixBalance(settings: ReplaySettings) {
        internalVolumeGain = settings.internalAudioVolume.coerceIn(0f, 1f)
        micGainMultiplier = settings.micAudioGain.coerceIn(0f, 4.5f)
        autoBalance = settings.autoAudioBalance
    }

    private fun resolvePreferredSampleRate(): Int {
        val mono48k = AudioRecord.getMinBufferSize(48000, AudioFormat.CHANNEL_IN_MONO, audioEncoding)
        val stereo48k = AudioRecord.getMinBufferSize(48000, AudioFormat.CHANNEL_IN_STEREO, audioEncoding)
        return if (mono48k > 0 && stereo48k > 0) 48000 else 44100
    }

    fun start(mediaProjection: MediaProjection?, settings: ReplaySettings) {
        if (isRecording) {
            Log.w(tag, "Audio engine already running")
            return
        }

        try {
            micWriteCount.set(0L)
            isMicEnabled = settings.micAudioEnabled
            isMicSilencedBySystem = false
            wasEverSilencedBySystem = false
            lastMicRecoveryAttemptMs = 0L
            updateMixBalance(settings)
            mixer = ReplayAudioMixer(sampleRate)

            setupAudioCodec()
            setupAudioRecords(mediaProjection, settings)
            registerAudioModeMonitor()

            isRecording = true
            micRecord?.let { refreshMicPolicy(it) }

            if (playbackRecord != null && micRecord != null) {
                micCaptureThread = Thread({
                    try {
                        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
                    } catch (_: Throwable) {}
                    runMicRingCaptureLoop()
                }, "ReplayMicThread").apply {
                    start()
                }
            }

            audioThread = Thread({
                try {
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                } catch (_: Throwable) {}
                processAudioCaptureLoop()
            }, "ReplayAudioThread").apply {
                start()
            }

            Log.i(
                tag,
                "Audio recording engine active (${sampleRate}Hz, ${bitrate / 1000}kbps, internal=${playbackRecord != null}, mic=${micRecord != null})"
            )
        } catch (e: Exception) {
            Log.e(tag, "Failed to initialize audio engine", e)
            onError("音频录制引擎初始化失败: ${e.localizedMessage}")
        }
    }

    private fun setupAudioCodec() {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channelCount).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            setInteger(MediaFormat.KEY_PRIORITY, 1)
        }

        audioCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
            configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            start()
        }
    }

    private fun setupAudioRecords(mediaProjection: MediaProjection?, settings: ReplaySettings) {
        val hasRecordAudioPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasRecordAudioPermission) {
            Log.w(tag, "RECORD_AUDIO permission not granted; audio capture will output silence")
            return
        }

        // Step 1: Build both AudioRecords before starting either so hardware start timestamps align closely
        var builtPlayback: AudioRecord? = null
        if (settings.internalAudioEnabled && mediaProjection != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val minStereoBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_STEREO, audioEncoding)
                .coerceAtLeast(8192)
            try {
                val playbackConfig = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()

                val record = AudioRecord.Builder()
                    .setAudioPlaybackCaptureConfig(playbackConfig)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(audioEncoding)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(minStereoBuf * 4)
                    .build()

                if (record.state == AudioRecord.STATE_INITIALIZED) {
                    builtPlayback = record
                } else {
                    record.release()
                }
            } catch (e: Exception) {
                Log.w(tag, "Internal audio capture init failed: ${e.message}")
            }
        }

        var builtMic: AudioRecord? = null
        if (settings.micAudioEnabled) {
            builtMic = createInitializedMicAudioRecord()
            if (builtMic != null) {
                attachMicRecordingCallback(builtMic)
            }
        }

        // Step 2: Start both AudioRecords back-to-back to minimize initial skew
        if (builtPlayback != null) {
            try {
                builtPlayback.startRecording()
                playbackRecord = builtPlayback
                Log.i(tag, "Internal game audio playback capture started")
            } catch (e: Exception) {
                Log.w(tag, "Failed to start playback AudioRecord: ${e.message}")
                try { builtPlayback.release() } catch (_: Exception) {}
            }
        }

        if (builtMic != null) {
            try {
                builtMic.startRecording()
                micRecord = builtMic
                Log.i(tag, "Microphone audio capture started (mono ${sampleRate}Hz)")
            } catch (e: Exception) {
                Log.w(tag, "Failed to start microphone AudioRecord: ${e.message}")
                try { builtMic.release() } catch (_: Exception) {}
            }
        }
    }

    private fun updateMicSilencedState(silenced: Boolean) {
        if (silenced) {
            wasEverSilencedBySystem = true
        }
        if (silenced != isMicSilencedBySystem) {
            isMicSilencedBySystem = silenced
            Log.i(tag, "Microphone capture state changed: silencedBySystem=$silenced")
            try {
                onMicSilencedChanged(silenced)
            } catch (_: Exception) {}

            if (silenced && isRecording && isMicEnabled &&
                com.example.service.ReplayAccessibilityService.isServiceConnected
            ) {
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    if (isRecording && isMicEnabled && isMicSilencedBySystem &&
                        com.example.service.ReplayAccessibilityService.isServiceConnected
                    ) {
                        attemptRecoverMicCapture("a11y_concurrent_reacquire")
                    }
                }, 600L)
            }
        }
    }

    fun recoverMicForAccessibilityBridge() {
        if (!isRecording || !isMicEnabled) return
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (isRecording && isMicEnabled) {
                attemptRecoverMicCapture("a11y_bridge_connected", forceBypassCooldown = true)
            }
        }, 350L)
    }

    private fun refreshMicPolicy(record: AudioRecord) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val config = runCatching { record.activeRecordingConfiguration }.getOrNull() ?: return
        if (isMicEnabled && record === micRecord) updateMicSilencedState(config.isClientSilenced)
    }

    private fun attachMicRecordingCallback(targetRecord: AudioRecord) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val callback = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                if (!isMicEnabled || micRecord !== targetRecord) return
                val config = configs?.firstOrNull {
                    it.clientAudioSessionId == targetRecord.audioSessionId
                } ?: return
                updateMicSilencedState(config.isClientSilenced)
            }
        }
        micRecordingCallback = callback
        try {
            targetRecord.registerAudioRecordingCallback(context.mainExecutor, callback)
        } catch (_: Throwable) {}
    }

    private fun registerAudioModeMonitor() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val am = audioManager ?: return
        try {
            val listener = AudioManager.OnModeChangedListener { mode ->
                if (!isRecording || !isMicEnabled) return@OnModeChangedListener
                val inVoip = (mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_IN_CALL)
                if (inVoip) {
                    Log.i(tag, "System audio mode entered VoIP/call mode=$mode")
                } else if (mode == AudioManager.MODE_NORMAL && wasEverSilencedBySystem) {
                    Log.i(tag, "System audio mode returned to MODE_NORMAL; checking mic recovery")
                    attemptRecoverMicCapture("mode_returned_normal")
                }
            }
            audioModeListener = listener
            am.addOnModeChangedListener(context.mainExecutor, listener)
        } catch (e: Throwable) {
            Log.w(tag, "AudioManager OnModeChangedListener skipped: ${e.message}")
        }
    }

    private fun unregisterAudioModeMonitor() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val listener = audioModeListener as? AudioManager.OnModeChangedListener ?: return
        try {
            audioManager?.removeOnModeChangedListener(listener)
        } catch (_: Throwable) {}
        audioModeListener = null
    }

    private fun attemptRecoverMicCapture(reason: String, forceBypassCooldown: Boolean = false) {
        if (!isRecording || !isMicEnabled) return
        val now = System.currentTimeMillis()
        if (!forceBypassCooldown && now - lastMicRecoveryAttemptMs < 3500L) return
        val hasRecordAudioPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasRecordAudioPermission) return

        synchronized(micLifecycleLock) {
            if (!isRecording || !isMicEnabled) return
            val checkNow = System.currentTimeMillis()
            if (!forceBypassCooldown && checkNow - lastMicRecoveryAttemptMs < 3500L) return
            lastMicRecoveryAttemptMs = checkNow

            val oldCallback = micRecordingCallback
            val newMic = createInitializedMicAudioRecord() ?: return
            attachMicRecordingCallback(newMic)

            val oldMic = micRecord
            try {
                newMic.startRecording()
                micRecord = newMic
                // Opening a new AudioRecord does not establish that the system unmuted it.
                // Wait for a policy callback or real nonzero PCM before clearing the warning.
                refreshMicPolicy(newMic)
                Log.i(tag, "Reopened mic AudioRecord (reason=$reason)")
            } catch (e: Exception) {
                Log.w(tag, "Mic recovery start failed ($reason): ${e.message}")
                micRecordingCallback = oldCallback
                try { newMic.release() } catch (_: Exception) {}
                return
            }

            if (oldMic != null) {
                try { oldMic.stop() } catch (_: Exception) {}
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        oldCallback?.let { oldMic.unregisterAudioRecordingCallback(it) }
                    }
                } catch (_: Exception) {}
                try { oldMic.release() } catch (_: Exception) {}
            }
        }
    }

    private fun createInitializedMicAudioRecord(): AudioRecord? {
        val minMonoBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, audioEncoding)
            .coerceAtLeast(4096)

        // Prioritize VOICE_RECOGNITION first: Android CDD specifies front/primary mic with flat
        // wideband speech clarity and no muddy telephony filtering or rear-camera beamforming.
        val candidateSources = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.CAMCORDER,
            MediaRecorder.AudioSource.DEFAULT
        )

        for (source in candidateSources) {
            try {
                val builder = AudioRecord.Builder()
                    .setAudioSource(source)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(audioEncoding)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minMonoBuf * 4)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    builder.setPrivacySensitive(false)
                }

                val record = builder.build()
                if (record.state == AudioRecord.STATE_INITIALIZED) {
                    Log.i(tag, "Initialized mic AudioRecord with source=$source at ${sampleRate}Hz")
                    return record
                } else {
                    record.release()
                }
            } catch (e: Exception) {
                Log.w(tag, "Mic AudioSource $source init failed: ${e.message}")
            }
        }
        return null
    }

    private fun runMicRingCaptureLoop() {
        val monoReadBytes = 2048 // 1024 mono 16-bit samples (~21.3ms at 48kHz)
        val monoByteBuffer = ByteArray(monoReadBytes)
        var consecutiveDigitalZeroBlocks = 0

        while (isRecording) {
            val record = micRecord
            if (record == null || record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                try {
                    Thread.sleep(20L)
                } catch (_: Exception) {
                    break
                }
                continue
            }

            val bytesRead = try {
                record.read(monoByteBuffer, 0, monoReadBytes)
            } catch (_: Exception) {
                -1
            }

            if (record !== micRecord) continue
            if (bytesRead >= 2) {
                val sampleCount = bytesRead / 2
                var hasNonZeroSample = false
                var writePos = micWriteCount.get()
                for (i in 0 until sampleCount) {
                    val lo = monoByteBuffer[i * 2].toInt() and 0xFF
                    val hi = monoByteBuffer[i * 2 + 1].toInt()
                    val sample = ((hi shl 8) or lo).toShort()
                    if (sample.toInt() != 0) hasNonZeroSample = true
                    micRingBuffer[(writePos and micRingMask.toLong()).toInt()] = sample
                    writePos++
                }
                micWriteCount.set(writePos)

                if (!hasNonZeroSample) {
                    consecutiveDigitalZeroBlocks++
                    if (!isMicSilencedBySystem &&
                        wasEverSilencedBySystem &&
                        consecutiveDigitalZeroBlocks >= 90 &&
                        (audioManager?.mode ?: AudioManager.MODE_NORMAL) == AudioManager.MODE_NORMAL
                    ) {
                        consecutiveDigitalZeroBlocks = 0
                        attemptRecoverMicCapture("stuck_digital_zero_after_voip")
                    }
                } else {
                    consecutiveDigitalZeroBlocks = 0
                    if (isMicSilencedBySystem) {
                        updateMicSilencedState(false)
                    }
                }
            } else {
                try {
                    Thread.sleep(15L)
                } catch (_: Exception) {
                    break
                }
            }
        }
    }

    // Keep playback leveling active even when the mic is briefly unavailable.
    private fun mixBlock(
        pcm: ByteArray, frames: Int, micPosition: Long? = null, fadeIn: Boolean = false
    ) {
        mixer.mix(
            pcm, frames, if (micPosition != null) micRingBuffer else null,
            micPosition?.toInt() ?: 0, internalVolumeGain, micGainMultiplier, autoBalance, fadeIn
        )
    }

    private fun mixContiguousMicIntoStereo(
        pcmBuffer: ByteArray,
        stereoByteCount: Int,
        currentReadPos: Long,
        micPrimed: Boolean
    ): Pair<Long, Boolean> {
        val frameCount = stereoByteCount / 4
        if (frameCount <= 0) return currentReadPos to micPrimed

        val writePos = micWriteCount.get()
        if (isMicSilencedBySystem) {
            mixBlock(pcmBuffer, frameCount)
            return writePos to false
        }

        val targetCushion = frameCount.toLong() * 2L // ~42.6ms at 48kHz
        var readPos = currentReadPos
        var primed = micPrimed

        if (!primed) {
            if (writePos - readPos < targetCushion) {
                mixBlock(pcmBuffer, frameCount)
                return readPos to false
            }
            readPos = (writePos - targetCushion).coerceAtLeast(0L)
            primed = true
        }

        val available = writePos - readPos
        if (available > micRingCapacity - 2048L) {
            readPos = writePos - targetCushion
        }

        val currentAvailable = writePos - readPos
        if (currentAvailable < frameCount) {
            mixBlock(pcmBuffer, frameCount)
            return readPos to primed
        }

        var didSnap = false
        var stepPerBlock = frameCount.toLong()
        if (currentAvailable > 9600L) {
            readPos = writePos - targetCushion
            didSnap = true
        } else if (currentAvailable > 3584L) {
            stepPerBlock = frameCount + 2L
        } else if (currentAvailable < 1280L) {
            stepPerBlock = (frameCount - 2L).coerceAtLeast(1L)
        }

        mixBlock(pcmBuffer, frameCount, readPos, fadeIn = didSnap || !micPrimed)
        return (readPos + stepPerBlock) to primed
    }

    private fun scaleStereoBufferInPlace(pcmBuffer: ByteArray, frameCount: Int, gain: Float) {
        if (gain >= 0.995f) return
        for (i in 0 until frameCount) {
            val offset = i * 4
            val leftLo = pcmBuffer[offset].toInt() and 0xFF
            val leftHi = pcmBuffer[offset + 1].toInt()
            val left = (((leftHi shl 8) or leftLo) * gain).toInt().coerceIn(-32768, 32767)

            val rightLo = pcmBuffer[offset + 2].toInt() and 0xFF
            val rightHi = pcmBuffer[offset + 3].toInt()
            val right = (((rightHi shl 8) or rightLo) * gain).toInt().coerceIn(-32768, 32767)

            pcmBuffer[offset] = (left and 0xFF).toByte()
            pcmBuffer[offset + 1] = ((left shr 8) and 0xFF).toByte()
            pcmBuffer[offset + 2] = (right and 0xFF).toByte()
            pcmBuffer[offset + 3] = ((right shr 8) and 0xFF).toByte()
        }
    }

    private fun processAudioCaptureLoop() {
        val codec = audioCodec ?: return
        val pbRecord = playbackRecord

        val pcmBufferSize = ReplayAudioMixer.BLOCK_FRAMES * 4
        val pcmBuffer = ByteArray(pcmBufferSize)
        val monoReadBuffer = ByteArray(ReplayAudioMixer.BLOCK_FRAMES * 2)
        val bufferInfo = MediaCodec.BufferInfo()

        val bytesPerFrame = channelCount * 2
        val nominalFrameDurationUs = (pcmBufferSize / bytesPerFrame) * 1_000_000L / sampleRate

        var audioStartUs = 0L
        var totalFramesEncoded = 0L
        var micReadPos = 0L
        var micPrimed = false

        while (isRecording) {
            var effectiveBytes = 0
            val mRecord = micRecord

            // Step 1: Read audio data from playback (+ clean vocal-clarity mic mix), mic-only, or silence fallback
            if (pbRecord != null && pbRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                val bytesRead = try {
                    pbRecord.read(pcmBuffer, 0, pcmBufferSize)
                } catch (_: Exception) {
                    -1
                }
                if (bytesRead >= 4) {
                    effectiveBytes = bytesRead - (bytesRead % 4)
                } else {
                    pcmBuffer.fill(0)
                    effectiveBytes = pcmBufferSize
                    try {
                        Thread.sleep((nominalFrameDurationUs / 1000L).coerceAtLeast(10L))
                    } catch (_: Exception) {}
                }

                if (effectiveBytes > 0) {
                    if (mRecord != null) {
                        val (nextPos, nextPrimed) = mixContiguousMicIntoStereo(
                            pcmBuffer = pcmBuffer,
                            stereoByteCount = effectiveBytes,
                            currentReadPos = micReadPos,
                            micPrimed = micPrimed
                        )
                        micReadPos = nextPos
                        micPrimed = nextPrimed
                    } else {
                        scaleStereoBufferInPlace(pcmBuffer, effectiveBytes / 4, internalVolumeGain)
                    }
                }
            } else if (mRecord != null && mRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                val monoBytesRead = try {
                    mRecord.read(monoReadBuffer, 0, monoReadBuffer.size)
                } catch (_: Exception) {
                    -1
                }
                if (monoBytesRead >= 2) {
                    val sampleCount = (monoBytesRead / 2).coerceAtMost(pcmBufferSize / 4)
                    if (isMicSilencedBySystem && mRecord === micRecord &&
                        (0 until sampleCount * 2).any { monoReadBuffer[it] != 0.toByte() }
                    ) {
                        updateMicSilencedState(false)
                    }
                    if (isMicSilencedBySystem) {
                        pcmBuffer.fill(0, 0, sampleCount * 4)
                    } else {
                        for (i in 0 until sampleCount) {
                            val lo = monoReadBuffer[i * 2].toInt() and 0xFF
                            val hi = monoReadBuffer[i * 2 + 1].toInt()
                            val rawMic = ((hi shl 8) or lo).toShort().toFloat()
                            val enhanced = mixer.micOnly(rawMic, micGainMultiplier)
                            val outLo = (enhanced and 0xFF).toByte()
                            val outHi = ((enhanced shr 8) and 0xFF).toByte()
                            val outIdx = i * 4
                            pcmBuffer[outIdx] = outLo
                            pcmBuffer[outIdx + 1] = outHi
                            pcmBuffer[outIdx + 2] = outLo
                            pcmBuffer[outIdx + 3] = outHi
                        }
                    }
                    effectiveBytes = sampleCount * 4
                } else {
                    pcmBuffer.fill(0)
                    effectiveBytes = pcmBufferSize
                    try {
                        Thread.sleep((nominalFrameDurationUs / 1000L).coerceAtLeast(10L))
                    } catch (_: Exception) {}
                }
            } else {
                pcmBuffer.fill(0)
                effectiveBytes = pcmBufferSize
                try {
                    Thread.sleep((nominalFrameDurationUs / 1000L).coerceAtLeast(10L))
                } catch (_: Exception) {}
            }

            if (effectiveBytes > 0 && isRecording) {
                // Step 2: Feed PCM to AAC Encoder with drift-free sample-counted monotonic timestamp
                val frameCount = (effectiveBytes / bytesPerFrame).toLong()
                val nowUs = System.nanoTime() / 1000L
                val blockDurationUs = (frameCount * 1_000_000L) / sampleRate
                if (audioStartUs == 0L) {
                    audioStartUs = (nowUs - blockDurationUs).coerceAtLeast(0L)
                }
                var ptsUs = audioStartUs + (totalFramesEncoded * 1_000_000L) / sampleRate
                if (nowUs - ptsUs > 150_000L) {
                    ptsUs = (nowUs - blockDurationUs).coerceAtLeast(ptsUs + blockDurationUs)
                    audioStartUs = ptsUs - (totalFramesEncoded * 1_000_000L) / sampleRate
                }
                totalFramesEncoded += frameCount

                val inputIndex = try {
                    codec.dequeueInputBuffer(10_000)
                } catch (_: Exception) {
                    -1
                }
                if (inputIndex >= 0) {
                    val inputBuffer = codec.getInputBuffer(inputIndex)
                    if (inputBuffer != null) {
                        inputBuffer.clear()
                        inputBuffer.put(pcmBuffer, 0, effectiveBytes)
                        codec.queueInputBuffer(inputIndex, 0, effectiveBytes, ptsUs, 0)
                    }
                }
            }

            // Step 3: Drain encoded AAC data non-blockingly, skipping BUFFER_FLAG_CODEC_CONFIG
            while (isRecording) {
                val outputIndex = try {
                    codec.dequeueOutputBuffer(bufferInfo, 0L)
                } catch (_: Exception) {
                    -1
                }
                when {
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFormat = codec.outputFormat
                        cachedFormat = newFormat
                        onAudioFormatAvailable(newFormat)
                        Log.i(tag, "AAC Audio output format configured: $newFormat")
                    }
                    outputIndex >= 0 -> {
                        val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        val encodedBuffer = codec.getOutputBuffer(outputIndex)
                        if (!isCodecConfig && encodedBuffer != null && bufferInfo.size > 0) {
                            encodedBuffer.position(bufferInfo.offset)
                            encodedBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            onAudioSampleAvailable(encodedBuffer, bufferInfo)
                        }
                        codec.releaseOutputBuffer(outputIndex, false)
                    }
                    else -> break
                }
            }
        }
    }

    fun getAudioFormat(): MediaFormat? = cachedFormat

    fun stop() {
        isRecording = false
        isMicEnabled = false
        unregisterAudioModeMonitor()

        try {
            playbackRecord?.stop()
        } catch (_: Exception) {}
        synchronized(micLifecycleLock) {
            try {
                micRecord?.stop()
            } catch (_: Exception) {}
        }

        try {
            micCaptureThread?.interrupt()
            micCaptureThread?.join(400)
        } catch (_: Exception) {}
        micCaptureThread = null

        try {
            audioThread?.interrupt()
            audioThread?.join(500)
        } catch (_: Exception) {}
        audioThread = null

        synchronized(micLifecycleLock) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    micRecordingCallback?.let { cb ->
                        micRecord?.unregisterAudioRecordingCallback(cb)
                    }
                }
            } catch (_: Exception) {}
            micRecordingCallback = null

            try {
                micRecord?.release()
            } catch (_: Exception) {}
            micRecord = null
        }

        try {
            playbackRecord?.release()
        } catch (_: Exception) {}
        playbackRecord = null

        try {
            audioCodec?.stop()
            audioCodec?.release()
        } catch (_: Exception) {}
        audioCodec = null

        Log.i(tag, "Audio recording engine stopped")
    }
}
