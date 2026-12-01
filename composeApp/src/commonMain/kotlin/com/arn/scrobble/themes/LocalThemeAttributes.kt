package com.arn.scrobble.themes

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

data class ThemeAttributes(
    val isDark: Boolean,
    val alpha: Float,
    val modalAlpha: Float,
    val surfaceAlpha: Float,
    val blurMainWindow: Boolean,
    val blurSubWindow: Boolean,
    val contrastMode: ContrastMode,
    val style: PaletteStyle,
    val avatarColors: List<Color>,
    val avatarContainerColors: List<Color>,
) {
    val isTranslucent get() = alpha < 1f
}

val LocalThemeAttributes = compositionLocalOf<ThemeAttributes> {
    error("No ThemeAttributes provided")
}
