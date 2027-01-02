package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.ui.theme.SelectionBlue
import com.example.ui.theme.SelectionEdge
import com.example.ui.theme.SelectionFill
import com.example.ui.theme.BorderSubtle
import kotlin.math.abs

internal enum class SelectionStyle { Dock, Segments, Tiles }

/** One moving highlight per group. Its destination is the actual cell, including a short last row. */
@Composable
internal fun SlidingSelection(
    count: Int,
    selectedIndex: Int,
    style: SelectionStyle,
    modifier: Modifier = Modifier,
    columns: Int = count,
    content: @Composable (index: Int, selected: Boolean, cell: Modifier) -> Unit
) {
    val cells = remember(count, columns) { mutableStateMapOf<Int, Rect>() }
    val target = cells[selectedIndex]
    val tiles = style == SelectionStyle.Tiles
    // Initialize at the first measured position. Only the draw pass observes the moving bounds.
    val position = target?.let {
        animateRectAsState(it, spring(dampingRatio = .78f, stiffness = 335f), label = "Selection")
    }
    val tail = target?.let {
        animateOffsetAsState(it.center, spring(dampingRatio = .86f, stiffness = 210f), label = "Selection tail")
    }
    Column(
        modifier = modifier.fillMaxWidth().selectableGroup().drawBehind {
            val radius = if (tiles) 14.dp.toPx() else size.height / 2f
            val corner = CornerRadius(radius)
            // Only segmented controls have a track. Unselected tiles sit on the page itself.
            if (style == SelectionStyle.Segments) {
                for (index in 0 until count step columns) {
                    val cell = cells[index] ?: continue
                    drawRoundRect(BorderSubtle, Offset(0f, cell.top), Size(size.width, cell.height), corner)
                }
            }
            val box = position?.value ?: cells[selectedIndex] ?: return@drawBehind
            val lag = box.center - (tail?.value ?: box.center)
            val inset = if (style == SelectionStyle.Segments) 3.dp.toPx() else 0f
            val width = if (style == SelectionStyle.Dock) minOf(box.width, 64.dp.toPx()) else box.width
            val halfWidth = width / 2f - inset + minOf(abs(lag.x) * .55f, 10.dp.toPx())
            val halfHeight = box.height / 2f - inset + minOf(abs(lag.y) * .35f, 6.dp.toPx())
            val left = maxOf(box.center.x - halfWidth, inset)
            val top = maxOf(box.center.y - halfHeight, inset)
            val right = minOf(box.center.x + halfWidth, size.width - inset)
            val bottom = minOf(box.center.y + halfHeight, size.height - inset)
            if (right <= left || bottom <= top) return@drawBehind
            val origin = Offset(left, top)
            val extent = Size(right - left, bottom - top)
            drawRoundRect(SelectionFill, origin, extent, corner)
            if (style != SelectionStyle.Dock) {
                drawRoundRect(SelectionEdge, origin, extent, corner, style = Stroke(1.dp.toPx()))
            }
        },
        verticalArrangement = Arrangement.spacedBy(if (tiles) 8.dp else 6.dp)
    ) {
        for (start in 0 until count step columns) {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(if (tiles) 8.dp else 0.dp)
            ) {
                for (index in start until minOf(start + columns, count)) {
                    val cell = Modifier.weight(1f).fillMaxHeight().onPlaced { coordinates ->
                        // Measure in the enclosing column so scrolling the page never moves the target.
                        val column = coordinates.parentLayoutCoordinates?.parentLayoutCoordinates
                            ?: return@onPlaced
                        val origin = column.localPositionOf(coordinates, Offset.Zero)
                        val size = coordinates.size
                        cells[index] = Rect(origin, Size(size.width.toFloat(), size.height.toFloat()))
                    }.heightIn(min = 48.dp)
                    content(index, index == selectedIndex, cell)
                }
            }
        }
    }
}

/** A press moves only the content, leaving the hit target and the sliding background in place. */
@Composable
internal fun Modifier.slidingChoice(
    selected: Boolean,
    role: Role = Role.RadioButton,
    shape: Shape = CircleShape,
    onClick: () -> Unit
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val scale = animateFloatAsState(
        targetValue = if (pressed) .94f else 1f,
        animationSpec = if (pressed) tween(65) else spring(dampingRatio = .68f, stiffness = 620f),
        label = "Choice press"
    )
    return selectable(
        selected = selected, role = role, onClick = onClick,
        interactionSource = source, indication = null
    ).then(if (focused) Modifier.border(2.dp, SelectionBlue, shape) else Modifier)
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
}
