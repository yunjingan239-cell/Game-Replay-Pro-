package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val CleanLightColorScheme = lightColorScheme(
    primary = Accent,
    onPrimary = PureWhite,
    primaryContainer = AccentTint,
    onPrimaryContainer = AccentDark,

    secondary = PrimaryAction,
    onSecondary = PureWhite,
    secondaryContainer = SubtleSurface,
    onSecondaryContainer = TextTitle,

    tertiary = SoftGreen,
    onTertiary = PureWhite,
    tertiaryContainer = SoftGreenBg,
    onTertiaryContainer = SoftGreen,

    background = AppBackground,
    onBackground = TextTitle,

    surface = PureWhite,
    onSurface = TextTitle,
    surfaceVariant = SubtleSurface,
    onSurfaceVariant = TextBody,

    outline = BorderMedium,
    outlineVariant = BorderSubtle,

    error = SoftRed,
    onError = PureWhite,
    errorContainer = SoftRedBg,
    onErrorContainer = SoftRed
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CleanLightColorScheme,
        typography = Typography,
        content = content
    )
}
