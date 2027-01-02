// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.graphics.Typeface
import helium314.keyboard.latin.common.isEmoji
import helium314.keyboard.latin.utils.TypefaceUtils

/** Cache the two weights per source typeface for the lifetime of the settings snapshot. */
internal class KeyLabelWeights(private val letters: Int, private val symbols: Int) {
    private val letterFaces = HashMap<Typeface, Typeface>()
    private val symbolFaces = HashMap<Typeface, Typeface>()

    fun select(label: String?, base: Typeface): Typeface {
        if (label == null || isEmoji(label)) return base
        return selectText(label, base)
    }

    // KeyboardView has already checked for emoji to choose the font and color.
    fun selectText(label: String, base: Typeface): Typeface {
        if (label.isEmpty()) return base
        val alphanumeric = Character.isLetterOrDigit(label.codePointAt(0))
        val weight = if (alphanumeric) letters else symbols
        if (weight !in 100..900) return base
        val faces = if (alphanumeric) letterFaces else symbolFaces
        return faces.getOrPut(base) { TypefaceUtils.withWeight(base, weight) }
    }
}
