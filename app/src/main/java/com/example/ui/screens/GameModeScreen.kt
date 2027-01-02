package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.ReplaySettings
import com.example.engine.InstalledGame
import com.example.ui.components.ReplayPagePadding
import com.example.ui.components.ReplaySwitch
import com.example.ui.components.SectionHeading
import com.example.ui.components.SettingSwitchRow
import com.example.ui.components.replayPageWidth
import com.example.ui.theme.Accent
import com.example.ui.theme.AccentTint
import com.example.ui.theme.AppBackground
import com.example.ui.theme.BorderMedium
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SubtleSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun GameModeScreen(
    settings: ReplaySettings,
    detectedGames: List<InstalledGame>,
    dockPadding: Dp,
    onToggleGameMode: (Boolean) -> Unit,
    onSelectGame: (String) -> Unit,
    onLaunchGame: (InstalledGame) -> Unit,
    onUpdateSettings: (ReplaySettings) -> Unit
) {
    val textWidth = LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale
    val compact = textWidth < 340
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = ReplayPagePadding.calculateBottomPadding() + dockPadding)
    ) {
        item(key = "header") {
            GameModeHeader(settings.isGameModeActive, onToggleGameMode)
        }
        item(key = "games-heading") {
            Column(Modifier.replayPageWidth().fillMaxWidth().padding(horizontal = 20.dp)) {
                SectionHeading(
                    title = "关联游戏",
                    icon = Icons.Filled.Dashboard,
                    description = if (detectedGames.isEmpty()) null else "轻点游戏进行关联，点「启动」进入游戏"
                )
                Spacer(Modifier.height(10.dp))
            }
        }

        if (detectedGames.isEmpty()) {
            item(key = "games-empty") {
                Column(
                    modifier = Modifier.replayPageWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("暂未发现游戏", color = TextTitle, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "安装游戏后，可在这里关联并启动",
                        color = TextMuted, style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            itemsIndexed(
                detectedGames,
                key = { _, game -> game.packageName },
                contentType = { _, _ -> "game" }
            ) { index, game ->
                LinkedGameRow(
                    game = game,
                    isCurrent = settings.currentGameTitle == game.title,
                    compact = compact,
                    showDivider = index < detectedGames.lastIndex,
                    onSelect = { onSelectGame(game.title) },
                    onLaunch = { onLaunchGame(game) }
                )
            }
        }

        item(key = "controls") {
            Column(Modifier.replayPageWidth().padding(horizontal = 20.dp)) {
                HorizontalDivider(Modifier.padding(vertical = 16.dp), color = BorderSubtle)
                SettingSwitchRow(
                    title = "自动识别横竖屏",
                    subtitle = "跟随游戏方向，保持原始画面比例",
                    checked = settings.autoDetectOrientation,
                    onCheckedChange = { onUpdateSettings(settings.copy(autoDetectOrientation = it)) },
                    testTag = "auto_orientation_switch",
                    icon = if (textWidth < 265) null else Icons.Filled.ScreenRotation
                )
                Spacer(Modifier.height(8.dp))
                SettingSwitchRow(
                    title = "音量键快捷保存",
                    subtitle = "快速双击音量下键保存回录",
                    checked = settings.volumeKeyShortcutEnabled,
                    onCheckedChange = { onUpdateSettings(settings.copy(volumeKeyShortcutEnabled = it)) },
                    testTag = "volume_shortcut_switch",
                    icon = if (textWidth < 265) null else Icons.Filled.VolumeDown
                )
            }
        }
    }
}

@Composable
private fun LinkedGameRow(
    game: InstalledGame,
    isCurrent: Boolean,
    compact: Boolean,
    showDivider: Boolean,
    onSelect: () -> Unit,
    onLaunch: () -> Unit
) {
    val iconSize = if (compact) 38.dp else 44.dp
    val gap = if (compact) 8.dp else 12.dp
    val inset = 10.dp
    Row(
        modifier = Modifier.replayPageWidth()
            .padding(horizontal = inset, vertical = 2.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isCurrent) AccentTint else Color.Transparent)
            .clickable(onClick = onSelect)
            .semantics { selected = isCurrent }
            .testTag("game_list_item_${game.title}")
            .padding(horizontal = inset, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GameAppIcon(
            game, isCurrentGame = isCurrent,
            modifier = Modifier.size(iconSize)
        )
        Column(Modifier.weight(1f)) {
            Text(
                game.title, color = TextTitle,
                style = MaterialTheme.typography.titleSmall.copy(lineBreak = LineBreak.Heading),
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                if (isCurrent) "当前关联" else "本机已安装",
                color = if (isCurrent) Accent else TextMuted,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Button(
            onClick = onLaunch,
            modifier = Modifier.heightIn(min = 44.dp).testTag("launch_game_btn_${game.title}"),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isCurrent) Accent else Color.Transparent,
                contentColor = if (isCurrent) PureWhite else Accent
            ),
            contentPadding = PaddingValues(horizontal = if (compact) 8.dp else 12.dp, vertical = 6.dp)
        ) {
            if (!compact) {
                Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(3.dp))
            }
            Text("启动", style = MaterialTheme.typography.labelMedium)
        }
    }
    if (showDivider) {
        // Align with the game name, including both the outer margin and inner padding.
        HorizontalDivider(
            modifier = Modifier.replayPageWidth().padding(horizontal = inset * 2)
                .padding(start = iconSize + gap),
            color = BorderMedium.copy(alpha = .7f)
        )
    }
}

@Composable
private fun GameModeHeader(enabled: Boolean, onToggle: (Boolean) -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(
            Brush.verticalGradient(listOf(Color(0xFFE0EEFF), Color(0xFFF0F6FF), AppBackground))
        ).replayPageWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 18.dp)
    ) {
        Text("游戏模式", color = TextTitle, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                SectionHeading(
                    title = "沉浸模式",
                    icon = Icons.Filled.SportsEsports,
                    description = "减少干扰，保持对局流畅"
                )
            }
            ReplaySwitch(
                checked = enabled,
                onCheckedChange = onToggle,
                label = "沉浸游戏模式",
                modifier = Modifier.testTag("game_mode_main_switch")
            )
        }
        HorizontalDivider(Modifier.padding(top = 18.dp), color = BorderSubtle)
    }
}

@Composable
fun GameAppIcon(
    game: InstalledGame,
    isCurrentGame: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current.applicationContext
    val appIcon = produceState<ImageBitmap?>(null, context, game.packageName) {
        value = withContext(Dispatchers.IO) { loadAppIconBitmap(context, game.packageName) }
    }.value

    if (appIcon != null) {
        Image(
            bitmap = appIcon,
            contentDescription = game.title,
            modifier = modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp)),
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            modifier = modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (isCurrentGame) PureWhite else SubtleSurface),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.SportsEsports,
                contentDescription = game.title,
                tint = if (isCurrentGame) Accent else TextMuted,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

private fun loadAppIconBitmap(context: Context, packageName: String): ImageBitmap? {
    return try {
        val pm = context.packageManager
        val drawable = pm.getApplicationIcon(packageName)
        val bitmap = if (drawable is BitmapDrawable && drawable.bitmap != null) {
            drawable.bitmap
        } else {
            val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else 128
            val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else 128
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            bmp
        }
        bitmap.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}
