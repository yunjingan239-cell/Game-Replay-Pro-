package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.model.ReplaySettings
import com.example.service.ReplayAccessibilityService
import com.example.ui.components.PageHeading
import com.example.ui.components.ReplayPagePadding
import com.example.ui.components.replayPageWidth
import com.example.ui.components.ReplaySlider
import com.example.ui.components.SectionHeading
import com.example.ui.components.SelectionStyle
import com.example.ui.components.SettingSwitchRow
import com.example.ui.components.SlidingSelection
import com.example.ui.components.slidingChoice
import com.example.ui.theme.Accent
import com.example.ui.theme.AccentTint
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SelectionBlue
import com.example.ui.theme.SoftGreen
import com.example.ui.theme.SoftGreenBg
import com.example.ui.theme.SoftOrange
import com.example.ui.theme.SoftOrangeBg
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextTitle
import java.util.Locale

private data class ResolutionSpec(
    val label: String,
    val subtitle: String,
    val width: Int,
    val height: Int
)

private val durationOptions = listOf(15, 30, 60, 120, 180)
private val fpsOptions = listOf(30, 60, 90, 120)
private val bitrateOptions = listOf(16, 24, 36, 50)
private val sizeOptions = mapOf(36 to "小巧", 48 to "标准", 60 to "醒目")
private val sizeValues = sizeOptions.keys.toList()
private val codecOptions = listOf("HEVC" to "H.265 高清高压缩", "AVC" to "H.264 广泛兼容")
private val resolutionOptions = listOf(
    ResolutionSpec("原生分辨率直通", "1:1 物理屏幕像素", 2400, 1080),
    ResolutionSpec("1080P 超清", "1920 × 1080", 1920, 1080),
    ResolutionSpec("720P 流畅", "1280 × 720", 1280, 720),
    ResolutionSpec("2K 极致", "2560 × 1440", 2560, 1440)
)

@Composable
fun SettingsScreen(
    settings: ReplaySettings,
    totalStorageUsed: Long?,
    dockPadding: Dp,
    onUpdateSettings: (ReplaySettings) -> Unit,
    onClearBufferCache: () -> Unit
) {
    val context = LocalContext.current
    val isAccessibilityBridgeEnabled by ReplayAccessibilityService.isAccessibilityActive.collectAsState()
    val latestSettings by rememberUpdatedState(settings)
    val latestOnUpdateSettings by rememberUpdatedState(onUpdateSettings)
    var pendingAudioPermissionTarget by remember { mutableStateOf<String?>(null) }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val target = pendingAudioPermissionTarget
        pendingAudioPermissionTarget = null
        if (granted) {
            when (target) {
                "mic" -> {
                    latestOnUpdateSettings(latestSettings.copy(micAudioEnabled = true))
                    Toast.makeText(
                        context,
                        "已开启麦克风，队友声音取决于游戏是否允许内录",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                "internal" -> {
                    latestOnUpdateSettings(latestSettings.copy(internalAudioEnabled = true))
                    Toast.makeText(context, "已开启游戏内部原声录制", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            Toast.makeText(
                context,
                "需要麦克风录音权限才能启用语音录制，请在系统设置中授权",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // Keep the fixed groups composed during flings, including the conditional audio controls.
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .replayPageWidth().padding(ReplayPagePadding)
            .padding(start = 4.dp, end = 4.dp, bottom = dockPadding),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        PageHeading("设置", "调整回录画质、声音和快捷操作")

        SettingsSection("回录时长", Icons.Default.Schedule, "最多回溯最近 ${settings.bufferDurationSeconds} 秒") {
            ChoiceRow(
                options = durationOptions, selected = settings.bufferDurationSeconds,
                label = { "${it}秒" }, tag = { sec -> "duration_btn_$sec" },
                onSelect = { sec -> onUpdateSettings(settings.copy(bufferDurationSeconds = sec)) }
            )
        }

        HorizontalDivider(color = BorderSubtle)

        SettingsSection("视频分辨率", Icons.Default.Videocam) {
            val selectedResolution = resolutionOptions.indexOfFirst { option ->
                when {
                    option.label.contains("原生") -> settings.resolutionLabel.contains("原生")
                    option.label.contains("2K") -> settings.resolutionLabel.contains("2K") || settings.resolutionHeight == 1440
                    option.label.contains("720") -> settings.resolutionLabel.contains("720") || settings.resolutionHeight == 720
                    else -> !settings.resolutionLabel.contains("原生") &&
                        !settings.resolutionLabel.contains("2K") &&
                        !settings.resolutionLabel.contains("720") &&
                        settings.resolutionHeight == 1080
                }
            }
            TileGrid(resolutionOptions, selectedResolution) { option, isSelected, cell ->
                ChoiceTile(
                    title = if (option.label.contains("原生")) "原生" else option.label,
                    subtitle = if (option.label.contains("原生")) "屏幕原始尺寸" else option.subtitle,
                    selected = isSelected,
                    modifier = cell.testTag(
                        if (option.label.contains("原生")) "resolution_option_native" else "resolution_option_${option.height}"
                    ),
                    onSelect = {
                        onUpdateSettings(
                            settings.copy(
                                resolutionWidth = option.width,
                                resolutionHeight = option.height,
                                resolutionLabel = option.label
                            )
                        )
                    }
                )
            }
        }

        HorizontalDivider(color = BorderSubtle)

        SettingsSection("帧率与码率", Icons.Default.Speed, "帧率影响流畅度，码率越高，文件越大") {
            OptionLabel("录制帧率", "${settings.fps} FPS")
            ChoiceRow(
                options = fpsOptions, selected = settings.fps,
                label = { it.toString() }, tag = { fps -> "fps_btn_$fps" },
                onSelect = { fps -> onUpdateSettings(settings.copy(fps = fps)) }
            )
            Spacer(Modifier.height(20.dp))
            OptionLabel("视频码率", "${settings.bitrateMbps} Mbps")
            ChoiceRow(
                options = bitrateOptions, selected = settings.bitrateMbps,
                label = { it.toString() }, tag = { mbps -> "bitrate_btn_$mbps" },
                onSelect = { mbps ->
                    onUpdateSettings(
                        settings.copy(
                            bitrateMbps = mbps,
                            batterySaverVbr = if (mbps >= 36) false else settings.batterySaverVbr
                        )
                    )
                }
            )
            Spacer(Modifier.height(20.dp))
            OptionLabel("视频编码器", settings.videoCodec)
            val codecIndex = codecOptions.indexOfFirst { it.first.equals(settings.videoCodec, ignoreCase = true) }
            TileGrid(codecOptions, codecIndex) { (codecKey, desc), isSelected, cell ->
                ChoiceTile(
                    title = codecKey, subtitle = desc,
                    selected = isSelected,
                    modifier = cell.testTag("codec_btn_${codecKey.lowercase()}"),
                    onSelect = { onUpdateSettings(settings.copy(videoCodec = codecKey)) }
                )
            }
        }

        HorizontalDivider(color = BorderSubtle)

        SettingsSection("音频与收音", Icons.Default.GraphicEq) {
            SettingSwitchRow(
                title = "录制游戏内部原声",
                subtitle = "录制游戏音效和音乐，需 Android 10 及以上",
                checked = settings.internalAudioEnabled,
                onCheckedChange = { enabled ->
                    if (!enabled) {
                        onUpdateSettings(settings.copy(internalAudioEnabled = false))
                    } else {
                        val hasPerm = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPerm) {
                            onUpdateSettings(settings.copy(internalAudioEnabled = true))
                        } else {
                            pendingAudioPermissionTarget = "internal"
                            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                },
                testTag = "switch_internal_audio"
            )

            Spacer(Modifier.height(8.dp))

            SettingSwitchRow(
                title = "同时录制麦克风语音",
                subtitle = "麦克风收录自己，队友语音需由游戏允许内录",
                checked = settings.micAudioEnabled,
                onCheckedChange = { enabled ->
                    if (!enabled) {
                        onUpdateSettings(settings.copy(micAudioEnabled = false))
                    } else {
                        val hasPerm = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPerm) {
                            onUpdateSettings(settings.copy(micAudioEnabled = true))
                            Toast.makeText(
                                context,
                                "已开启麦克风语音混音，建议同时开启下方无障碍双录辅助",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            pendingAudioPermissionTarget = "mic"
                            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                },
                testTag = "switch_mic_audio"
            )

            if (settings.micAudioEnabled) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 4.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = if (isAccessibilityBridgeEnabled) SoftGreenBg else SoftOrangeBg
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "连麦收音辅助（无障碍）",
                                color = TextTitle,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (isAccessibilityBridgeEnabled) {
                                    "录制时显示状态标识。能否共享麦克风取决于系统。"
                                } else {
                                    "连麦时若麦克风被系统静音，可尝试开启。"
                                },
                                color = if (isAccessibilityBridgeEnabled) SoftGreen else SoftOrange,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = CircleShape,
                            color = if (isAccessibilityBridgeEnabled) SoftGreen else Accent,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    ReplayAccessibilityService.openAccessibilitySettings(context)
                                    Toast.makeText(
                                        context,
                                        "请在无障碍设置中找到「Game Replay Pro 连麦收音辅助」并开启",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                                .testTag("btn_accessibility_mic_bridge")
                        ) {
                            Text(
                                text = if (isAccessibilityBridgeEnabled) "已开启" else "去开启",
                                color = PureWhite,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }

            if (settings.internalAudioEnabled || settings.micAudioEnabled) {
                Spacer(Modifier.height(16.dp))

                val dualInput = settings.internalAudioEnabled && settings.micAudioEnabled &&
                    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
                val autoBalance = dualInput && settings.autoAudioBalance
                if (dualInput) {
                    SettingSwitchRow(
                        title = "连麦自动均衡",
                        subtitle = "分别调节两路音量。队友语音与游戏音效共用内录通道。",
                        checked = settings.autoAudioBalance,
                        onCheckedChange = { onUpdateSettings(settings.copy(autoAudioBalance = it)) },
                        testTag = "switch_auto_audio_balance"
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (autoBalance) "均衡后微调" else "收音音量平衡",
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        color = TextTitle,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = CircleShape,
                        color = AccentTint,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                onUpdateSettings(
                                    settings.copy(
                                        internalAudioVolume = 0.75f,
                                        micAudioGain = 3.0f,
                                        autoAudioBalance = true
                                    )
                                )
                                Toast.makeText(
                                    context,
                                    "已恢复人声与游戏音效均衡比例",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            .testTag("btn_reset_audio_balance")
                    ) {
                        Text(
                            text = "恢复推荐平衡",
                            color = Accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }

                if (settings.internalAudioEnabled) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OptionLabel(
                        if (autoBalance) "游戏和队友" else "游戏/系统内录音量",
                        "${(settings.internalAudioVolume * 100 / (if (autoBalance) 0.75f else 1f)).toInt()}%"
                    )
                    ReplaySlider(
                        value = settings.internalAudioVolume.coerceIn(0f, 1f),
                        onValueChange = { newVal ->
                            onUpdateSettings(settings.copy(internalAudioVolume = newVal))
                        },
                        valueRange = 0.0f..1.0f,
                        modifier = Modifier.testTag("slider_internal_volume")
                    )
                }

                if (settings.micAudioEnabled) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OptionLabel(
                        if (autoBalance) "我的麦克风" else "麦克风人声增益",
                        if (autoBalance) {
                            "${(settings.micAudioGain * 100 / 3f).toInt()}%"
                        } else {
                            String.format(Locale.US, "%.1fx", settings.micAudioGain)
                        }
                    )
                    ReplaySlider(
                        value = settings.micAudioGain.coerceIn(0f, 4.5f),
                        onValueChange = { newVal ->
                            onUpdateSettings(settings.copy(micAudioGain = newVal))
                        },
                        valueRange = 0f..4.5f,
                        modifier = Modifier.testTag("slider_mic_gain")
                    )
                }
            }
        }

        HorizontalDivider(color = BorderSubtle)

        SettingsSection("悬浮球与性能", Icons.Default.RadioButtonChecked) {
            OptionLabel("悬浮球不透明度", "${(settings.floatingButtonOpacity * 100).toInt()}%")
            ReplaySlider(
                value = settings.floatingButtonOpacity.coerceIn(0.3f, 1.0f),
                onValueChange = { newVal ->
                    onUpdateSettings(settings.copy(floatingButtonOpacity = newVal))
                },
                valueRange = 0.3f..1.0f
            )
            Spacer(Modifier.height(6.dp))
            OptionLabel("悬浮球尺寸", "${settings.floatingButtonSizeDp} dp")
            ChoiceRow(
                options = sizeValues,
                selected = settings.floatingButtonSizeDp,
                label = { size -> sizeOptions.getValue(size) },
                onSelect = { dpVal -> onUpdateSettings(settings.copy(floatingButtonSizeDp = dpVal)) }
            )
            Spacer(Modifier.height(20.dp))
            SettingSwitchRow(
                title = "对局帧率优先",
                subtitle = "降低编码线程优先级，减少对游戏的影响",
                checked = settings.gamePriorityShield,
                onCheckedChange = {
                    onUpdateSettings(settings.copy(gamePriorityShield = it))
                },
                testTag = "switch_fps_guard"
            )

            Spacer(Modifier.height(8.dp))

            SettingSwitchRow(
                title = "动态码率省电（VBR）",
                subtitle = "静止画面降低码率，关闭后使用恒定码率",
                checked = settings.batterySaverVbr,
                onCheckedChange = {
                    onUpdateSettings(settings.copy(batterySaverVbr = it))
                },
                testTag = "switch_vbr_saver"
            )
        }

        HorizontalDivider(color = BorderSubtle)

        val usedBytes = totalStorageUsed ?: 0L
        val usedMb = remember(usedBytes) { String.format(Locale.US, "%.1f MB", usedBytes / (1024f * 1024f)) }
        SettingsSection("存储与缓存", Icons.Default.SdCard, "视频已占用 $usedMb") {
            Button(
                onClick = {
                    onClearBufferCache()
                    Toast.makeText(context, "已清理临时回录缓存", Toast.LENGTH_SHORT).show()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentTint,
                    contentColor = Accent
                ),
                shape = CircleShape,
                contentPadding = PaddingValues(vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("clear_cache_button")
            ) {
                Icon(
                    imageVector = Icons.Default.CleaningServices,
                    contentDescription = "清理临时缓存",
                    tint = Accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "清理临时回录缓存",
                    color = Accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        HorizontalDivider(color = BorderSubtle)
        AppUpdateSection()
    }
}

@Composable
private fun SettingsSection(
    title: String,
    icon: ImageVector,
    description: String? = null,
    content: @Composable () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        SectionHeading(title, icon, description)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun OptionLabel(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(label, modifier = Modifier.weight(1f), color = TextBody, style = MaterialTheme.typography.labelLarge)
        Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Accent)
    }
}

@Composable
private fun ChoiceRow(
    options: List<Int>,
    selected: Int,
    label: (Int) -> String,
    tag: ((Int) -> String)? = null,
    onSelect: (Int) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val minCell = maxOf(48.dp, 46.dp * LocalDensity.current.fontScale)
        val maxCells = (maxWidth / minCell).toInt().coerceAtLeast(1)
        val rows = (options.size + maxCells - 1) / maxCells
        SlidingSelection(
            count = options.size, selectedIndex = options.indexOf(selected),
            columns = (options.size + rows - 1) / rows, style = SelectionStyle.Segments
        ) { index, checked, cell ->
            val value = options[index]
            val color by animateColorAsState(if (checked) SelectionBlue else TextBody, label = "Option")
            Box(
                modifier = cell.slidingChoice(checked) { onSelect(value) }
                    .then(if (tag != null) Modifier.testTag(tag(value)) else Modifier),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label(value), modifier = Modifier.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.labelMedium, color = color,
                    fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun <T> TileGrid(
    options: List<T>, selectedIndex: Int, cell: @Composable (T, Boolean, Modifier) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val tileWidth = 26.dp + 101.dp * LocalDensity.current.fontScale
        val requiredWidth = tileWidth * 2 + 8.dp
        SlidingSelection(
            count = options.size, selectedIndex = selectedIndex,
            columns = if (maxWidth >= requiredWidth) 2 else 1, style = SelectionStyle.Tiles
        ) { index, checked, modifier ->
            cell(options[index], checked, modifier)
        }
    }
}

@Composable
private fun ChoiceTile(
    title: String, subtitle: String, selected: Boolean, modifier: Modifier, onSelect: () -> Unit
) {
    val titleColor by animateColorAsState(if (selected) SelectionBlue else TextTitle, label = "Tile title")
    val check = animateFloatAsState(if (selected) 1f else 0f, label = "Tile check")
    Column(
        modifier = modifier.slidingChoice(selected, shape = RoundedCornerShape(14.dp), onClick = onSelect)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title, modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge, color = titleColor
            )
            Icon(
                Icons.Filled.Check, null, tint = SelectionBlue,
                modifier = Modifier.size(16.dp).graphicsLayer {
                    alpha = check.value.coerceIn(0f, 1f)
                    scaleX = .7f + .3f * check.value
                    scaleY = scaleX
                }
            )
        }
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = if (selected) TextBody else TextMuted)
    }
}
