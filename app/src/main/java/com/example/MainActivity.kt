package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.screens.VideoPreview
import com.example.ui.components.ReplayDock
import com.example.ui.components.replayPageWidth
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.GameModeScreen
import com.example.ui.screens.ReplayLibraryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VideoPlayerDialog
import com.example.ui.theme.AppBackground
import com.example.ui.theme.AppBackgroundGradientTop
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.ReplayViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: ReplayViewModel by viewModels()
    private var lastVolumeDownTimestamp = 0L

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        // Permission result handled
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.DKGRAY)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)

        requestRequiredPermissions()

        setContent {
            MyApplicationTheme {
                GameReplayApp(viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshSystemState()
        val isBufferingNow = com.example.service.ReplayRecorderService.syncAndVerifyState(this)
        com.example.service.ReplayTileService.requestTileUpdate(this)

        if (isBufferingNow && viewModel.settings.value.floatingButtonEnabled && android.provider.Settings.canDrawOverlays(this)) {
            com.example.service.FloatingOverlayService.start(this)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val currentSettings = viewModel.settings.value
        if (currentSettings.volumeKeyShortcutEnabled && keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            val now = System.currentTimeMillis()
            if (now - lastVolumeDownTimestamp < 650) {
                viewModel.triggerSaveReplay()
                Toast.makeText(this, "已触发音量键快捷保存", Toast.LENGTH_SHORT).show()
                lastVolumeDownTimestamp = 0L
                return true
            }
            lastVolumeDownTimestamp = now
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun requestRequiredPermissions() {
        val permissionsToRequest = mutableListOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
                permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            permissionsToRequest.add(Manifest.permission.RECORD_AUDIO)
        }

        if (permissionsToRequest.isNotEmpty()) {
            permissionLauncher.launch(permissionsToRequest.toTypedArray())
        }
    }
}

enum class NavigationTab(val title: String, val selectedIcon: ImageVector, val unselectedIcon: ImageVector) {
    HOME("首页", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    LIBRARY("视频库", Icons.Filled.Movie, Icons.Outlined.Movie),
    GAMEMODE("游戏模式", Icons.Filled.SportsEsports, Icons.Outlined.SportsEsports),
    SETTINGS("设置", Icons.Filled.Settings, Icons.Outlined.Settings)
}

private enum class PageMotion { Fade, Push, Pop }
private data class Page(val tab: NavigationTab, val motion: PageMotion)

@Composable
private fun ReplayPages(destination: Page, content: @Composable (NavigationTab) -> Unit) {
    val pageState = rememberSaveableStateHolder()
    AnimatedContent(
        targetState = destination,
        modifier = Modifier.fillMaxSize().clipToBounds(),
        contentKey = { it.tab },
        label = "Page navigation",
        transitionSpec = {
            val transition = when (targetState.motion) {
                PageMotion.Push -> {
                    val enter = slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it }
                    (enter togetherWith ExitTransition.KeepUntilTransitionsFinished)
                        .apply { targetContentZIndex = 1f }
                }
                PageMotion.Pop -> {
                    val exit = slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { it }
                    (EnterTransition.None togetherWith exit).apply { targetContentZIndex = -1f }
                }
                PageMotion.Fade -> fadeIn(tween(220)) togetherWith fadeOut(tween(220))
            }
            transition using null
        }
    ) { page ->
        val fullWidth = page.tab == NavigationTab.HOME || page.tab == NavigationTab.GAMEMODE
        val frame = Modifier.fillMaxSize().background(AppBackground)
            .then(if (fullWidth) Modifier else Modifier.replayPageWidth())
        // Exiting pages remain visible for the transition, but must not accept input.
        val interactiveFrame = if (page.tab == destination.tab) frame else frame
            .clearAndSetSemantics { }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            }
        pageState.SaveableStateProvider(page.tab) {
            Box(interactiveFrame) {
                content(page.tab)
            }
        }
    }
}

@Composable
fun GameReplayApp(viewModel: ReplayViewModel) {
    val context = LocalContext.current
    var destination by remember { mutableStateOf(Page(NavigationTab.HOME, PageMotion.Fade)) }
    val currentTab = destination.tab
    fun navigate(tab: NavigationTab, motion: PageMotion = PageMotion.Fade) {
        if (tab == destination.tab) return
        destination = Page(tab, motion)
    }
    val statusColor = animateColorAsState(
        targetValue = when (currentTab) {
            NavigationTab.HOME -> AppBackgroundGradientTop
            NavigationTab.GAMEMODE -> Color(0xFFE0EEFF)
            else -> AppBackground
        },
        animationSpec = tween(220), label = "Header background"
    )
    var activePreview by remember { mutableStateOf<VideoPreview?>(null) }
    // null means browsing. An empty set keeps selection mode open for "全选".
    var librarySelection by remember { mutableStateOf<Set<Long>?>(null) }
    val activity = context as? android.app.Activity

    androidx.activity.compose.BackHandler(enabled = activePreview == null) {
        if (librarySelection != null) {
            librarySelection = null
        } else if (currentTab != NavigationTab.HOME) {
            val backMotion = if (destination.motion == PageMotion.Push) PageMotion.Pop else PageMotion.Fade
            navigate(NavigationTab.HOME, backMotion)
        } else {
            activity?.moveTaskToBack(true)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize().then(
                if (activePreview != null) Modifier.clearAndSetSemantics { } else Modifier
            ),
            containerColor = AppBackground,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = navigation@{
                if (currentTab == NavigationTab.LIBRARY && librarySelection != null) return@navigation
                ReplayDock(currentTab) { navigate(it) }
            }
        ) { innerPadding ->
            // Let pages scroll behind the floating dock. Only the end of each list needs clearance.
            val dockPadding = innerPadding.calculateBottomPadding()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .drawBehind { drawRect(statusColor.value) }
                    .statusBarsPadding()
                    .background(AppBackground)
            ) {
                ReplayPages(destination) { tab ->
                    when (tab) {
                        NavigationTab.HOME -> {
                            val dashboardState by viewModel.dashboardState.collectAsStateWithLifecycle()
                            val settings by viewModel.settings.collectAsStateWithLifecycle()
                            DashboardScreen(
                                dockPadding = dockPadding,
                                state = dashboardState,
                                settings = settings,
                                onStartReplay = { resultCode, resultData ->
                                    viewModel.startReplayEngine(resultCode, resultData)
                                },
                                onStopReplay = {
                                    viewModel.stopReplayEngine()
                                },
                                onTriggerSave = { title ->
                                    viewModel.triggerSaveReplay(title)
                                },
                                onToggleFloatingOverlay = { enabled ->
                                    viewModel.toggleFloatingOverlay(enabled)
                                },
                                onSelectGame = { game ->
                                    viewModel.updateSettings(settings.copy(currentGameTitle = game))
                                },
                                onNavigateToLibrary = { navigate(NavigationTab.LIBRARY, PageMotion.Push) },
                                onNavigateToGameMode = { navigate(NavigationTab.GAMEMODE, PageMotion.Push) },
                                onNavigateToSettings = { navigate(NavigationTab.SETTINGS, PageMotion.Push) }
                            )
                        }
                        NavigationTab.LIBRARY -> {
                            val clips by viewModel.clips.collectAsStateWithLifecycle()
                            val totalStorageUsed by viewModel.totalStorageUsed.collectAsStateWithLifecycle()
                            val galleryProgress by viewModel.galleryProgress.collectAsStateWithLifecycle()
                            val deleting by viewModel.deleting.collectAsStateWithLifecycle()
                            ReplayLibraryScreen(
                                dockPadding = dockPadding,
                                clips = clips,
                                totalStorageUsed = totalStorageUsed,
                                selection = librarySelection,
                                onSelect = { librarySelection = it },
                                galleryProgress = galleryProgress,
                                onSaveClips = { viewModel.saveClipsToGallery(it) },
                                preview = activePreview,
                                onPlayClip = { if (currentTab == NavigationTab.LIBRARY) activePreview = it },
                                onDeleteClips = viewModel::deleteClips,
                                deleting = deleting,
                                onUpdateTitle = viewModel::updateClipTitle,
                                onSetFavorites = viewModel::setFavorites,
                                onSetTrashed = viewModel::setTrashed
                            )
                        }
                        NavigationTab.GAMEMODE -> {
                            val settings by viewModel.settings.collectAsStateWithLifecycle()
                            val games by viewModel.detectedGames.collectAsStateWithLifecycle()
                            GameModeScreen(
                                dockPadding = dockPadding,
                                settings = settings,
                                detectedGames = games,
                                onToggleGameMode = { enabled ->
                                    viewModel.updateSettings(settings.copy(isGameModeActive = enabled))
                                },
                                onSelectGame = { game ->
                                    viewModel.updateSettings(settings.copy(currentGameTitle = game))
                                },
                                onLaunchGame = { game ->
                                    viewModel.launchGameAndSelect(game)
                                },
                                onUpdateSettings = { newSettings ->
                                    viewModel.updateSettings(newSettings)
                                }
                            )
                        }
                        NavigationTab.SETTINGS -> {
                            val settings by viewModel.settings.collectAsStateWithLifecycle()
                            val totalStorageUsed by viewModel.totalStorageUsed.collectAsStateWithLifecycle()
                            SettingsScreen(
                                dockPadding = dockPadding,
                                settings = settings,
                                totalStorageUsed = totalStorageUsed,
                                onUpdateSettings = { newSettings ->
                                    viewModel.updateSettings(newSettings)
                                },
                                onClearBufferCache = {
                                    viewModel.clearBufferCache()
                                }
                            )
                        }
                    }
                }
            }
        }

        activePreview?.let { preview ->
            val galleryProgress by viewModel.galleryProgress.collectAsStateWithLifecycle()
            VideoPlayerDialog(
                preview = preview,
                onDismiss = { activePreview = null },
                saving = galleryProgress != null,
                onSaveToGallery = { completed -> viewModel.saveClipsToGallery(listOf(preview.clip), completed) }
            )
        }
    }
}
