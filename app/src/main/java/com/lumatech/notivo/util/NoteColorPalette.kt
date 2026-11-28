package com.lumatech.notivo.util

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import androidx.annotation.ColorInt

/**
 * Provides pastel note background color themes with automatic Light/Dark mode adaptation.
 */
object NoteColorPalette {
    data class ColorOption(
        val name: String,
        val lightHex: String,
        val darkHex: String
    )

    val options: List<ColorOption> = listOf(
        ColorOption("Biel", "#FFFFFF", "#1C1B21"),
        ColorOption("Masłowy", "#FFF8E1", "#6E5405"),
        ColorOption("Miodowy", "#FFECB3", "#824A05"),
        ColorOption("Brzoskwiniowy", "#FBE9E7", "#9C3616"),
        ColorOption("Łososiowy", "#FFEBEE", "#A32136"),
        ColorOption("Różany", "#FCE4EC", "#942068"),
        ColorOption("Lawendowy", "#F3E5F5", "#6E24A8"),
        ColorOption("Indygo", "#E8EAF6", "#2B3DB5"),
        ColorOption("Błękitny", "#E3F2FD", "#0E5B9E"),
        ColorOption("Turkusowy", "#E0F2F1", "#09635E"),
        ColorOption("Miętowy", "#E8F5E9", "#116332"),
        ColorOption("Piaskowy", "#EFEBE9", "#6B4B36")
    )

    @ColorInt
    fun resolveBackgroundColor(context: Context, lightHex: String?): Int? {
        if (lightHex.isNullOrBlank()) return null
        val isDark = isDarkThemeActive(context)
        val matched = options.firstOrNull { it.lightHex.equals(lightHex, ignoreCase = true) }
        val resolvedHex = when {
            matched != null && isDark -> matched.darkHex
            matched != null -> matched.lightHex
            else -> lightHex
        }
        return runCatching { Color.parseColor(resolvedHex) }.getOrNull()
    }

    fun isDarkThemeActive(context: Context): Boolean {
        val nightModeFlags =
            context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightModeFlags == Configuration.UI_MODE_NIGHT_YES
    }
}
