package io.github.mmarchesotti.glyphboard.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

/**
 * All colours used by the keyboard. Values for [DARK] were sampled from the reference
 * screenshots (Material Blue Grey 900 surface with a teal accent).
 */
data class KeyboardTheme(
    val background: Int,
    val barBackground: Int,
    val barSelected: Int,
    val keyText: Int,
    val hintText: Int,
    val functionText: Int,
    val keyPressed: Int,
    val spaceBar: Int,
    val spaceText: Int,
    val accent: Int,
    val accentText: Int,
    val popupBackground: Int,
    val popupSelected: Int,
    val popupSelectedText: Int,
    val indicatorTrack: Int,
    val divider: Int,
    val keyFill: Int, // 0 = borderless keys (reference look)
) {
    companion object {
        val DARK = KeyboardTheme(
            background = Color.parseColor("#263238"),
            barBackground = Color.parseColor("#21272B"),
            barSelected = Color.parseColor("#263238"),
            keyText = Color.parseColor("#D7D9DB"),
            hintText = Color.parseColor("#A3A9AD"),
            functionText = Color.parseColor("#C9CDD0"),
            keyPressed = Color.parseColor("#37474F"),
            spaceBar = Color.parseColor("#3B464C"),
            spaceText = Color.parseColor("#B0B6BA"),
            accent = Color.parseColor("#80CBC4"),
            accentText = Color.parseColor("#263238"),
            popupBackground = Color.parseColor("#3C474B"),
            popupSelected = Color.parseColor("#4DB6AC"),
            popupSelectedText = Color.WHITE,
            indicatorTrack = Color.parseColor("#1E2529"),
            divider = Color.parseColor("#1E2529"),
            keyFill = 0,
        )

        val LIGHT = KeyboardTheme(
            background = Color.parseColor("#ECEFF1"),
            barBackground = Color.parseColor("#DDE3E6"),
            barSelected = Color.parseColor("#ECEFF1"),
            keyText = Color.parseColor("#263238"),
            hintText = Color.parseColor("#5F6B71"),
            functionText = Color.parseColor("#37474F"),
            keyPressed = Color.parseColor("#CFD8DC"),
            spaceBar = Color.parseColor("#FFFFFF"),
            spaceText = Color.parseColor("#5F6B71"),
            accent = Color.parseColor("#26A69A"),
            accentText = Color.WHITE,
            popupBackground = Color.parseColor("#FFFFFF"),
            popupSelected = Color.parseColor("#26A69A"),
            popupSelectedText = Color.WHITE,
            indicatorTrack = Color.parseColor("#CFD8DC"),
            divider = Color.parseColor("#CFD8DC"),
            keyFill = 0,
        )

        val AMOLED = DARK.copy(
            background = Color.BLACK,
            barBackground = Color.parseColor("#0B0E10"),
            barSelected = Color.BLACK,
            keyPressed = Color.parseColor("#263238"),
            spaceBar = Color.parseColor("#1E272C"),
            indicatorTrack = Color.parseColor("#151A1D"),
            divider = Color.parseColor("#151A1D"),
        )

        fun resolve(context: Context, name: String): KeyboardTheme = when (name) {
            "light" -> LIGHT
            "amoled" -> AMOLED
            "system" -> {
                val night = context.resources.configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
                if (night) DARK else LIGHT
            }
            else -> DARK
        }
    }
}
