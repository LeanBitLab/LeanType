// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.common

import android.graphics.Color
import androidx.core.graphics.ColorUtils

/** Resolve the palette once per theme, including themes based on the system accent. */
internal fun defaultFlickLabels(
    accent: Int, text: Int, background: Int, key: Int, holo: Boolean, highContrast: Boolean = false
): FlickLabelColors {
    // Use the harder of the key and backdrop so toggling borders doesn't change the hints.
    // Holo draws its translucent key faces over the backdrop.
    val surface = if (!holo && ColorUtils.calculateContrast(text, key) <=
        ColorUtils.calculateContrast(text, background)) key else background
    val lightText = ColorUtils.calculateLuminance(text) > ColorUtils.calculateLuminance(surface)
    val white = ColorUtils.calculateContrast(Color.WHITE, surface)
    val ink = if (white >= 4.0 && lightText || white > ColorUtils.calculateContrast(Color.BLACK, surface))
        Color.WHITE else Color.BLACK
    val maxContrast = if (ink == Color.WHITE) white else ColorUtils.calculateContrast(ink, surface)
    val highlight = referenceHighlight(surface, accent, text, ink, lightText, maxContrast)

    fun readable(color: Int, resting: Double, held: Double): Int {
        for (step in 0 until 20) {
            val candidate = ColorUtils.blendARGB(color, ink, step / 20f)
            if (ColorUtils.calculateContrast(candidate, surface) >= resting &&
                ColorUtils.calculateContrast(candidate, highlight) >= held) return candidate
        }
        return ink
    }

    val chroma = maxOf(Color.red(accent), Color.green(accent), Color.blue(accent)) -
        minOf(Color.red(accent), Color.green(accent), Color.blue(accent))
    val target = when {
        highContrast -> 10.0
        chroma < 48 -> 8.8
        else -> 7.4
    }
    val tint = if (chroma < 20 && text != accent) ColorUtils.blendARGB(surface, text, .8f) else accent
    val letters = readable(tint, minOf(maxContrast * .95, target), 4.0)
    val symbolTarget = (ColorUtils.calculateContrast(letters, surface) * .7)
        .coerceIn(3.0, if (highContrast) 7.0 else 4.3)
    return FlickLabelColors(letters, readable(surface, symbolTarget, 3.0))
}

// Check a highlighted surface as well as the idle one. This reference is independent of
// borders and never changes the pressed background selected by the keyboard theme.
private fun referenceHighlight(surface: Int, accent: Int, text: Int, ink: Int, lightText: Boolean, inkContrast: Double): Int {
    val contrast = ColorUtils.calculateContrast(text, surface)
    val tint = ColorUtils.blendARGB(surface, accent, .22f)
    val lighten = if (contrast >= 6.5) lightText else !lightText
    val minText = minOf(3.0, contrast)
    val minInk = minOf(4.5, inkContrast)
    for (step in 0..20) for (side in 0..1) {
        val shade = if ((side == 0) == lighten) Color.WHITE else Color.BLACK
        val candidate = ColorUtils.blendARGB(tint, shade, step / 20f)
        if (ColorUtils.calculateContrast(candidate, surface) >= 1.4 &&
            ColorUtils.calculateContrast(text, candidate) >= minText &&
            ColorUtils.calculateContrast(ink, candidate) >= minInk) return candidate
    }
    return tint
}
