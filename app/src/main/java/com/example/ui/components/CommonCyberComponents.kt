package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.Accent
import com.example.ui.theme.AccentTint
import com.example.ui.theme.AccentOnDark
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextTitle

val PanelShape = RoundedCornerShape(24.dp)
// Let the header background reach the edges on tablets while centering the controls.
fun Modifier.replayPageWidth() = fillMaxWidth().wrapContentWidth().widthIn(max = 720.dp)

val ReplayPagePadding = PaddingValues(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 16.dp)

@Composable
fun ReplayPanel(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = PanelShape,
        border = BorderStroke(1.dp, Color(0xFFF0F3F8)),
        color = PureWhite,
        contentColor = TextTitle
    ) {
        Column(Modifier.padding(padding), content = content)
    }
}

@Composable
fun PageHeading(title: String, subtitle: String, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = TextTitle, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = TextMuted, style = MaterialTheme.typography.bodyMedium)
        }
        trailing()
    }
}

@Composable
internal fun SectionHeading(
    title: String,
    icon: ImageVector,
    description: String? = null
) {
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = Accent, modifier = Modifier.size(21.dp))
        Text(title, color = TextTitle, style = MaterialTheme.typography.titleMedium)
    }
    if (description != null) {
        Spacer(Modifier.height(6.dp))
        Text(description, color = TextMuted, style = MaterialTheme.typography.bodySmall, letterSpacing = .2.sp)
    }
}

@Composable
fun ReplaySwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    inverse: Boolean = false
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier.semantics { contentDescription = label },
        colors = SwitchDefaults.colors(
            checkedThumbColor = if (inverse) Accent else PureWhite,
            checkedTrackColor = if (inverse) PureWhite else Accent,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = PureWhite,
            uncheckedTrackColor = if (inverse) PureWhite.copy(alpha = 0.29f) else Color(0xFFC6D1E0),
            uncheckedBorderColor = Color.Transparent
        )
    )
}

@Composable
fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    icon: ImageVector? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (icon != null) {
            Box(
                Modifier.size(40.dp).background(AccentTint, RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = Accent, modifier = Modifier.size(21.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextTitle, style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(3.dp))
            Text(subtitle, color = TextMuted, style = MaterialTheme.typography.bodySmall)
        }
        ReplaySwitch(checked, onCheckedChange, label = title, modifier = Modifier.testTag(testTag))
    }
}

@Composable
fun ReplaySearchField(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = CircleShape
    val hasText = query.isNotEmpty()
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextTitle),
        cursorBrush = SolidColor(Accent),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(PureWhite)
            .border(BorderStroke(1.dp, if (hasText) Accent else BorderSubtle), shape)
            .semantics { contentDescription = placeholder },
        decorationBox = { input ->
            Row(
                modifier = Modifier.heightIn(min = 48.dp).padding(start = 17.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Filled.Search,
                    contentDescription = null,
                    tint = if (hasText) Accent else TextMuted,
                    modifier = Modifier.size(21.dp)
                )
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (!hasText) {
                        Text(
                            placeholder, color = TextMuted,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    input()
                }
                if (hasText) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "清除搜索", tint = TextMuted)
                    }
                }
            }
        }
    )
}

@Composable
fun isCompactLandscape(): Boolean = with(LocalConfiguration.current) {
    screenWidthDp >= 600 && screenHeightDp < 500
}

@Composable
fun IconLabelLayout(
    modifier: Modifier,
    horizontal: Boolean,
    verticalSpacing: Dp,
    content: @Composable () -> Unit
) {
    if (horizontal) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) { content() }
    } else {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(verticalSpacing, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) { content() }
    }
}

@Composable
fun EmptyStateIcon(icon: ImageVector) {
    Box(
        modifier = Modifier.size(76.dp).background(AccentTint, RoundedCornerShape(24.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = Accent, modifier = Modifier.size(38.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplaySlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    inverse: Boolean = false
) {
    val track = if (inverse) AccentOnDark else Accent
    val rail = if (inverse) PureWhite.copy(alpha = 0.32f) else BorderSubtle
    Slider(
        value = value, onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished, valueRange = valueRange,
        modifier = modifier,
        thumb = {
            Box(
                Modifier.size(18.dp).background(PureWhite, CircleShape)
                    .border(4.dp, track, CircleShape)
            )
        },
        track = {
            val fraction = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start))
                .coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(5.dp).background(rail, CircleShape)) {
                Box(Modifier.fillMaxWidth(fraction).height(5.dp).background(track, CircleShape))
            }
        }
    )
}
