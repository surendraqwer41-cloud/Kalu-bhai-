package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val SurendraDarkColorScheme = darkColorScheme(
    primary = EngineBlue,
    onPrimary = EngineTextPrimary,
    primaryContainer = EngineBlueSelection,
    onPrimaryContainer = EngineTextPrimary,
    secondary = EngineBlueBright,
    onSecondary = EngineTextPrimary,
    background = EngineBg,
    onBackground = EngineTextPrimary,
    surface = EngineSurface,
    onSurface = EngineTextPrimary,
    surfaceVariant = EngineSurfaceVariant,
    onSurfaceVariant = EngineTextSecondary,
    outline = EngineBorder,
    error = StatusError,
    onError = EngineBg
)

@Composable
fun SurendraEngineTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SurendraDarkColorScheme,
        typography = EngineTypography,
        content = content
    )
}
