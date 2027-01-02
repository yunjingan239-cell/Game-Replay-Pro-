package com.example.ui.screens

import com.example.data.local.ReplayClip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryItemsTest {
    private val first = ReplayClip(
        id = 42, title = "Win.mp4", filePath = "a.mp4", durationSeconds = 15,
        fileSizeBytes = 100L, resolution = "1920x1080", fps = 60, gameName = "王者荣耀",
        isFavorite = true
    )
    private val other = first.copy(id = 77, title = "clip.mp4", gameName = "比赛", isFavorite = false)
    private val trashed = first.copy(id = 88, isTrashed = true)
    private val clips = listOf(first, other, trashed)

    @Test fun selectAllUsesOnlyTheCurrentSearchAndTab() {
        assertEquals(setOf(42L), LibraryItems(clips, LibraryTab.ALL, " WIN ").selectAll())
        assertEquals(setOf(77L), LibraryItems(clips, LibraryTab.ALL, "比赛").selectAll())
        assertEquals(setOf(42L), LibraryItems(clips, LibraryTab.FAVORITES, "").selectAll())
        assertTrue(LibraryItems(clips, LibraryTab.FAVORITES, "比赛").selectAll().isEmpty())
    }

    @Test fun selectionIgnoresHiddenAndMissingClipsAndRespectsDisplayOrder() {
        val library = LibraryItems(clips, LibraryTab.ALL, "")
        assertEquals(listOf(first, other), library.selected(setOf(77L, 88L, 99L, 42L)))
        assertTrue(library.selected(null).isEmpty())
        assertTrue(library.selected(emptySet()).isEmpty())
    }

    @Test fun arrivingClipsAreNotAutomaticallySelected() {
        val before = LibraryItems(listOf(first), LibraryTab.ALL, "").selectAll()
        assertEquals(listOf(first), LibraryItems(clips, LibraryTab.ALL, "").selected(before))
    }

    @Test fun emptyTrashIsOnlyAvailableFromUnfilteredTrash() {
        val bin = LibraryItems(clips, LibraryTab.TRASH, "  ")
        assertEquals(listOf(trashed), bin.trashToEmpty)
        assertTrue(LibraryItems(clips, LibraryTab.TRASH, "Win").trashToEmpty.isEmpty())
        assertTrue(LibraryItems(clips, LibraryTab.ALL, "").trashToEmpty.isEmpty())
        assertTrue(LibraryItems(clips, LibraryTab.FAVORITES, "").trashToEmpty.isEmpty())
    }

    @Test fun clearingSelectedNeverIncludesHiddenNewOrRestoredClips() {
        val another = other.copy(isTrashed = true)
        val trash = listOf(first, trashed, another)
        val selected = LibraryItems(trash, LibraryTab.TRASH, "Win").selectAll()
        assertEquals(setOf(trashed.id), selected)
        val after = LibraryItems(trash + trashed.copy(id = 101), LibraryTab.TRASH, "")
        assertEquals(listOf(trashed), after.selected(selected))
        val restored = LibraryItems(listOf(trashed.copy(isTrashed = false), another), LibraryTab.TRASH, "")
        assertTrue(restored.selected(selected).isEmpty())
    }

    @Test fun restoringATrashedFavoriteKeepsItsFavoriteStatus() {
        val trash = LibraryItems(clips, LibraryTab.TRASH, "王者")
        assertEquals(2, trash.savedCount)
        assertEquals(listOf(trashed), trash.visible)
        assertEquals(listOf(first), trash.forTab(LibraryTab.FAVORITES))
        val restored = clips.map { it.copy(isTrashed = false) }
        assertEquals(setOf(42L, 88L), LibraryItems(restored, LibraryTab.FAVORITES, "").selectAll())
        assertTrue(LibraryItems(restored, LibraryTab.TRASH, "").visible.isEmpty())
    }
}
