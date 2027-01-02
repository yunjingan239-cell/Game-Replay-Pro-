package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.local.ReplayClip
import com.example.ui.components.EmptyStateIcon
import com.example.ui.components.PageHeading
import com.example.ui.components.PanelShape
import com.example.ui.components.ReplaySearchField
import com.example.ui.components.isCompactLandscape
import com.example.ui.theme.Accent
import com.example.ui.theme.AccentTint
import com.example.ui.theme.PrimaryAction
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftRed
import com.example.ui.theme.SoftRedBg
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextTitle
import com.example.ui.viewmodel.GalleryProgress
import java.util.Locale

private enum class RemovalAction(val label: String) {
    MOVE("移入回收站"), DELETE("彻底删除"), CLEAR_SELECTED("清空选中"), EMPTY_BIN("清空回收站")
}

private data class Removal(val action: RemovalAction, val clips: List<ReplayClip>)

@Composable
internal fun ReplayLibraryScreen(
    clips: List<ReplayClip>,
    totalStorageUsed: Long?,
    dockPadding: Dp,
    selection: Set<Long>?,
    onSelect: (Set<Long>?) -> Unit,
    galleryProgress: GalleryProgress?,
    onSaveClips: (List<ReplayClip>) -> Unit,
    preview: VideoPreview?,
    onPlayClip: (VideoPreview) -> Unit,
    onDeleteClips: (List<ReplayClip>) -> Unit,
    deleting: Boolean,
    onUpdateTitle: (Long, String) -> Unit,
    onSetFavorites: (List<Long>, Boolean) -> Unit,
    onSetTrashed: (List<Long>, Boolean) -> Unit
) {
    var tab by remember { mutableStateOf(LibraryTab.ALL) }
    var query by remember { mutableStateOf("") }
    var rename by remember { mutableStateOf<ReplayClip?>(null) }
    var removal by remember { mutableStateOf<Removal?>(null) }
    val focus = LocalFocusManager.current
    val items = remember(clips, tab, query) { LibraryItems(clips, tab, query) }
    val selected = remember(items, selection) { items.selected(selection) }
    val gridState = rememberLazyGridState()
    val inTrash = tab == LibraryTab.TRASH
    val selecting = selection != null
    val busy = deleting || galleryProgress != null
    val scrollHeading = isCompactLandscape() && !selecting
    LaunchedEffect(query, tab) { gridState.scrollToItem(0) }

    fun startSelection(ids: Set<Long>) {
        focus.clearFocus()
        onSelect(ids)
    }

    val save: (List<ReplayClip>) -> Unit = {
        onSaveClips(it)
        onSelect(null)
    }
    val favorite: (List<ReplayClip>) -> Unit = { targets ->
        onSetFavorites(targets.map { it.id }, !targets.all { it.isFavorite })
        onSelect(null)
    }
    val restore: (List<ReplayClip>) -> Unit = { targets ->
        onSetTrashed(targets.map { it.id }, false)
        onSelect(null)
    }

    @Composable
    fun Heading() {
        LibraryHeading(
            items = items, tab = tab, query = query,
            storage = formatFileSize(totalStorageUsed ?: 0L),
            onQuery = { query = it }, onTab = { tab = it },
            onStart = { startSelection(emptySet()) }, deleting = deleting
        )
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).padding(horizontal = 18.dp)) {
            if (selecting) {
                SelectionHeading(
                    count = selected.size,
                    total = items.visible.size,
                    scope = if (query.isBlank()) tab.label else "${tab.label} · “${query.trim()}”",
                    onCancel = { onSelect(null) },
                    onSelectAll = {
                        onSelect(if (selected.size == items.visible.size) emptySet() else items.selectAll())
                    }
                )
            } else if (!scrollHeading) {
                Heading()
            }
            if (deleting || galleryProgress != null) {
                Text(
                    if (galleryProgress != null) "正在存入相册  ${galleryProgress.done} / ${galleryProgress.total}"
                    else "正在删除视频…",
                    color = Accent, style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            }
            if (items.visible.isEmpty() && !scrollHeading) {
                EmptyLibrary(
                    tab, query.isNotBlank(),
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = dockPadding)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(280.dp), state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(top = if (scrollHeading) 0.dp else 14.dp, bottom = 22.dp + dockPadding),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    if (scrollHeading) {
                        item(key = "heading", span = { GridItemSpan(maxLineSpan) }) {
                            Column { Heading() }
                        }
                    }
                    if (items.visible.isEmpty()) {
                        item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                            EmptyLibrary(tab, query.isNotBlank())
                        }
                    } else if (inTrash && !selecting) {
                        item(key = "trash_hint", span = { GridItemSpan(maxLineSpan) }) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    if (query.isBlank()) "原文件仍占用空间，可随时恢复" else "仅显示搜索结果，清空只影响选中的视频",
                                    color = TextMuted, style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                if (items.trashToEmpty.isNotEmpty()) {
                                    TextButton(
                                        onClick = { removal = Removal(RemovalAction.EMPTY_BIN, items.trashToEmpty) },
                                        enabled = !busy, modifier = Modifier.testTag("empty_trash"),
                                        colors = ButtonDefaults.textButtonColors(
                                            containerColor = SoftRedBg, contentColor = SoftRed
                                        ),
                                        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                                    ) { Text("清空回收站", style = MaterialTheme.typography.labelMedium) }
                                }
                            }
                        }
                    }
                    items(items.visible, key = { it.id }) { clip ->
                        val checked = selection?.contains(clip.id)
                        LibraryVideoCard(
                            clip = clip, checked = checked, saving = galleryProgress != null, deleting = deleting,
                            preview = preview?.takeIf { it.clip.id == clip.id },
                            onTap = { anchor ->
                                when {
                                    selection == null -> {
                                        focus.clearFocus()
                                        onPlayClip(VideoPreview(clip, anchor))
                                    }
                                    checked == true -> onSelect(selection - clip.id)
                                    else -> onSelect(selection + clip.id)
                                }
                            },
                            onLongPress = { startSelection(setOf(clip.id)) },
                            onSave = { save(listOf(clip)) },
                            onFavorite = { favorite(listOf(clip)) },
                            onRestore = { restore(listOf(clip)) },
                            onRename = { rename = clip },
                            onTrash = { removal = Removal(RemovalAction.MOVE, listOf(clip)) },
                            onDelete = { removal = Removal(RemovalAction.DELETE, listOf(clip)) }
                        )
                    }
                }
            }
        }

        if (selecting) {
            LibraryBatchBar(
                selected = selected, inTrash = inTrash, saving = busy,
                onSave = { save(selected) },
                onFavorite = { favorite(selected) },
                onTrash = { removal = Removal(RemovalAction.MOVE, selected) },
                onDelete = {
                    removal = Removal(if (inTrash) RemovalAction.CLEAR_SELECTED else RemovalAction.DELETE, selected)
                },
                onRestore = { restore(selected) }
            )
        }
    }

    rename?.let { clip ->
        var name by remember(clip.id) { mutableStateOf(clip.title) }
        AlertDialog(
            onDismissRequest = { rename = null },
            title = { Text("重命名视频", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("视频名称") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)
                )
            },
            confirmButton = {
                Button(enabled = name.isNotBlank(), onClick = {
                    onUpdateTitle(clip.id, name.trim())
                    rename = null
                }) { Text("确认保存") }
            },
            dismissButton = { TextButton(onClick = { rename = null }) { Text("取消") } },
            containerColor = PureWhite, shape = PanelShape
        )
    }

    removal?.let { request ->
        val action = request.action
        val permanent = action != RemovalAction.MOVE
        val targets = request.clips
        val subject = targets.singleOrNull()?.let { "「${it.title}」" } ?: "${targets.size} 段视频"
        val detail = when (action) {
            RemovalAction.MOVE -> "将$subject 移入回收站，之后可以恢复。"
            RemovalAction.DELETE -> if (inTrash) "将彻底删除$subject，删除后无法恢复。"
                else "将直接删除$subject，不经过回收站，删除后无法恢复。"
            RemovalAction.CLEAR_SELECTED -> "仅彻底删除选中的 ${targets.size} 段视频，删除后无法恢复。"
            RemovalAction.EMPTY_BIN -> "将彻底删除回收站内的全部 ${targets.size} 段视频，删除后无法恢复。"
        }
        AlertDialog(
            onDismissRequest = { removal = null },
            title = {
                val title = when (action) {
                    RemovalAction.DELETE -> "彻底删除视频"
                    RemovalAction.CLEAR_SELECTED -> "清空选中的视频"
                    else -> action.label
                }
                Text("$title？", style = MaterialTheme.typography.titleLarge)
            },
            text = { Text(detail, color = TextBody) },
            confirmButton = {
                Button(
                    enabled = targets.isNotEmpty() && !busy,
                    onClick = {
                        if (removal !== request) return@Button
                        removal = null
                        if (permanent) onDeleteClips(targets)
                        else onSetTrashed(targets.map { it.id }, true)
                        onSelect(null)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (permanent) SoftRed else PrimaryAction
                    ),
                    modifier = Modifier.testTag(if (permanent) "confirm_delete_clip_btn" else "confirm_trash_btn")
                ) { Text(action.label) }
            },
            dismissButton = { TextButton(onClick = { removal = null }) { Text("取消") } },
            containerColor = PureWhite, shape = PanelShape
        )
    }
}

@Composable
private fun LibraryHeading(
    items: LibraryItems, tab: LibraryTab, query: String, storage: String,
    onQuery: (String) -> Unit, onTab: (LibraryTab) -> Unit, onStart: () -> Unit, deleting: Boolean
) {
    val configuration = LocalConfiguration.current
    val wide = configuration.screenWidthDp >= 600
    val compact = configuration.screenWidthDp / configuration.fontScale < 350
    val subtitle = when {
        tab == LibraryTab.TRASH -> {
            val size = remember(items) { formatFileSize(items.visible.sumOf { it.fileSizeBytes }) }
            val scope = if (query.isBlank()) "回收站" else "匹配"
            "$scope ${items.visible.size} 段 · $size"
        }
        compact || wide -> "${items.savedCount} 段 · $storage"
        else -> "${items.savedCount} 段回录  ·  共占用 $storage"
    }
    @Composable
    fun Search(modifier: Modifier) {
        ReplaySearchField(
            query, "搜索视频或游戏名称", onQuery,
            modifier.testTag("library_search_input")
        )
    }
    Spacer(Modifier.height(if (wide) 6.dp else 14.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.weight(1f)) {
            PageHeading("视频库", subtitle) {
                Button(
                    onClick = onStart, enabled = !deleting && items.visible.isNotEmpty(), shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentTint, contentColor = Accent),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("library_select")
                ) {
                    if (!compact) {
                        Icon(Icons.Filled.Check, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.size(5.dp))
                    }
                    Text("多选", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        if (wide) Search(Modifier.weight(1f))
    }
    if (!wide) {
        Spacer(Modifier.height(12.dp))
        Search(Modifier)
    }
    Row(
        modifier = Modifier.fillMaxWidth().selectableGroup().padding(top = if (wide) 8.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LibraryTab.entries.forEach { option ->
            val active = option == tab
            val fill by animateColorAsState(
                if (active) PrimaryAction else PrimaryAction.copy(alpha = 0f),
                tween(175), label = "library tab surface"
            )
            val titleColor by animateColorAsState(
                if (active) PureWhite else TextBody, tween(175), label = "library tab label"
            )
            val countColor by animateColorAsState(
                if (active) Color(0xFFFFDDA8) else TextMuted, tween(175), label = "library tab count"
            )
            Column(
                modifier = Modifier.weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(fill)
                    .selectable(selected = active, role = Role.Tab, onClick = { onTab(option) })
                    .testTag("library_filter_tab_${option.ordinal}")
                    .heightIn(min = 52.dp)
                    .padding(vertical = if (wide) 5.dp else 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
            ) {
                Text(
                    option.label, color = titleColor,
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    "${items.forTab(option).size} 段",
                    color = countColor,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EmptyLibrary(tab: LibraryTab, searching: Boolean, modifier: Modifier = Modifier.fillMaxWidth()) {
    val (icon, title, hint) = when {
        searching -> Triple(Icons.Filled.Search, "没有匹配的视频", "换个关键词，或清除搜索条件")
        tab == LibraryTab.FAVORITES -> Triple(Icons.Filled.FavoriteBorder, "还没有收藏", "点一下视频旁的爱心，就能在这里找到它")
        tab == LibraryTab.TRASH -> Triple(Icons.Filled.DeleteOutline, "回收站是空的", "移入回收站的视频可以在这里恢复")
        else -> Triple(Icons.Outlined.Movie, "还没有回录视频", "在首页开启回录，点悬浮球或保存按钮\n就能留住刚才的精彩片段")
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier.padding(vertical = 24.dp)
    ) {
        EmptyStateIcon(icon)
        Spacer(Modifier.height(16.dp))
        Text(title, color = TextTitle, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            hint, color = TextMuted, style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 276.dp)
        )
        Spacer(Modifier.height(36.dp))
    }
}

internal fun formatFileSize(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val mb = bytes.toDouble() / (1024 * 1024)
    return if (mb >= 1024) {
        String.format(Locale.getDefault(), "%.1f GB", mb / 1024)
    } else {
        String.format(Locale.getDefault(), "%.1f MB", mb)
    }
}
