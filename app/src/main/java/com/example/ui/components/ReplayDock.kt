package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.NavigationTab
import com.example.ui.theme.DockInactive
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SelectionBlue

@Composable
internal fun ReplayDock(current: NavigationTab, select: (NavigationTab) -> Unit) {
    val compact = isCompactLandscape()
    val tabs = NavigationTab.entries
    Box(
        Modifier.fillMaxWidth().windowInsetsPadding(NavigationBarDefaults.windowInsets),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.padding(horizontal = 26.dp, vertical = if (compact) 3.dp else 9.dp)
                .widthIn(max = 348.dp).fillMaxWidth(),
            color = PureWhite, shape = CircleShape, shadowElevation = 4.dp
        ) {
            SlidingSelection(
                count = tabs.size, selectedIndex = current.ordinal, style = SelectionStyle.Dock,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = if (compact) 3.dp else 6.dp)
            ) { index, selected, cell ->
                val tab = tabs[index]
                val emphasis = animateFloatAsState(
                    targetValue = if (selected) 1f else 0f,
                    animationSpec = spring(dampingRatio = .72f, stiffness = 450f),
                    label = "Dock icon"
                )
                Box(
                    modifier = cell
                        .testTag("nav_tab_${tab.name.lowercase()}")
                        .semantics { contentDescription = tab.title }
                        .slidingChoice(selected, role = Role.Tab) { select(tab) },
                    contentAlignment = Alignment.Center
                ) {
                    val icon = Modifier.size(if (compact) 24.dp else 25.dp)
                    Icon(tab.unselectedIcon, null, tint = DockInactive,
                        modifier = icon.graphicsLayer { alpha = (1f - emphasis.value).coerceIn(0f, 1f) })
                    Icon(tab.selectedIcon, null, tint = SelectionBlue,
                        modifier = icon.graphicsLayer {
                            alpha = emphasis.value.coerceIn(0f, 1f)
                            scaleX = .91f + .17f * emphasis.value
                            scaleY = scaleX
                        })
                }
            }
        }
    }
}
