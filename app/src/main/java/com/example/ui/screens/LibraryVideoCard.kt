package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ReplayClip
import com.example.ui.components.IconLabelLayout
import com.example.ui.components.isCompactLandscape
import com.example.ui.theme.Accent
import com.example.ui.theme.AccentOnDark
import com.example.ui.theme.AccentTint
import com.example.ui.theme.PlayerSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftRed
import com.example.ui.theme.SoftRedBg
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextTitle
import com.example.util.MediaExportHelper
import com.example.util.VideoThumbnailView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryVideoCard(
    clip: ReplayClip, checked: Boolean?, saving: Boolean, deleting: Boolean,
    preview: VideoPreview?, onTap: (ThumbnailAnchor) -> Unit, onLongPress: () -> Unit, onSave: () -> Unit,
    onFavorite: () -> Unit, onRestore: () -> Unit, onRename: () -> Unit,
    onTrash: () -> Unit, onDelete: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locale = Locale.getDefault()
    val metadata = remember(clip.createdAt, clip.fileSizeBytes, clip.resolution, locale) {
        val date = SimpleDateFormat("MM-dd HH:mm", locale).format(Date(clip.createdAt))
        val size = formatFileSize(clip.fileSizeBytes).replace(' ', '\u00A0')
        "$date  ·  $size  ·  ${clip.resolution.replace('x', '×')}"
    }
    val duration = remember(clip.durationSeconds, locale) {
        val seconds = clip.durationSeconds.coerceAtLeast(0)
        String.format(locale, "%02d:%02d", seconds / 60, seconds % 60)
    }
    val shape = RoundedCornerShape(ThumbnailRadius)
    val anchor = remember(clip.id) { ThumbnailAnchor() }
    val selecting = checked != null
    Column(
        modifier = Modifier.fillMaxWidth().testTag("video_card_${clip.id}")
            .clip(RoundedCornerShape(topStart = 21.dp, topEnd = 21.dp, bottomStart = 10.dp, bottomEnd = 10.dp))
            .semantics { if (checked != null) toggleableState = ToggleableState(checked) }
            .combinedClickable(
                enabled = !deleting,
                role = if (selecting) Role.Checkbox else Role.Button,
                onClickLabel = when (checked) { true -> "取消选择"; false -> "选择视频"; null -> "播放视频" },
                onClick = { onTap(anchor) },
                onLongClickLabel = if (selecting) null else "多选",
                onLongClick = if (selecting) null else onLongPress
            )
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(1.9f)
                .onGloballyPositioned {
                    anchor.coordinates = it
                    preview?.anchor?.coordinates = it
                }
                .graphicsLayer { alpha = if (preview == null) 1f else 0f }
                .clip(shape)
                .then(if (checked == true) Modifier.border(2.dp, Accent, shape) else Modifier),
            contentAlignment = Alignment.Center
        ) {
            VideoThumbnailView(clip, Modifier.fillMaxSize(), cover = true)
            if (checked == null) {
                Box(
                    Modifier.size(44.dp).background(PlayerSurface.copy(alpha = 0.64f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.PlayArrow, "播放视频", tint = PureWhite, modifier = Modifier.size(27.dp))
                }
            } else {
                if (checked) Box(Modifier.fillMaxSize().background(Accent.copy(alpha = 0.18f)))
                Box(
                    Modifier.align(Alignment.TopEnd).padding(13.dp).size(25.dp)
                        .background(if (checked) Accent else PlayerSurface.copy(alpha = 0.5f), CircleShape)
                        .border(1.5.dp, if (checked) AccentOnDark else PureWhite, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (checked) Icon(Icons.Filled.Check, null, tint = PureWhite, modifier = Modifier.size(17.dp))
                }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Filled.SportsEsports, null, tint = PureWhite, modifier = Modifier.size(17.dp))
                Text(
                    clip.gameName, color = PureWhite, style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    duration,
                    color = PureWhite, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.background(PlayerSurface.copy(alpha = 0.7f), CircleShape)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 3.dp, top = 6.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    clip.title, color = TextTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    metadata, color = TextMuted, style = MaterialTheme.typography.bodySmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            if (!selecting) {
                if (clip.isTrashed) {
                    IconButton(enabled = !deleting, onClick = onRestore, modifier = Modifier.testTag("restore_${clip.id}")) {
                        Icon(Icons.Filled.Replay, "恢复视频", tint = Accent, modifier = Modifier.size(21.dp))
                    }
                } else {
                    IconButton(enabled = !deleting, onClick = onFavorite, modifier = Modifier.testTag("favorite_${clip.id}")) {
                        Icon(
                            if (clip.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            if (clip.isFavorite) "取消收藏" else "收藏",
                            tint = if (clip.isFavorite) SoftRed else TextBody, modifier = Modifier.size(21.dp)
                        )
                    }
                }
                Box {
                    var open by remember { mutableStateOf(false) }
                    Box(
                        Modifier.heightIn(min = 48.dp).clip(CircleShape)
                            .clickable(enabled = !deleting, role = Role.Button) { open = true }
                            .testTag("clip_more_${clip.id}").padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("更多", color = Accent, style = MaterialTheme.typography.labelMedium)
                    }
                    DropdownMenu(
                        expanded = open, onDismissRequest = { open = false }, containerColor = PureWhite,
                        shape = RoundedCornerShape(20.dp), shadowElevation = 5.dp
                    ) {
                        @Composable
                        fun Entry(
                            label: String, icon: ImageVector, tint: Color = TextBody,
                            enabled: Boolean = true, action: () -> Unit
                        ) {
                            val ink = if (enabled) tint else TextMuted.copy(alpha = 0.6f)
                            DropdownMenuItem(
                                text = { Text(label, color = ink) },
                                leadingIcon = { Icon(icon, null, tint = ink, modifier = Modifier.size(20.dp)) },
                                enabled = enabled,
                                onClick = {
                                    open = false
                                    action()
                                }
                            )
                        }
                        Entry("多选", Icons.Filled.Check, action = onLongPress)
                        if (!clip.isTrashed) {
                            Entry("存入相册", Icons.Filled.Download, enabled = !saving, action = onSave)
                        }
                        Entry("分享", Icons.Filled.Share) {
                            scope.launch { MediaExportHelper.shareVideos(context, listOf(clip)) }
                        }
                        if (clip.isTrashed) {
                            Entry("恢复视频", Icons.Filled.Replay, action = onRestore)
                        } else {
                            Entry("重命名", Icons.Filled.Edit, action = onRename)
                            Entry("移入回收站", Icons.Filled.DeleteOutline, enabled = !saving, action = onTrash)
                        }
                        Entry(
                            if (clip.isTrashed) "彻底删除" else "删除",
                            Icons.Filled.DeleteForever, SoftRed, enabled = !saving, action = onDelete
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SelectionHeading(
    count: Int, total: Int, scope: String, onCancel: () -> Unit, onSelectAll: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(
            onClick = onCancel, modifier = Modifier.testTag("selection_cancel"),
            colors = ButtonDefaults.textButtonColors(containerColor = PureWhite, contentColor = TextBody)
        ) {
            Text("取消")
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "已选 $count 项", style = MaterialTheme.typography.titleMedium, color = TextTitle,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                "$scope · 共 $total 项", color = TextMuted, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(
            enabled = total > 0, onClick = onSelectAll,
            modifier = Modifier.testTag("selection_all"),
            colors = ButtonDefaults.textButtonColors(containerColor = AccentTint, contentColor = Accent),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
        ) { Text(if (count > 0 && count == total) "全不选" else "全选") }
    }
}

@Composable
internal fun LibraryBatchBar(
    selected: List<ReplayClip>, inTrash: Boolean, saving: Boolean,
    onSave: () -> Unit, onFavorite: () -> Unit, onTrash: () -> Unit,
    onDelete: () -> Unit, onRestore: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val contentWidth = configuration.screenWidthDp / configuration.fontScale
    val largeText = contentWidth < 342
    val horizontal = isCompactLandscape() && contentWidth >= 580
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(entrance) {
        entrance.animateTo(1f, tween(210, easing = FastOutSlowInEasing))
    }
    Surface(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = if (horizontal) 4.dp else 8.dp)
            .graphicsLayer {
                alpha = entrance.value
                translationY = (1f - entrance.value) * 14.dp.toPx()
            },
        color = PureWhite, shadowElevation = 4.dp, shape = RoundedCornerShape(32.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            @Composable
            fun Action(
                tag: String, icon: ImageVector, label: String,
                tint: Color = TextBody, weight: Float = 1f, onClick: () -> Unit
            ) {
                val enabled = !saving && selected.isNotEmpty()
                val ink = if (enabled) tint else TextMuted.copy(alpha = 0.52f)
                val fill = when {
                    !enabled -> Color.Transparent
                    tag == "clear" -> SoftRedBg
                    tag == "save" -> AccentTint
                    else -> Color.Transparent
                }
                IconLabelLayout(
                    modifier = Modifier.weight(weight).heightIn(min = 48.dp)
                        .testTag("batch_$tag").clip(RoundedCornerShape(26.dp))
                        .background(fill)
                        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                        .padding(vertical = if (horizontal) 10.dp else 8.dp),
                    horizontal = horizontal, verticalSpacing = 3.dp
                ) {
                    Icon(icon, null, tint = ink, modifier = Modifier.size(22.dp))
                    val caption = if (largeText && label.length > 3) label.take(2) + "\n" + label.drop(2) else label
                    Text(caption, color = ink, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                }
            }
            if (inTrash) {
                Action("clear", Icons.Filled.DeleteForever, "清空选中", SoftRed, onClick = onDelete)
            } else {
                Action("save", Icons.Filled.Download, "存相册", Accent, onClick = onSave)
                val allFavorite = selected.isNotEmpty() && selected.all { it.isFavorite }
                Action(
                    "favorite", if (allFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    if (allFavorite) "取消收藏" else "收藏", onClick = onFavorite
                )
            }
            Action("share", Icons.Filled.Share, "分享") {
                scope.launch { MediaExportHelper.shareVideos(context, selected) }
            }
            if (inTrash) {
                Action("restore", Icons.Filled.Replay, "恢复", Accent, onClick = onRestore)
            } else {
                Action("trash", Icons.Filled.DeleteOutline, "移入回收站", weight = 1.25f, onClick = onTrash)
                Action("delete", Icons.Filled.DeleteForever, "删除", SoftRed, onClick = onDelete)
            }
        }
    }
}
