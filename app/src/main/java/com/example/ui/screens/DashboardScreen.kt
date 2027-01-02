package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.ReplaySettings
import com.example.engine.InstalledGame
import com.example.ui.components.PanelShape
import com.example.service.ReplayAccessibilityService
import com.example.service.ReplayTilePlacement
import com.example.service.ReplayTilePlacement.State as TilePlacement
import com.example.ui.components.ReplayPanel
import com.example.ui.components.ReplaySearchField
import com.example.ui.components.ReplaySwitch
import com.example.ui.components.isCompactLandscape
import com.example.ui.components.replayPageWidth
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.Accent
import com.example.ui.theme.AccentTint
import com.example.ui.theme.AppBackground
import com.example.ui.theme.AppBackgroundGradientTop
import com.example.ui.theme.TextBody
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftGreen
import com.example.ui.theme.SoftGreenBg
import com.example.ui.theme.SoftOrange
import com.example.ui.theme.SoftOrangeBg
import com.example.ui.theme.SubtleSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextTitle
import com.example.ui.viewmodel.DashboardUiState
import java.util.Locale
import java.text.SimpleDateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DashboardScreen(
    state: DashboardUiState,
    settings: ReplaySettings,
    dockPadding: Dp,
    onStartReplay: (Int, Intent?) -> Unit,
    onStopReplay: () -> Unit,
    onTriggerSave: (String?) -> Unit,
    onToggleFloatingOverlay: (Boolean) -> Unit,
    onSelectGame: (String) -> Unit,
    onNavigateToLibrary: () -> Unit = {},
    onNavigateToGameMode: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val isAccessibilityBridgeEnabled by ReplayAccessibilityService.isAccessibilityActive.collectAsState()

    var showGamePicker by remember { mutableStateOf(false) }
    var gameSearchQuery by remember { mutableStateOf("") }

    val installedGameTitles = remember(state.detectedGames) {
        state.detectedGames.map { it.title }.distinct()
    }

    val selectedGame = remember(state.detectedGames, settings.currentGameTitle) {
        state.detectedGames.firstOrNull { it.title == settings.currentGameTitle }
    }

    val filteredGames = remember(installedGameTitles, gameSearchQuery) {
        if (gameSearchQuery.isBlank()) installedGameTitles
        else installedGameTitles.filter { it.contains(gameSearchQuery, ignoreCase = true) }
    }

    val projectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            onStartReplay(result.resultCode, result.data)
        }
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        if (Settings.canDrawOverlays(context)) {
            onToggleFloatingOverlay(true)
        }
    }

    fun requestStartScreenCapture() {
        val projectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val captureIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val config = MediaProjectionConfig.createConfigForDefaultDisplay()
            projectionManager.createScreenCaptureIntent(config)
        } else {
            projectionManager.createScreenCaptureIntent()
        }
        projectionLauncher.launch(captureIntent)
    }

    fun requestOverlayPermission() {
        overlayPermissionLauncher.launch(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
        )
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val usable = maxWidth / LocalDensity.current.fontScale
            val wide = maxWidth >= 640.dp && usable >= 600.dp
            ReplaySky(Modifier.matchParentSize(), wide, largeText = usable < 274.dp)

            @Composable
            fun Header(modifier: Modifier) {
                Box(modifier) {
                    ReplayHero(state, settings.bufferDurationSeconds) { checked ->
                        if (checked) requestStartScreenCapture() else onStopReplay()
                    }
                }
                Box(modifier) {
                    RecordingOverview(settings, onNavigateToSettings, onNavigateToGameMode)
                }
            }
            if (wide) {
                Row(Modifier.replayPageWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Header(Modifier.weight(1f))
                }
            } else {
                Column(Modifier.replayPageWidth()) { Header(Modifier.fillMaxWidth()) }
            }
        }

        Column(Modifier.replayPageWidth().padding(horizontal = 16.dp)) {
            if (state.isBuffering && state.isMicSilencedBySystem) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .let { mod ->
                            if (!isAccessibilityBridgeEnabled) {
                                mod.clickable {
                                    ReplayAccessibilityService.openAccessibilitySettings(context)
                                    Toast.makeText(
                                        context,
                                        "可尝试开启「Game Replay Pro 连麦收音辅助」",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            } else {
                                mod
                            }
                        },
                    shape = RoundedCornerShape(10.dp),
                    color = SoftOrangeBg
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isAccessibilityBridgeEnabled) {
                                "系统已将麦克风静音，自动均衡无法恢复未采集到的人声"
                            } else {
                                "麦克风被系统静音，可尝试开启「连麦收音辅助」"
                            },
                            color = SoftOrange,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.weight(1f)
                        )
                        if (!isAccessibilityBridgeEnabled) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = SoftOrange,
                                modifier = Modifier.testTag("btn_dashboard_enable_a11y")
                            ) {
                                Text(
                                    text = "去开启",
                                    color = PureWhite,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
            GameActions(
                game = settings.currentGameTitle,
                installedGame = selectedGame,
                expanded = showGamePicker,
                saving = state.isSavingClip,
                onToggle = { showGamePicker = !showGamePicker },
                onLibrary = onNavigateToLibrary,
                onSave = {
                    if (state.isBuffering) {
                        onTriggerSave(null)
                        Toast.makeText(context, "正在合成回录视频，请稍候...", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "请先打开右上角开关启动游戏回录", Toast.LENGTH_SHORT).show()
                    }
                },
            )
            AnimatedVisibility(
                visible = showGamePicker,
                enter = fadeIn(tween(150)) + expandVertically(expandFrom = Alignment.Top),
                exit = fadeOut(tween(110)) + shrinkVertically(shrinkTowards = Alignment.Top)
            ) {
                ReplayPanel(modifier = Modifier.padding(top = 12.dp), padding = PaddingValues(12.dp)) {
                    ReplaySearchField(
                        query = gameSearchQuery, placeholder = "输入已安装的游戏名称",
                        onQueryChange = { gameSearchQuery = it }
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    if (filteredGames.isEmpty()) {
                        Text(
                            text = if (installedGameTitles.isEmpty()) "暂未发现已安装的游戏" else "未找到匹配的本机游戏",
                            color = TextMuted,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(filteredGames) { gameTitle ->
                                val isSelected = settings.currentGameTitle == gameTitle
                                Surface(
                                    shape = CircleShape,
                                    color = if (isSelected) AccentTint else SubtleSurface,
                                    border = BorderStroke(1.dp, if (isSelected) Accent else BorderSubtle),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            onSelectGame(gameTitle)
                                            showGamePicker = false
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = Accent,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                        }
                                        Text(
                                            text = gameTitle,
                                            color = if (isSelected) Accent else TextTitle,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            QuickControls(
                enabled = settings.floatingButtonEnabled,
                needsPermission = settings.floatingButtonEnabled && !state.hasOverlayPermission,
                onAuthorize = ::requestOverlayPermission,
                onSwitch = { checked ->
                    if (checked && !Settings.canDrawOverlays(context)) {
                        requestOverlayPermission()
                    } else {
                        onToggleFloatingOverlay(checked)
                    }
                },
                onAddTile = { ReplayTilePlacement.requestAdd(context) }
            )
            Spacer(Modifier.height(16.dp + dockPadding))
        }
    }
}

@Composable
private fun ReplaySky(modifier: Modifier, wide: Boolean, largeText: Boolean) {
    val resources = LocalContext.current.resources
    val sky by produceState<ImageBitmap?>(null, resources) {
        value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeResource(resources, R.drawable.replay_sky)?.asImageBitmap()
        }
    }
    // Fade to the same colors as the system bar above and the page below the panel.
    Box(modifier) {
        val coverage = when {
            wide -> 1f
            largeText -> .62f
            else -> .80f
        }
        Box(
            Modifier.fillMaxWidth().fillMaxHeight(coverage).clipToBounds().drawWithCache {
                val top = AppBackgroundGradientTop
                val clearSky = top.copy(alpha = 0f)
                val clearPage = AppBackground.copy(alpha = 0f)
                val fade = Brush.verticalGradient(
                    0f to top, .26f to clearSky, .54f to clearPage,
                    .74f to AppBackground.copy(alpha = if (largeText) .62f else .42f),
                    .95f to AppBackground, 1f to AppBackground
                )
                val veil = Brush.horizontalGradient(
                    0f to PureWhite.copy(alpha = .38f),
                    .4f to PureWhite.copy(alpha = if (largeText) .52f else .36f),
                    .78f to PureWhite.copy(alpha = if (largeText) .2f else 0f),
                    1f to PureWhite.copy(alpha = 0f)
                )
                val edge = if (wide) Brush.horizontalGradient(.46f to clearPage, .54f to AppBackground) else null
                onDrawWithContent {
                    drawContent()
                    drawRect(veil)
                    if (edge != null) drawRect(edge)
                    drawRect(fade)
                }
            }
        ) {
            sky?.let {
                Image(
                    bitmap = it, contentDescription = null,
                    // End the bitmap inside the opaque fade to avoid a stray edge after pixel rounding.
                    modifier = Modifier.fillMaxWidth(if (wide) .54f else 1f).fillMaxHeight().padding(bottom = 4.dp),
                    contentScale = ContentScale.Crop,
                    alignment = when {
                        wide -> Alignment.TopEnd
                        largeText -> BiasAlignment(.64f, 0f)
                        else -> BiasAlignment(.94f, -.4f)
                    }
                )
            }
        }
    }
}

@Composable
private fun ReplayHero(state: DashboardUiState, duration: Int, onSwitch: (Boolean) -> Unit) {
    val landscape = isCompactLandscape()
    val density = LocalDensity.current
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp)
            .padding(top = if (landscape) 0.dp else 12.dp, bottom = if (landscape) 12.dp else 24.dp)
    ) {
        val textWidth = maxWidth / density.fontScale
        val stackedDate = textWidth < 264.dp
        val date = remember { SimpleDateFormat("M月d日  E", Locale.CHINA).format(Date()) }
        val digitSize = with(density) {
            minOf((if (landscape) 46.sp else 54.sp).toDp(), maxWidth * .19f).toSp()
        }
        Column {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(if (stackedDate) Modifier.weight(1f) else Modifier) {
                    Text(
                        "游戏回录", color = TextTitle, fontWeight = FontWeight.Bold,
                        fontSize = 26.sp, lineHeight = 36.sp, letterSpacing = (-.5).sp
                    )
                    if (stackedDate) ReplayDate(date)
                }
                if (!stackedDate) {
                    ReplayDate(date)
                    Spacer(Modifier.weight(1f))
                }
                ReplaySwitch(
                    checked = state.isRunning, onCheckedChange = onSwitch, label = "游戏回录",
                    modifier = Modifier.testTag("main_replay_switch")
                )
            }
            Spacer(Modifier.height(if (landscape) 4.dp else 12.dp))
            ReplayStatus(state, narrow = textWidth < 268.dp)
            Spacer(Modifier.height(4.dp))
            val seconds = if (state.isBuffering) state.bufferedSeconds.coerceAtLeast(0) else 0
            val timer = remember(seconds) { String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60) }
            Text(
                timer, color = TextTitle, fontSize = digitSize, lineHeight = digitSize * 1.1f,
                fontWeight = FontWeight.SemiBold, letterSpacing = (-.04).em,
                style = TextStyle(fontFeatureSettings = "tnum"), maxLines = 1, softWrap = false,
                modifier = Modifier.clearAndSetSemantics { contentDescription = "已缓存 $seconds 秒" }
            )
            Spacer(Modifier.height(if (landscape) 4.dp else 8.dp))
            BufferSummary(seconds, duration)
        }
    }
}

@Composable
private fun ReplayDate(date: String) {
    Text(date, color = TextBody, style = MaterialTheme.typography.labelMedium, letterSpacing = .2.sp)
}

@Composable
private fun ReplayStatus(state: DashboardUiState, narrow: Boolean) {
    val warning = state.isBuffering && state.isMicSilencedBySystem
    val color by animateColorAsState(
        when {
            warning -> SoftOrange
            state.isBuffering -> SoftGreen
            else -> Accent
        }, label = "Replay status"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.size(6.dp).background(color, CircleShape))
        Text(
            when {
                warning -> "麦克风已静音"
                state.isBuffering -> if (narrow) "回录中" else "低功耗回录中"
                state.isRunning -> "准备中"
                else -> "待机中"
            },
            style = MaterialTheme.typography.labelMedium, letterSpacing = .2.sp,
            color = if (state.isBuffering) color else TextBody
        )
    }
}

@Composable
private fun BufferSummary(seconds: Int, duration: Int) {
    val fraction = (seconds.toFloat() / duration.coerceAtLeast(1)).coerceIn(0f, 1f)
    Text(
        buildAnnotatedString {
            append("已缓存 ")
            withStyle(SpanStyle(color = TextTitle, fontWeight = FontWeight.Bold)) {
                append("${(fraction * 100).toInt()}%")
            }
            append("  ·  上限\u00a0$duration\u00a0秒")
        },
        color = TextBody, style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.testTag("buffer_meter").clearAndSetSemantics {
            contentDescription = "缓存进度，最多缓存 $duration 秒"
            progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
        }
    )
}

@Composable
private fun RecordingOverview(settings: ReplaySettings, onSettings: () -> Unit, onGameMode: () -> Unit) {
    val native = settings.resolutionLabel.contains("原生")
    val resolution = when {
        native -> "原生"
        settings.resolutionHeight >= 1440 || settings.resolutionLabel.contains("2K") -> "2K"
        settings.resolutionHeight >= 1080 || settings.resolutionLabel.contains("1080") -> "1080P"
        else -> "720P"
    }
    val metrics = listOf(
        ReplayMetric(
            "分辨率", resolution, "", if (settings.autoDetectOrientation) "自动横竖屏" else "固定比例"
        ),
        ReplayMetric("帧率", settings.fps.toString(), "FPS", "${settings.bitrateMbps} Mbps"),
        ReplayMetric("回录时长", settings.bufferDurationSeconds.toString(), "秒", settings.videoCodec)
    )
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .shadow(4.dp, PanelShape, ambientColor = TextTitle.copy(alpha = .09f), spotColor = Accent.copy(alpha = .12f)),
        shape = PanelShape, color = PureWhite.copy(alpha = .97f)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val usableWidth = maxWidth / LocalDensity.current.fontScale
            val stack = usableWidth < 244.dp
            Column {
                if (stack) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        metrics.forEach { metric -> LargeTypeMetric(metric) }
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = if (isCompactLandscape()) 10.dp else 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        metrics.forEach { metric ->
                            Metric(metric, compact = usableWidth < 296.dp, modifier = Modifier.weight(1f))
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = BorderSubtle)
                @Composable
                fun Actions(modifier: Modifier) {
                    OverviewAction("回录设置", Icons.Filled.Videocam, onSettings, modifier)
                    if (!stack) VerticalDivider(Modifier.height(20.dp), color = BorderSubtle)
                    OverviewAction("游戏模式", Icons.Filled.SportsEsports, onGameMode, modifier, settings.isGameModeActive)
                }
                if (stack) {
                    Column { Actions(Modifier.fillMaxWidth()) }
                } else {
                    Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Actions(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private data class ReplayMetric(
    val label: String, val number: String, val unit: String, val detail: String
)

@Composable
private fun LargeTypeMetric(metric: ReplayMetric) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(metric.label, color = TextBody, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            Text(
                listOf(metric.number, metric.unit).joinToString(" ").trimEnd(),
                color = TextTitle, style = MaterialTheme.typography.titleSmall
            )
        }
        Text(metric.detail, color = TextMuted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Metric(metric: ReplayMetric, compact: Boolean, modifier: Modifier) {
    val density = LocalDensity.current
    // Align the tracks even when CJK and Latin fonts have different intrinsic heights.
    val valueHeight = with(density) { (if (compact) 27.sp else 31.sp).toDp() }
    val detailHeight = with(density) { 19.sp.toDp() }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(metric.label, color = TextMuted, style = MaterialTheme.typography.labelMedium, letterSpacing = .2.sp)
        Spacer(Modifier.height(4.dp))
        Text(
            buildAnnotatedString {
                append(metric.number)
                if (metric.unit.isNotEmpty()) {
                    withStyle(SpanStyle(fontSize = if (compact) 11.sp else 12.sp, fontWeight = FontWeight.Medium)) {
                        append(" ${metric.unit}")
                    }
                }
            },
            fontSize = if (compact) 18.sp else 21.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = (-.4).sp, lineHeight = if (compact) 24.sp else 28.sp,
            color = TextTitle, textAlign = TextAlign.Center,
            modifier = Modifier.heightIn(min = valueHeight).wrapContentHeight()
        )
        Spacer(Modifier.height(2.dp))
        Text(
            metric.detail, color = TextMuted, style = MaterialTheme.typography.bodySmall,
            letterSpacing = .3.sp, textAlign = TextAlign.Center,
            modifier = Modifier.heightIn(min = detailHeight).wrapContentHeight()
        )
    }
}

@Composable
private fun OverviewAction(
    title: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier, active: Boolean = false
) {
    Row(
        modifier.clickable(onClick = onClick).heightIn(min = 52.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        Icon(icon, null, tint = if (active) SoftGreen else Accent, modifier = Modifier.size(20.dp).padding(top = 1.dp))
        Text(title, color = if (active) SoftGreen else TextTitle, style = MaterialTheme.typography.labelLarge)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextMuted.copy(alpha = .74f), modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun GameActions(
    game: String, installedGame: InstalledGame?, expanded: Boolean, saving: Boolean,
    onToggle: () -> Unit, onLibrary: () -> Unit, onSave: () -> Unit
) {
    Spacer(Modifier.height(12.dp))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth / LocalDensity.current.fontScale
        val stack = width < 284.dp
        @Composable
        fun GamePicker(modifier: Modifier) {
            Row(
                modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onToggle)
                    .testTag("home_game_search_bar").heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (stack || width >= 316.dp) {
                    val icon = Modifier.size(40.dp).clearAndSetSemantics { }
                    if (installedGame != null) {
                        GameAppIcon(installedGame, true, icon)
                    } else {
                        Box(icon.background(AccentTint, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.SportsEsports, null, tint = Accent, modifier = Modifier.size(24.dp))
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    game, color = TextTitle, style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    if (expanded) Icons.Filled.Close else Icons.Filled.KeyboardArrowDown,
                    if (expanded) "收起搜索" else "搜索游戏", tint = TextMuted, modifier = Modifier.size(18.dp)
                )
            }
        }
        @Composable
        fun LibraryLink() {
            Row(
                Modifier.clip(CircleShape).clickable(onClick = onLibrary)
                    .heightIn(min = 48.dp).padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Movie, null, tint = TextMuted, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(4.dp))
                Text("视频库", color = TextBody, style = MaterialTheme.typography.labelMedium)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextMuted, modifier = Modifier.size(18.dp))
            }
        }
        if (width >= 560.dp) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("当前游戏", style = MaterialTheme.typography.titleMedium, color = TextTitle)
                GamePicker(Modifier.weight(1f))
                LibraryLink()
                SaveReplayButton(saving, onSave, Modifier)
            }
        } else {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "当前游戏", style = MaterialTheme.typography.titleMedium,
                        color = TextTitle, modifier = Modifier.weight(1f)
                    )
                    LibraryLink()
                }
                if (stack) {
                    GamePicker(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    SaveReplayButton(saving, onSave, Modifier.fillMaxWidth())
                } else {
                    Row(
                        Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GamePicker(Modifier.weight(1f))
                        SaveReplayButton(saving, onSave, Modifier)
                    }
                }
            }
        }
    }
}

@Composable
private fun SaveReplayButton(saving: Boolean, onSave: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = if (pressed) .97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium),
        label = "Save press"
    )
    Button(
        onClick = onSave,
        enabled = !saving,
        interactionSource = interaction,
        modifier = modifier.heightIn(min = 48.dp).testTag("save_replay_big_btn")
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .shadow(if (saving) 0.dp else 4.dp, CircleShape,
                ambientColor = Accent.copy(alpha = .15f), spotColor = Accent.copy(alpha = .25f)),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = Accent, contentColor = PureWhite,
            disabledContainerColor = AccentTint, disabledContentColor = Accent
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(4.dp))
        Crossfade(targetState = saving, animationSpec = tween(150), label = "Save label") { busy ->
            Text(
                if (busy) "正在合成…" else "保存精彩瞬间",
                style = MaterialTheme.typography.titleSmall, letterSpacing = .15.sp
            )
        }
    }
}

@Composable
private fun QuickControls(
    enabled: Boolean, needsPermission: Boolean,
    onAuthorize: () -> Unit, onSwitch: (Boolean) -> Unit, onAddTile: () -> Unit
) {
    val showTile = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val insets = PaddingValues(horizontal = 16.dp, vertical = 12.dp)

    @Composable
    fun OverlayCard(modifier: Modifier) {
        ReplayPanel(modifier, padding = insets) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).background(AccentTint, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.RadioButtonChecked, null, tint = Accent, modifier = Modifier.size(21.dp))
                }
                Spacer(Modifier.weight(1f))
                ReplaySwitch(
                    label = "游戏内悬浮球快捷保存",
                    checked = enabled, onCheckedChange = onSwitch
                )
            }
            Spacer(Modifier.height(4.dp))
            val permissionLink = if (needsPermission) {
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onAuthorize).testTag("overlay_authorize")
            } else Modifier
            Column(permissionLink.fillMaxWidth().heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) {
                Text("悬浮球快存", color = TextTitle, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                if (needsPermission) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("去授权", color = Accent, style = MaterialTheme.typography.labelMedium)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Accent, modifier = Modifier.size(16.dp))
                    }
                } else {
                    Text("对局中轻点即可保存", color = TextMuted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    @Composable
    fun TileCard(modifier: Modifier) {
        val context = LocalContext.current
        val placement by ReplayTilePlacement.state.collectAsState()
        LaunchedEffect(context) { ReplayTilePlacement.restore(context) }
        val canAdd = placement == TilePlacement.AVAILABLE
        val added = placement == TilePlacement.ADDED
        val badgeColor by animateColorAsState(if (added) SoftGreenBg else AccentTint, label = "Tile background")
        val badgeText by animateColorAsState(if (added) SoftGreen else Accent, label = "Tile foreground")
        val label = when (placement) {
            TilePlacement.CHECKING -> "检查中"
            TilePlacement.REQUESTING -> "添加中"
            TilePlacement.AVAILABLE -> "添加"
            TilePlacement.ADDED -> "已添加"
        }
        ReplayPanel(
            modifier = modifier.clip(PanelShape).testTag("control_center_tile")
                .then(if (canAdd) Modifier.clickable(onClick = onAddTile) else Modifier),
            padding = insets
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).background(SoftGreenBg, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Dashboard, null, tint = SoftGreen, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier.background(badgeColor, CircleShape).padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(1.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    if (added || canAdd) {
                        Icon(
                            if (added) Icons.Filled.Check else Icons.Filled.Add,
                            null, tint = badgeText, modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(label, color = badgeText, style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.height(4.dp))
            Column(Modifier.heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) {
                Text("控制中心", color = TextTitle, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    when (placement) {
                        TilePlacement.ADDED -> "下拉即可开关回录"
                        TilePlacement.AVAILABLE -> "添加回录快捷开关"
                        TilePlacement.CHECKING -> "回录快捷开关"
                        TilePlacement.REQUESTING -> "请在系统弹窗中确认"
                    },
                    color = TextMuted, style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (!showTile || maxWidth / LocalDensity.current.fontScale < 292.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OverlayCard(Modifier.fillMaxWidth())
                if (showTile) TileCard(Modifier.fillMaxWidth())
            }
        } else {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OverlayCard(Modifier.weight(1f).fillMaxHeight())
                TileCard(Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}
