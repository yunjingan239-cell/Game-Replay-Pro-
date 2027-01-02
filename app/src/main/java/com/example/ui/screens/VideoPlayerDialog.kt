package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.os.Build
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.ui.components.ReplaySlider
import com.example.ui.theme.AccentOnDark
import com.example.ui.theme.PlayerCaption
import com.example.ui.theme.PlayerSurface
import com.example.ui.theme.PureWhite
import com.example.util.MediaExportHelper
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class VideoDisplayMeta(
    val rawWidth: Int,
    val rawHeight: Int,
    val rotation: Int = 0
) {
    private val swap = rotation == 90 || rotation == 270
    val displayWidth = if (swap) rawHeight else rawWidth
    val displayHeight = if (swap) rawWidth else rawHeight
    val aspectRatio = (displayWidth.toFloat() / displayHeight).coerceIn(0.35f, 3.0f)
}

@Composable
internal fun VideoPlayerDialog(
    preview: VideoPreview,
    onDismiss: () -> Unit,
    saving: Boolean,
    onSaveToGallery: ((Boolean) -> Unit) -> Unit
) {
    val clip = preview.clip
    val motion = rememberPreviewMotion(preview, onDismiss)
    val context = LocalContext.current
    val sharingScope = rememberCoroutineScope()
    val activity = remember(context) { context.findActivity() }
    val videoFile = remember(clip.filePath) { File(clip.filePath) }

    var isPlaying by remember { mutableStateOf(true) }
    var isPrepared by remember { mutableStateOf(false) }
    var isSeeking by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableIntStateOf(0) }
    var totalDurationMs by remember { mutableIntStateOf((clip.durationSeconds * 1000).coerceAtLeast(1000)) }
    var isDragging by remember { mutableStateOf(false) }
    var dragProgressMs by remember { mutableFloatStateOf(0f) }
    var isControlsVisible by remember { mutableStateOf(true) }
    var isSavedToGallery by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var seekFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    // Show the stored dimensions immediately. Read rotation and probe the file once per clip.
    val fallback = remember(clip.resolution) {
        val (width, height) = parseResolutionDimensions(clip.resolution)
        VideoDisplayMeta(width, height)
    }
    var metadata by remember(videoFile, fallback) { mutableStateOf<VideoDisplayMeta?>(null) }
    LaunchedEffect(videoFile, fallback) {
        metadata = withContext(Dispatchers.IO) { extractVideoDisplayMetadata(videoFile, fallback) }
    }
    val fileAvailable = metadata != null && motion.decoderEnabled
    val dimensions = metadata ?: fallback
    val videoWidthPx = dimensions.displayWidth
    val videoHeightPx = dimensions.displayHeight
    val videoAspectRatio = dimensions.aspectRatio

    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var surfaceRef by remember { mutableStateOf<Surface?>(null) }
    var activeSurfaceTexture by remember { mutableStateOf<SurfaceTexture?>(null) }

    // Keep the previous system bar appearance and user orientation when leaving the viewer.
    val originalOrientation = remember(activity) { activity?.requestedOrientation }
    val bars = remember(activity) {
        activity?.window?.let { WindowCompat.getInsetsController(it, it.decorView) }
    }
    DisposableEffect(bars, activity) {
        val lightStatus = bars?.isAppearanceLightStatusBars
        val lightNavigation = bars?.isAppearanceLightNavigationBars
        val behavior = bars?.systemBarsBehavior
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
        onDispose {
            bars?.show(WindowInsetsCompat.Type.systemBars())
            if (lightStatus != null) bars?.isAppearanceLightStatusBars = lightStatus
            if (lightNavigation != null) bars?.isAppearanceLightNavigationBars = lightNavigation
            if (behavior != null) bars?.systemBarsBehavior = behavior
            if (originalOrientation != null) activity?.requestedOrientation = originalOrientation
        }
    }

    LaunchedEffect(isFullscreen, videoAspectRatio > 1f) {
        isControlsVisible = true
        if (isFullscreen) {
            activity?.requestedOrientation = if (videoAspectRatio > 1f) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            if (originalOrientation != null) activity?.requestedOrientation = originalOrientation
            bars?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun back() {
        if (isFullscreen) isFullscreen = false else motion.close()
    }

    BackHandler { back() }

    fun performSeek(targetMs: Int) {
        val mp = mediaPlayer ?: return
        val safeTarget = targetMs.coerceIn(0, totalDurationMs)
        currentPosMs = safeTarget
        isSeeking = true
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                mp.seekTo(safeTarget.toLong(), MediaPlayer.SEEK_CLOSEST)
            } else {
                mp.seekTo(safeTarget)
            }
        } catch (_: Exception) {
            isSeeking = false
        }
    }

    fun togglePlayPause() {
        val mp = mediaPlayer ?: return
        try {
            if (mp.isPlaying) {
                mp.pause()
                isPlaying = false
                isControlsVisible = true
            } else {
                mp.start()
                isPlaying = true
            }
        } catch (_: Exception) {}
    }

    fun toggleMute() {
        val mp = mediaPlayer ?: return
        try {
            isMuted = !isMuted
            if (isMuted) {
                mp.setVolume(0f, 0f)
            } else {
                mp.setVolume(1.0f, 1.0f)
            }
        } catch (_: Exception) {}
    }

    fun saveClipToGallery() {
        onSaveToGallery { success -> isSavedToGallery = success }
    }

    fun shareVideo() {
        sharingScope.launch { MediaExportHelper.shareVideos(context, listOf(clip)) }
    }

    fun updateVideoDimensions(rawW: Int, rawH: Int) {
        if (rawW <= 0 || rawH <= 0) return
        metadata = dimensions.copy(rawWidth = rawW, rawHeight = rawH)
    }

    // Decoder size changes must not recreate the player.
    DisposableEffect(videoFile, fileAvailable) {
        if (!fileAvailable) {
            onDispose {}
        } else {
            val mp = MediaPlayer().apply {
                try {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .build()
                    )
                    setVolume(1.0f, 1.0f)
                    setDataSource(videoFile.absolutePath)
                    isLooping = true
                    setOnPreparedListener { player ->
                        isPrepared = true
                        val duration = player.duration
                        if (duration in 1..1_800_000) {
                            totalDurationMs = duration
                        } else if (clip.durationSeconds in 1..1800) {
                            totalDurationMs = clip.durationSeconds * 1000
                        }
                        if (player.videoWidth > 0 && player.videoHeight > 0) {
                            updateVideoDimensions(player.videoWidth, player.videoHeight)
                        }
                        surfaceRef?.let {
                            if (it.isValid) {
                                player.setSurface(it)
                            }
                        }
                        player.start()
                        isPlaying = true
                    }
                    setOnVideoSizeChangedListener { _, w, h ->
                        if (w > 0 && h > 0) {
                            updateVideoDimensions(w, h)
                        }
                    }
                    setOnSeekCompleteListener {
                        isSeeking = false
                    }
                    setOnCompletionListener {
                        isPlaying = false
                        currentPosMs = totalDurationMs
                        isControlsVisible = true
                    }
                    prepareAsync()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            mediaPlayer = mp

            onDispose {
                try {
                    if (mp.isPlaying) {
                        mp.stop()
                    }
                    mp.reset()
                    mp.release()
                } catch (_: Exception) {}
                surfaceRef?.release()
                surfaceRef = null
                mediaPlayer = null
            }
        }
    }

    // Progress tracking loop
    LaunchedEffect(isPrepared, isPlaying, isDragging, isSeeking) {
        while (isPrepared && isPlaying && !isDragging && !isSeeking) {
            val mp = mediaPlayer
            if (mp != null) {
                try {
                    if (mp.isPlaying) {
                        currentPosMs = mp.currentPosition
                        val dur = mp.duration
                        if (dur > 0) {
                            totalDurationMs = dur
                        }
                    }
                } catch (_: Exception) {}
            }
            delay(100)
        }
    }

    val controlsTimeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        originalTimeoutMillis = 3200L, containsIcons = true, containsText = true, containsControls = true
    ) ?: 3200L
    var actionCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(isControlsVisible, isPlaying, isPrepared, isDragging, isFullscreen, actionCount) {
        if (isControlsVisible && isPlaying && isPrepared && !isDragging) {
            delay(controlsTimeout)
            isControlsVisible = false
        }
    }

    LaunchedEffect(seekFeedback) {
        if (seekFeedback != null) {
            delay(600)
            seekFeedback = null
        }
    }

    val handleSurfaceReady: (SurfaceTexture, Surface) -> Unit = { st, newSurface ->
        val oldSurface = surfaceRef
        activeSurfaceTexture = st
        surfaceRef = newSurface
        try {
            mediaPlayer?.setSurface(newSurface)
            if (isPrepared && !isPlaying) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    mediaPlayer?.seekTo(currentPosMs.toLong(), MediaPlayer.SEEK_CLOSEST)
                } else {
                    mediaPlayer?.seekTo(currentPosMs)
                }
            }
        } catch (_: Exception) {}
        if (oldSurface != null && oldSurface !== newSurface) {
            try {
                oldSurface.release()
            } catch (_: Exception) {}
        }
    }

    val handleSurfaceDestroyed: (SurfaceTexture) -> Unit = { st ->
        if (activeSurfaceTexture === st) {
            activeSurfaceTexture = null
            try {
                mediaPlayer?.setSurface(null)
            } catch (_: Exception) {}
            try {
                surfaceRef?.release()
            } catch (_: Exception) {}
            surfaceRef = null
        }
    }

    val displayDurationSec = if (clip.durationSeconds in 1..1800) {
        clip.durationSeconds
    } else {
        (totalDurationMs / 1000).coerceIn(1, 300)
    }

    val displayTitle = if (clip.title.lowercase().endsWith(".mp4")) {
        clip.title
    } else {
        "${clip.title}.mp4"
    }

    fun skip(forward: Boolean) {
        if (!isPrepared) return
        actionCount++
        performSeek(currentPosMs + if (forward) 5000 else -5000)
        seekFeedback = Pair(!forward, if (forward) "+5s" else "−5s")
    }

    val showControls = motion.decoderEnabled && (isControlsVisible || !isPlaying)
    val compact = LocalConfiguration.current.screenHeightDp < 480
    val safeInsets = if (isFullscreen) WindowInsets.displayCutout else WindowInsets.safeDrawing

    Box(
        Modifier.fillMaxSize().semantics { paneTitle = "视频播放" }
            .graphicsLayer { alpha = if (motion.origin == null) motion.progress.value else 1f }
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            alpha = .52f * motion.progress.value * (1f - motion.pull / 360.dp.toPx()).coerceIn(0f, 1f)
        }.background(Color.Black))
        // Resize the same TextureView in place. Entering fullscreen must not detach playback.
        VideoPlayerSurface(
            motion = motion, fileAvailable = fileAvailable,
            videoAspectRatio = videoAspectRatio, videoWidthPx = videoWidthPx, videoHeightPx = videoHeightPx,
            seekFeedback = seekFeedback,
            onSurfaceReady = handleSurfaceReady, onSurfaceDestroyed = handleSurfaceDestroyed,
            onToggleControls = { isControlsVisible = !isControlsVisible }, onSkip = ::skip,
            modifier = Modifier.fillMaxSize().pullToClose(motion, enabled = !isDragging)
                .sharedVideoFrame(motion)
                .background(Brush.verticalGradient(listOf(Color(0xFF101824), Color.Black, Color(0xFF080C13))))
                .then(if (isFullscreen) Modifier else Modifier.windowInsetsPadding(safeInsets))
        )

        AnimatedVisibility(
            visible = showControls, modifier = Modifier.align(Alignment.TopCenter).previewControls(motion),
            enter = fadeIn(tween(170)) + slideInVertically(tween(215)) { -it / 4 },
            exit = fadeOut(tween(155)) + slideOutVertically(tween(190)) { -it / 4 }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().background(
                    // Keep the scrim opaque behind both lines, even over a bright recorded status bar.
                    Brush.verticalGradient(
                        0f to Color(0xF9080D15),
                        .56f to Color(0xE6080D15),
                        .72f to Color(0xD4080D15),
                        1f to Color(0x00080D15)
                    )
                ).windowInsetsPadding(safeInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                    .padding(start = 4.dp, end = 6.dp, top = if (compact) 0.dp else 8.dp, bottom = 30.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = ::back, modifier = Modifier.testTag("player_close_btn")) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack, if (isFullscreen) "退出全屏" else "关闭",
                        tint = PureWhite
                    )
                }
                Column(
                    Modifier.weight(1f).padding(horizontal = 5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        displayTitle, color = PureWhite, fontSize = 15.sp, lineHeight = 21.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${clip.gameName}  ·  ${clip.resolution.replace('x', '×')}  ·  $displayDurationSec 秒",
                        color = PlayerCaption, fontSize = 12.sp, lineHeight = 16.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                if (!clip.isTrashed) {
                    IconButton(
                        onClick = { actionCount++; saveClipToGallery() }, enabled = !saving,
                        modifier = Modifier.testTag("save_to_gallery_btn")
                    ) {
                        if (saving) {
                            CircularProgressIndicator(
                                Modifier.size(20.dp), color = AccentOnDark, strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                if (isSavedToGallery) Icons.Filled.Check else Icons.Filled.Download,
                                if (isSavedToGallery) "已保存" else "存相册",
                                tint = if (isSavedToGallery) AccentOnDark else PureWhite
                            )
                        }
                    }
                }
                IconButton(onClick = ::shareVideo, modifier = Modifier.testTag("share_replay_btn")) {
                    Icon(Icons.Filled.Share, "分享", tint = PureWhite, modifier = Modifier.size(22.dp))
                }
            }
        }

        AnimatedVisibility(
            visible = showControls, modifier = Modifier.align(Alignment.BottomCenter).previewControls(motion),
            enter = fadeIn(tween(170)) + slideInVertically(tween(215)) { it / 4 },
            exit = fadeOut(tween(155)) + slideOutVertically(tween(190)) { it / 4 }
        ) {
            Box(
                Modifier.fillMaxWidth().background(
                    Brush.verticalGradient(
                        0f to Color(0x00050910),
                        .26f to Color(0xD9050910),
                        .60f to Color(0xED050910),
                        1f to Color(0xFA050910)
                    )
                ).windowInsetsPadding(safeInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .padding(top = 28.dp, bottom = if (compact) 4.dp else 14.dp),
                contentAlignment = Alignment.Center
            ) {
                // Reading the clock here limits progress updates to the visible timeline.
                val position = if (isDragging) dragProgressMs.toInt() else currentPosMs
                PlaybackControls(
                    position = position, duration = totalDurationMs,
                    onDrag = { isDragging = true; dragProgressMs = it },
                    onDragFinished = {
                        isDragging = false
                        performSeek(dragProgressMs.toInt())
                    },
                    playing = isPlaying, muted = isMuted, fullscreen = isFullscreen,
                    onPlayPause = ::togglePlayPause,
                    onSkip = ::skip,
                    onReplay = { actionCount++; performSeek(0) },
                    onMute = { actionCount++; toggleMute() },
                    onFullscreen = { isFullscreen = !isFullscreen }
                )
            }
        }
    }
}

@Composable
private fun PlaybackControls(
    position: Int,
    duration: Int,
    onDrag: (Float) -> Unit,
    onDragFinished: () -> Unit,
    playing: Boolean,
    muted: Boolean,
    fullscreen: Boolean,
    onPlayPause: () -> Unit,
    onSkip: (Boolean) -> Unit,
    onReplay: () -> Unit,
    onMute: () -> Unit,
    onFullscreen: () -> Unit
) {
    BoxWithConstraints(Modifier.widthIn(max = 820.dp).fillMaxWidth()) {
        val outer = ((maxWidth - 288.dp) / 2).coerceIn(0.dp, 16.dp)
        val buttonSize = ((maxWidth - outer * 2) / 6).coerceAtMost(48.dp)
        val button = Modifier.size(buttonSize)
        Column(Modifier.fillMaxWidth().padding(horizontal = outer)) {
            Row(
                Modifier.padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    remember(position / 1000) { formatDurationMs(position) },
                    color = PureWhite, fontSize = 12.sp, maxLines = 1,
                    fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold
                )
                ReplaySlider(
                    value = position.coerceIn(0, duration).toFloat(), onValueChange = onDrag,
                    onValueChangeFinished = onDragFinished, valueRange = 0f..duration.toFloat().coerceAtLeast(1f),
                    modifier = Modifier.weight(1f), inverse = true
                )
                Text(
                    remember(duration / 1000) { formatDurationMs(duration) },
                    color = PlayerCaption, fontSize = 12.sp, fontFamily = FontFamily.Monospace, maxLines = 1
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onPlayPause,
                    modifier = button.testTag("player_play_pause_btn")
                        .background(PureWhite, CircleShape)
                ) {
                    Icon(
                        if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        if (playing) "暂停" else "播放", tint = PlayerSurface,
                        modifier = Modifier.size(26.dp)
                    )
                }
                IconButton(onClick = { onSkip(false) }, modifier = button) {
                    Icon(Icons.Default.FastRewind, "快退5秒", tint = PureWhite)
                }
                IconButton(onClick = { onSkip(true) }, modifier = button) {
                    Icon(Icons.Default.FastForward, "快进5秒", tint = PureWhite)
                }
                IconButton(onClick = onReplay, modifier = button) {
                    Icon(Icons.Default.Replay, "重播", tint = PlayerCaption, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onMute, modifier = button) {
                    Icon(
                        if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        "静音切换", tint = if (muted) AccentOnDark else PureWhite
                    )
                }
                IconButton(onClick = onFullscreen, modifier = button.testTag("player_fullscreen_btn")) {
                    Icon(
                        if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        if (fullscreen) "退出全屏" else "全屏播放", tint = PureWhite, modifier = Modifier.size(27.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoPlayerSurface(
    motion: VideoPreviewMotion,
    fileAvailable: Boolean,
    videoAspectRatio: Float,
    videoWidthPx: Int,
    videoHeightPx: Int,
    seekFeedback: Pair<Boolean, String>?,
    onSurfaceReady: (SurfaceTexture, Surface) -> Unit,
    onSurfaceDestroyed: (SurfaceTexture) -> Unit,
    onToggleControls: () -> Unit,
    onSkip: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeAspectRatio = videoAspectRatio.coerceIn(0.35f, 3.0f)
    val skip by rememberUpdatedState(onSkip)
    val toggle by rememberUpdatedState(onToggleControls)

    Box(
        modifier = modifier.semantics {
            onClick("显示或隐藏播放控件") { onToggleControls(); true }
        }.pointerInput(Unit) {
            detectTapGestures(
                onTap = { toggle() },
                onDoubleTap = { skip(it.x >= size.width / 2f) }
            )
        },
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            val containerRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else safeAspectRatio
            val fittedVideoModifier = if (containerRatio > safeAspectRatio) {
                Modifier
                    .fillMaxHeight()
                    .aspectRatio(safeAspectRatio)
            } else {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(safeAspectRatio)
            }

            Box(
                modifier = fittedVideoModifier.onGloballyPositioned {
                    val bounds = it.boundsInRoot()
                    if (!bounds.isEmpty) motion.videoBounds = bounds
                },
                contentAlignment = Alignment.Center
            ) {
                if (fileAvailable) {
                    AndroidView(
                        factory = { ctx ->
                            PlaybackTextureView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                                        fitToView(width, height)
                                        onSurfaceReady(st, Surface(st))
                                    }

                                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                                        fitToView(width, height)
                                    }

                                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                        motion.rendered = false
                                        onSurfaceDestroyed(st)
                                        return true
                                    }

                                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
                                        if (!motion.rendered) motion.rendered = true
                                    }
                                }
                                if (isAvailable) surfaceTexture?.let { onSurfaceReady(it, Surface(it)) }
                            }
                        },
                        update = { it.setVideoSize(videoWidthPx, videoHeightPx) },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Double-tap seek feedback badge (-5s / +5s)
        seekFeedback?.let { (isLeft, label) ->
            Box(
                modifier = Modifier
                    .align(if (isLeft) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 24.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (isLeft) Icons.Default.FastRewind else Icons.Default.FastForward,
                        contentDescription = label,
                        tint = PureWhite,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = label,
                        color = PureWhite,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

private class PlaybackTextureView(context: Context) : TextureView(context) {
    private val fitMatrix = Matrix()
    private var videoWidth = 0
    private var videoHeight = 0

    fun setVideoSize(sourceWidth: Int, sourceHeight: Int) {
        if (videoWidth == sourceWidth && videoHeight == sourceHeight) return
        videoWidth = sourceWidth
        videoHeight = sourceHeight
        fitToView(width, height)
    }

    fun fitToView(viewWidth: Int, viewHeight: Int) {
        if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) return
        val viewRatio = viewWidth.toFloat() / viewHeight
        val videoRatio = videoWidth.toFloat() / videoHeight
        val scaleX = (videoRatio / viewRatio).coerceAtMost(1f)
        val scaleY = (viewRatio / videoRatio).coerceAtMost(1f)
        fitMatrix.setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
        setTransform(fitMatrix)
    }
}

private fun extractVideoDisplayMetadata(videoFile: File, fallback: VideoDisplayMeta): VideoDisplayMeta? {
    if (!videoFile.isFile) return null
    val retriever = try { MediaMetadataRetriever() } catch (_: Exception) { return fallback }
    return try {
        retriever.setDataSource(videoFile.absolutePath)
        val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            ?.takeIf { it > 0 } ?: fallback.rawWidth
        val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            ?.takeIf { it > 0 } ?: fallback.rawHeight
        val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
            ?: 0
        VideoDisplayMeta(rawW, rawH, rotation)
    } catch (_: Exception) {
        fallback
    } finally {
        try {
            retriever.release()
        } catch (_: Exception) {}
    }
}

private fun parseResolutionDimensions(resolution: String): Pair<Int, Int> {
    val parts = resolution.lowercase().split("x")
    if (parts.size == 2) {
        val w = parts[0].trim().toIntOrNull()
        val h = parts[1].trim().toIntOrNull()
        if (w != null && h != null && w > 0 && h > 0) {
            return Pair(w, h)
        }
    }
    return Pair(1920, 1080)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun formatDurationMs(millis: Int): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format("%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}
