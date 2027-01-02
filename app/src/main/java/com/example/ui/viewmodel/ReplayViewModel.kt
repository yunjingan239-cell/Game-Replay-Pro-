package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.GameReplayApplication
import com.example.data.local.ReplayClip
import com.example.data.model.ReplaySettings
import com.example.service.FloatingOverlayService
import com.example.service.ReplayAccessibilityService
import com.example.service.ReplayRecorderService
import com.example.util.MediaExportHelper
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GalleryProgress(val done: Int, val total: Int)

data class DashboardUiState(
    val isRunning: Boolean = false,
    val isBuffering: Boolean = false,
    val isSavingClip: Boolean = false,
    val bufferedSeconds: Int = 0,
    val hasOverlayPermission: Boolean = false,
    val detectedGames: List<com.example.engine.InstalledGame> = emptyList(),
    val isMicSilencedBySystem: Boolean = false
)

class ReplayViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as GameReplayApplication).repository
    private val gameDetectionManager = com.example.engine.GameDetectionManager(application)

    private val _detectedGames = MutableStateFlow<List<com.example.engine.InstalledGame>>(emptyList())
    val detectedGames = _detectedGames.asStateFlow()
    private val overlayPermission = MutableStateFlow(false)
    private var permissionRefresh: Job? = null
    private var gameScan: Job? = null
    private var lastGameScanTimestampMs: Long? = null

    // Start observing Room only on first use, then keep its snapshot current.
    // Replaying stale IDs on return anchors the grid below a newly saved clip.
    val clips: StateFlow<List<ReplayClip>> = repository.allClips
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Lazily,
            initialValue = emptyList()
        )

    val settings: StateFlow<ReplaySettings> = repository.settings

    val totalStorageUsed: StateFlow<Long?> = repository.totalStorageUsed
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Lazily,
            initialValue = 0L
        )

    val dashboardState: StateFlow<DashboardUiState> = combine(
        ReplayRecorderService.serviceStatus,
        _detectedGames,
        overlayPermission
    ) { status, games, canDrawOverlays ->
        // Only changes visible on the dashboard should invalidate the UI.
        DashboardUiState(
            isRunning = status.isRunning,
            isBuffering = status.isBuffering,
            isSavingClip = status.isSavingClip,
            bufferedSeconds = status.bufferedSeconds,
            hasOverlayPermission = canDrawOverlays,
            detectedGames = games,
            isMicSilencedBySystem = status.isMicSilencedBySystem
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = DashboardUiState()
    )

    /** Refresh system permissions on return from Android settings, never during composition. */
    fun refreshSystemState() {
        val context = getApplication<Application>()
        permissionRefresh?.cancel()
        permissionRefresh = viewModelScope.launch {
            overlayPermission.value = withContext(Dispatchers.IO) {
                ReplayAccessibilityService.refreshStatus(context)
                Settings.canDrawOverlays(context)
            }
        }

        val now = SystemClock.elapsedRealtime()
        if (gameScan?.isActive == true) return
        lastGameScanTimestampMs?.let { if (now - it < 15_000L) return }
        lastGameScanTimestampMs = now
        gameScan = viewModelScope.launch(Dispatchers.IO) {
            _detectedGames.value = gameDetectionManager.getInstalledGames()
        }
    }

    fun launchGameAndSelect(game: com.example.engine.InstalledGame) {
        val current = settings.value
        updateSettings(current.copy(currentGameTitle = game.title))
        gameDetectionManager.launchGame(game.packageName)
    }

    fun startReplayEngine(resultCode: Int, resultData: Intent?) {
        val context = getApplication<Application>()
        ReplayRecorderService.start(context, resultCode, resultData)

        if (settings.value.floatingButtonEnabled && Settings.canDrawOverlays(context)) {
            FloatingOverlayService.start(context)
        }
    }

    fun stopReplayEngine() {
        val context = getApplication<Application>()
        ReplayRecorderService.stop(context)
        FloatingOverlayService.stop(context)
    }

    fun triggerSaveReplay(customTitle: String? = null) {
        val context = getApplication<Application>()
        ReplayRecorderService.triggerSaveClip(context, customTitle)
    }

    private val _deleting = MutableStateFlow(false)
    val deleting = _deleting.asStateFlow()

    fun deleteClips(clips: List<ReplayClip>) {
        if (clips.isEmpty() || _galleryProgress.value != null || _deleting.value) return
        _deleting.value = true
        viewModelScope.launch {
            try {
                val removed = repository.deleteClips(clips)
                val message = when (removed) {
                    clips.size -> "已删除 $removed 段视频"
                    0 -> "删除失败，请重试"
                    else -> "已删除 $removed 段，${clips.size - removed} 段未删除"
                }
                Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show()
            } finally {
                _deleting.value = false
            }
        }
    }

    fun updateClipTitle(id: Long, newTitle: String) {
        viewModelScope.launch {
            repository.updateClipTitle(id, newTitle)
        }
    }

    fun toggleFavorite(clip: ReplayClip) {
        viewModelScope.launch {
            repository.toggleFavorite(clip)
        }
    }

    fun setFavorites(ids: List<Long>, favorite: Boolean) {
        updateLibrary { repository.setFavorites(ids, favorite) }
    }

    fun setTrashed(ids: List<Long>, trashed: Boolean) {
        updateLibrary { repository.setTrashed(ids, trashed) }
    }

    private fun updateLibrary(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(getApplication(), "视频库更新失败，请重试", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val _galleryProgress = MutableStateFlow<GalleryProgress?>(null)
    val galleryProgress = _galleryProgress.asStateFlow()

    fun saveClipsToGallery(clips: List<ReplayClip>, onComplete: (Boolean) -> Unit = {}) {
        if (clips.isEmpty() || _galleryProgress.value != null || _deleting.value) return
        val context = getApplication<Application>()
        _galleryProgress.value = GalleryProgress(0, clips.size)
        viewModelScope.launch {
            var saved = 0
            try {
                // Stream one video at a time. Navigation does not interrupt a long export.
                clips.forEachIndexed { index, clip ->
                    val success = withContext(Dispatchers.IO) {
                        MediaExportHelper.saveVideoToGallery(context, File(clip.filePath), clip.title).isSuccess
                    }
                    if (success) saved++
                    _galleryProgress.value = GalleryProgress(index + 1, clips.size)
                }
                val message = when (saved) {
                    0 -> "保存失败，请检查视频文件和剩余空间"
                    clips.size -> "已保存 ${saved} 段视频到相册"
                    else -> "已保存 ${saved} 段，${clips.size - saved} 段未能保存"
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                onComplete(saved == clips.size)
            } finally {
                _galleryProgress.value = null
            }
        }
    }

    fun updateSettings(newSettings: ReplaySettings) {
        val oldSettings = settings.value
        repository.updateSettings(newSettings)
        val context = getApplication<Application>()

        if (newSettings.floatingButtonEnabled != oldSettings.floatingButtonEnabled) {
            if (newSettings.floatingButtonEnabled && Settings.canDrawOverlays(context)) {
                FloatingOverlayService.start(context)
            } else if (!newSettings.floatingButtonEnabled) {
                FloatingOverlayService.stop(context)
            }
        }
    }

    fun toggleFloatingOverlay(enabled: Boolean) {
        val context = getApplication<Application>()
        val newSettings = settings.value.copy(floatingButtonEnabled = enabled)
        repository.updateSettings(newSettings)

        if (enabled && Settings.canDrawOverlays(context)) {
            FloatingOverlayService.start(context)
        } else {
            FloatingOverlayService.stop(context)
        }
    }

    fun clearBufferCache() {
        viewModelScope.launch {
            repository.clearCacheBuffer()
        }
    }
}
