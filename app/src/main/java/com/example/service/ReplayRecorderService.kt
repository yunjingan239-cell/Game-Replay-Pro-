package com.example.service

import android.app.ActivityManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.GameReplayApplication
import com.example.MainActivity
import com.example.R
import com.example.engine.ScreenRecordingEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class ServiceStatus(
    val isRunning: Boolean = false,
    val isBuffering: Boolean = false,
    val isSavingClip: Boolean = false,
    val bufferedChunkCount: Int = 0,
    val bufferedSeconds: Int = 0,
    val bufferedBytes: Long = 0L,
    val encoderName: String = "Hardware HEVC Encoder",
    val codecMime: String = "HEVC (H.265)",
    val isHardwareAccelerated: Boolean = true,
    val isHdrActive: Boolean = false,
    val currentOrientation: String = "横屏对局 (16:9)",
    val activeResolution: String = "1920x1080",
    val activeFps: Int = 60,
    val compressionRatio: String = "HEVC 原画超清",
    val isMicSilencedBySystem: Boolean = false
)

/**
 * Foreground Service hosting the instant replay rolling circular buffer engine.
 * Guarantees strict state consistency between the background engine, Quick Settings Tile,
 * and the main application UI even across background force-kills or task removal.
 */
class ReplayRecorderService : Service() {

    private val tag = "ReplayRecorderService"
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var recordingEngine: ScreenRecordingEngine? = null
    private var mediaProjection: MediaProjection? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var activeNotification: Notification? = null
    private var activeForegroundServiceTypes: Int = 0

    @Volatile
    private var isScreenInteractive = true

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    recordingEngine?.setScreenInteractive(false)
                    Log.d(tag, "Screen off detected — background buffer idling")
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenInteractive = true
                    recordingEngine?.setScreenInteractive(true)
                    Log.d(tag, "Screen on detected — buffer active")
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isInstanceAlive = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        registerReceiver(screenStateReceiver, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                acquireWakeLock()
                startForegroundServiceWithNotification()
                initializeAndStartEngine(resultCode, resultData)
            }
            ACTION_STOP -> {
                FloatingOverlayService.stop(this)
                stopReplayService()
            }
            ACTION_SAVE_CLIP -> {
                saveReplayClip(intent.getStringExtra(EXTRA_CUSTOM_TITLE))
            }
            null -> {
                // If recreated by system without explicit start intent, shut down cleanly so state never desyncs
                FloatingOverlayService.stop(this)
                stopReplayService()
            }
        }
        return START_NOT_STICKY
    }

    /**
     * When the user swipes the main application task away from Recent Apps (后台强制划掉),
     * cleanly stop the recording engine and update the Quick Settings Tile to OFF so states
     * never become inconsistent.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (System.currentTimeMillis() - lastStartRequestTimestampMs < 4000L) {
            return
        }
        val removedClass = rootIntent?.component?.className
        // Only stop when the main application task is removed, ignoring permission/trampoline dialogs
        if (removedClass != null && removedClass != MainActivity::class.java.name) {
            return
        }
        Log.i(tag, "App task removed from recents ($removedClass) — syncing and stopping replay service")
        FloatingOverlayService.stop(this)
        stopReplayService()
    }

    private fun acquireWakeLock() {
        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "GameReplayPro::RecordingWakeLock"
            ).apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L)
            }
        } catch (e: Exception) {
            Log.w(tag, "WakeLock acquisition skipped: ${e.message}")
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
            wakeLock = null
        } catch (_: Exception) {}
    }

    private fun startForegroundServiceWithNotification() {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this, 0, openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val saveClipIntent = Intent(this, ReplayRecorderService::class.java).apply {
            action = ACTION_SAVE_CLIP
        }
        val saveClipPendingIntent = PendingIntent.getService(
            this, 1, saveClipIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, ReplayRecorderService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 2, stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification: Notification = NotificationCompat.Builder(this, GameReplayApplication.CHANNEL_ID_REPLAY)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setSmallIcon(R.drawable.ic_stat_replay)
            .setContentIntent(openAppPendingIntent)
            .addAction(0, getString(R.string.notification_action_save), saveClipPendingIntent)
            .addAction(0, getString(R.string.notification_action_stop), stopPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        activeNotification = notification

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasMicPermission = androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED

            var serviceType = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasMicPermission) {
                serviceType = serviceType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            try {
                startForeground(GameReplayApplication.NOTIFICATION_ID_RECORDER, notification, serviceType)
                activeForegroundServiceTypes = serviceType
            } catch (e: Exception) {
                Log.w(tag, "startForeground with combined type note (${e.message}), falling back to mediaProjection only")
                try {
                    startForeground(
                        GameReplayApplication.NOTIFICATION_ID_RECORDER,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                    )
                    activeForegroundServiceTypes = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                } catch (e2: Exception) {
                    Log.e(tag, "startForeground fallback failed: ${e2.message}")
                }
            }
        } else {
            startForeground(GameReplayApplication.NOTIFICATION_ID_RECORDER, notification)
        }
        _serviceStatus.value = _serviceStatus.value.copy(isRunning = true)
    }

    private fun ensureMicrophoneForegroundTypeIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        if ((activeForegroundServiceTypes and ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) != 0) return

        val hasMicPermission = androidx.core.content.ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasMicPermission) return

        val notification = activeNotification ?: return
        val combinedType = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        try {
            startForeground(GameReplayApplication.NOTIFICATION_ID_RECORDER, notification, combinedType)
            activeForegroundServiceTypes = combinedType
            Log.i(tag, "Upgraded foreground service type to include MICROPHONE")
        } catch (e: Exception) {
            Log.w(tag, "Could not upgrade foreground service type to include MICROPHONE: ${e.message}")
        }
    }

    private fun computeEffectiveBufferedSeconds(repo: com.example.data.repository.ReplayRepository): Int {
        val targetSec = repo.settings.value.bufferDurationSeconds.coerceIn(5, 600)
        val completedMs = repo.bufferManager.getRawBufferedDurationMs()
        val currentChunkMs = recordingEngine?.getCurrentChunkElapsedMs() ?: 0L
        val totalSec = ((completedMs + currentChunkMs) / 1000L).toInt()
        return totalSec.coerceIn(0, targetSec)
    }

    private fun initializeAndStartEngine(resultCode: Int, resultData: Intent?) {
        val app = application as GameReplayApplication
        val repo = app.repository
        val settings = repo.settings.value

        if (resultCode != 0 && resultData != null) {
            try {
                val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                mediaProjection = projectionManager.getMediaProjection(resultCode, resultData)
            } catch (e: Exception) {
                Log.e(tag, "Failed to obtain MediaProjection: ${e.message}", e)
                FloatingOverlayService.stop(this)
                stopReplayService()
                return
            }
        }

        recordingEngine = ScreenRecordingEngine(
            context = this,
            bufferManager = repo.bufferManager,
            onChunkSaved = { _, _ ->
                _serviceStatus.value = _serviceStatus.value.copy(
                    bufferedChunkCount = repo.bufferManager.getChunkCount(),
                    bufferedSeconds = computeEffectiveBufferedSeconds(repo),
                    bufferedBytes = repo.bufferManager.getBufferedSizeBytes()
                )
            },
            onTelemetryUpdate = { telemetry ->
                _serviceStatus.value = _serviceStatus.value.copy(
                    encoderName = telemetry.encoderName,
                    codecMime = telemetry.codecMime,
                    isHardwareAccelerated = telemetry.isHardwareAccelerated,
                    isHdrActive = telemetry.isHdrActive,
                    currentOrientation = telemetry.currentOrientation,
                    activeResolution = telemetry.activeResolution,
                    activeFps = telemetry.activeFps,
                    compressionRatio = telemetry.compressionRatio,
                    isMicSilencedBySystem = telemetry.isMicSilencedBySystem
                )
            },
            onError = { err ->
                Log.e(tag, "Recording engine error: $err")
                serviceScope.launch {
                    FloatingOverlayService.stop(this@ReplayRecorderService)
                    stopReplayService()
                }
            },
            onProjectionStopped = {
                serviceScope.launch {
                    FloatingOverlayService.stop(this@ReplayRecorderService)
                    stopReplayService()
                }
            }
        )

        isInstanceAlive = true
        ReplayAccessibilityService.setOverlayActive(settings.micAudioEnabled)
        ReplayAccessibilityService.registerOnConnectedCallback {
            val latestSettings = repo.settings.value
            ReplayAccessibilityService.setOverlayActive(latestSettings.micAudioEnabled)
            if (latestSettings.micAudioEnabled) {
                recordingEngine?.onAccessibilityBridgeActivated()
            }
        }
        recordingEngine?.startRecording(mediaProjection, settings)
        _serviceStatus.value = _serviceStatus.value.copy(isRunning = true, isBuffering = true)
        ReplayTileService.requestTileUpdate(this)

        serviceScope.launch {
            repo.settings.collect { updatedSettings ->
                repo.bufferManager.updateTargetDuration(
                    updatedSettings.bufferDurationSeconds,
                    updatedSettings.maxChunksInRing
                )
                if (updatedSettings.micAudioEnabled || updatedSettings.internalAudioEnabled) {
                    ensureMicrophoneForegroundTypeIfNeeded()
                }
                ReplayAccessibilityService.setOverlayActive(updatedSettings.micAudioEnabled)
                recordingEngine?.updateSettingsLive(updatedSettings)
                _serviceStatus.value = _serviceStatus.value.copy(
                    bufferedChunkCount = repo.bufferManager.getChunkCount(),
                    bufferedSeconds = computeEffectiveBufferedSeconds(repo),
                    bufferedBytes = repo.bufferManager.getBufferedSizeBytes()
                )
            }
        }

        serviceScope.launch(Dispatchers.Default) {
            while (isInstanceAlive && _serviceStatus.value.isRunning) {
                if (!isScreenInteractive) {
                    kotlinx.coroutines.delay(3000L)
                    continue
                }
                val current = _serviceStatus.value
                val targetSec = repo.settings.value.bufferDurationSeconds.coerceIn(5, 600)
                val delayMs = if (current.bufferedSeconds >= targetSec) 2000L else 1000L
                kotlinx.coroutines.delay(delayMs)
                if (isInstanceAlive && _serviceStatus.value.isRunning && isScreenInteractive) {
                    val newChunks = repo.bufferManager.getChunkCount()
                    val newSec = computeEffectiveBufferedSeconds(repo)
                    val newBytes = repo.bufferManager.getBufferedSizeBytes()
                    val latest = _serviceStatus.value
                    if (newSec != latest.bufferedSeconds ||
                        newChunks != latest.bufferedChunkCount ||
                        newBytes != latest.bufferedBytes
                    ) {
                        _serviceStatus.value = latest.copy(
                            bufferedChunkCount = newChunks,
                            bufferedSeconds = newSec,
                            bufferedBytes = newBytes
                        )
                    }
                }
            }
        }
    }

    private fun saveReplayClip(customTitle: String?) {
        if (_serviceStatus.value.isSavingClip) {
            return
        }

        vibratePhone()
        _serviceStatus.value = _serviceStatus.value.copy(isSavingClip = true)
        Toast.makeText(this, "正在保存精彩瞬间...", Toast.LENGTH_SHORT).show()

        serviceScope.launch {
            try {
                val app = application as GameReplayApplication
                val repo = app.repository
                val settings = repo.settings.value

                withTimeoutOrNull(1500L) {
                    suspendCancellableCoroutine<Unit> { cont ->
                        val engine = recordingEngine
                        if (engine != null) {
                            engine.flushCurrentChunk(settings) {
                                if (cont.isActive) cont.resume(Unit)
                            }
                        } else {
                            if (cont.isActive) cont.resume(Unit)
                        }
                    }
                }

                val savedClip = repo.saveCurrentBufferAsReplay(customTitle)
                _serviceStatus.value = _serviceStatus.value.copy(
                    isSavingClip = false,
                    bufferedChunkCount = repo.bufferManager.getChunkCount(),
                    bufferedSeconds = computeEffectiveBufferedSeconds(repo),
                    bufferedBytes = repo.bufferManager.getBufferedSizeBytes()
                )

                if (savedClip != null) {
                    Toast.makeText(
                        this@ReplayRecorderService,
                        "已保存精彩瞬间 (${savedClip.durationSeconds}秒)",
                        Toast.LENGTH_SHORT
                    ).show()
                    Log.i(tag, "Replay successfully saved: ${savedClip.title} (${savedClip.durationSeconds}s)")
                } else {
                    Toast.makeText(this@ReplayRecorderService, "保存失败，请稍后重试", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Log.e(tag, "Error saving replay clip", e)
                _serviceStatus.value = _serviceStatus.value.copy(isSavingClip = false)
                Toast.makeText(this@ReplayRecorderService, "保存异常", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun vibratePhone() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vibratorManager.defaultVibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            } else {
                @Suppress("DEPRECATION")
                val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(80)
                }
            }
        } catch (e: Exception) {
            Log.w(tag, "Vibration skipped: ${e.message}")
        }
    }

    private fun stopReplayService() {
        isInstanceAlive = false
        ReplayAccessibilityService.setOverlayActive(false)
        ReplayAccessibilityService.registerOnConnectedCallback(null)
        recordingEngine?.stopRecording()
        recordingEngine = null

        try {
            mediaProjection?.stop()
        } catch (_: Exception) {}
        mediaProjection = null

        releaseWakeLock()

        _serviceStatus.value = ServiceStatus(
            isRunning = false,
            isBuffering = false,
            isSavingClip = false,
            bufferedChunkCount = 0,
            bufferedSeconds = 0,
            bufferedBytes = 0L
        )

        activeNotification = null
        activeForegroundServiceTypes = 0

        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {}
        ReplayTileService.requestTileUpdate(this)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        isInstanceAlive = false
        try {
            unregisterReceiver(screenStateReceiver)
        } catch (_: Exception) {}
        stopReplayService()
        serviceScope.cancel()
    }

    companion object {
        const val ACTION_START = "com.example.action.START_REPLAY"
        const val ACTION_STOP = "com.example.action.STOP_REPLAY"
        const val ACTION_SAVE_CLIP = "com.example.action.SAVE_CLIP"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_CUSTOM_TITLE = "extra_custom_title"

        @Volatile
        private var isInstanceAlive = false

        @Volatile
        private var lastStartRequestTimestampMs = 0L

        private val _serviceStatus = MutableStateFlow(ServiceStatus())
        val serviceStatus = _serviceStatus.asStateFlow()

        /**
         * Verifies whether ReplayRecorderService is genuinely alive and buffering in the OS.
         * If the service was killed in the background or is not running, resets [_serviceStatus]
         * to inactive and stops any orphan overlay so the App UI and Quick Settings Tile always match.
         */
        fun syncAndVerifyState(context: Context): Boolean {
            // Grace window right after user grants MediaProjection consent while service is starting up
            if (System.currentTimeMillis() - lastStartRequestTimestampMs < 5000L &&
                (isInstanceAlive || _serviceStatus.value.isRunning)
            ) {
                return true
            }

            val trulyActive = isInstanceAlive && _serviceStatus.value.isBuffering
            if (!trulyActive) {
                if (_serviceStatus.value.isRunning || _serviceStatus.value.isBuffering) {
                    _serviceStatus.value = ServiceStatus(
                        isRunning = false,
                        isBuffering = false,
                        isSavingClip = false,
                        bufferedChunkCount = 0,
                        bufferedSeconds = 0,
                        bufferedBytes = 0L
                    )
                }
                FloatingOverlayService.stop(context)
            }
            return trulyActive
        }

        fun start(context: Context, resultCode: Int, resultData: Intent?) {
            lastStartRequestTimestampMs = System.currentTimeMillis()
            isInstanceAlive = true
            _serviceStatus.value = _serviceStatus.value.copy(isRunning = true, isBuffering = true)

            val intent = Intent(context, ReplayRecorderService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, resultData)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            lastStartRequestTimestampMs = 0L
            isInstanceAlive = false
            _serviceStatus.value = ServiceStatus(
                isRunning = false,
                isBuffering = false,
                isSavingClip = false,
                bufferedChunkCount = 0,
                bufferedSeconds = 0,
                bufferedBytes = 0L
            )
            val intent = Intent(context, ReplayRecorderService::class.java)
            context.stopService(intent)
            ReplayTileService.requestTileUpdate(context)
        }

        fun triggerSaveClip(context: Context, customTitle: String? = null) {
            val intent = Intent(context, ReplayRecorderService::class.java).apply {
                action = ACTION_SAVE_CLIP
                if (customTitle != null) putExtra(EXTRA_CUSTOM_TITLE, customTitle)
            }
            context.startService(intent)
        }
    }
}
