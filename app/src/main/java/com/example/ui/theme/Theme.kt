package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val SlateDarkColorScheme =
  darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = EmeraldOnPrimary,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = EmeraldOnContainer,
    secondary = GoldSecondary,
    onSecondary = GoldOnSecondary,
    secondaryContainer = GoldContainer,
    onSecondaryContainer = GoldOnContainer,
    error = CheckCrimson,
    errorContainer = CheckCrimsonContainer,
    background = SlateBackground,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = TextMuted,
    surfaceContainerHigh = SlateSurfaceHigh,
    outline = SlateOutline,
  )

@Composable
fun SlateChessTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = SlateDarkColorScheme,
    typography = SlateChessTypography,
    content = content,
  )
}
