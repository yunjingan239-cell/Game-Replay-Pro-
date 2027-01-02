package com.example.ui.screens

import com.example.data.local.ReplayClip

internal enum class LibraryTab(val label: String) {
    ALL("全部"), FAVORITES("收藏"), TRASH("回收站")
}

internal class LibraryItems(clips: List<ReplayClip>, tab: LibraryTab, query: String) {
    val savedCount = clips.count { !it.isTrashed }
    private val term = query.trim()
    private val matches = if (term.isEmpty()) clips else clips.filter {
        it.title.contains(term, ignoreCase = true) || it.gameName.contains(term, ignoreCase = true)
    }
    private val saved = matches.filterNot { it.isTrashed }
    private val favorites = saved.filter { it.isFavorite }
    private val trashed = matches.filter { it.isTrashed }

    fun forTab(tab: LibraryTab): List<ReplayClip> = when (tab) {
        LibraryTab.ALL -> saved
        LibraryTab.FAVORITES -> favorites
        LibraryTab.TRASH -> trashed
    }

    val visible = forTab(tab)
    // The whole-bin command is only offered when every trashed clip is visible.
    val trashToEmpty = if (tab == LibraryTab.TRASH && term.isEmpty()) trashed else emptyList()

    // Snapshot the displayed ids. Newly recorded or filtered-out clips must never be selected implicitly.
    fun selectAll(): Set<Long> = visible.mapTo(linkedSetOf()) { it.id }

    fun selected(ids: Set<Long>?): List<ReplayClip> =
        if (ids.isNullOrEmpty()) emptyList() else visible.filter { it.id in ids }
}
