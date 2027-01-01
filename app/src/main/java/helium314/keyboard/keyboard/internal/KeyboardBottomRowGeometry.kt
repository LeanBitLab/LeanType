// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.keyboard.internal

import android.content.Context
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsValues
import helium314.keyboard.latin.utils.ResourceUtils

/**
 * Unified calculator for bottom row dimensions and positioning.
 * Ensures pixel-exact parity of the bottom row (spacebar row) across all views:
 * main keyboard, emoji palettes, clipboard history, handwriting, and secondary modes.
 */
object KeyboardBottomRowGeometry {

    data class Dimensions(
        val bottomRowY: Int,
        val bottomRowKeyHeight: Int,
        val bottomRowAreaHeight: Int,
        val bottomPadding: Int,
        val totalKeyboardHeight: Int
    )

    internal fun heightChange(height: Int, scale: Float): Int =
        if (height <= 0) 0 else Math.round(height * scale).coerceAtLeast(1) - height

    fun getDimensions(context: Context, sv: SettingsValues = Settings.getValues()): Dimensions {
        val res = context.resources
        val totalHeight = ResourceUtils.getSecondaryKeyboardHeight(res, sv)
        val switcher = KeyboardSwitcher.getInstance()
        val mainKb = if (sv.mBottomRowHeightScale == 1f) switcher.keyboard else switcher.mainKeyboardView?.keyboard
        // Prefer the real row, including its gaps and rounding. Hex rows interlock and use the fallback.
        if (mainKb != null && mainKb.mId.mHeight == totalHeight && !mainKb.isHexagonal
            && mainKb.mId.isAlphaOrSymbolKeyboard) {
            val bottomKey = findBottomRowKey(mainKb.sortedKeys)
            if (bottomKey != null) {
                return Dimensions(
                    bottomRowY = bottomKey.y,
                    bottomRowKeyHeight = bottomKey.height,
                    bottomRowAreaHeight = mainKb.mOccupiedHeight - bottomKey.y,
                    bottomPadding = mainKb.mOccupiedHeight - (bottomKey.y + bottomKey.height),
                    totalKeyboardHeight = mainKb.mOccupiedHeight
                )
            }
        }

        val isFloating = helium314.keyboard.latin.FloatingKeyboardManager.isFloatingMode(context)
        val topPadding = if (isFloating) 0 else res.getFraction(R.fraction.config_keyboard_top_padding_holo, totalHeight, totalHeight).toInt()
        val bottomPadding = if (isFloating) 0 else (res.getFraction(R.fraction.config_keyboard_bottom_padding_holo, totalHeight, totalHeight) * sv.mBottomPaddingScale).toInt()

        val level = if (sv.mNarrowKeyGaps) sv.mNarrowKeyGapsLevel else 0
        val verticalGap = if (level <= 0) {
            res.getFraction(R.fraction.config_key_vertical_gap_holo, totalHeight, totalHeight).toInt()
        } else {
            val narrow = res.getFraction(R.fraction.config_key_vertical_gap_holo_narrow, totalHeight, totalHeight)
            val factor = (10 - level).coerceIn(0, 9) / 9f
            (narrow * if (sv.mThemeKeyBorders) factor else factor.coerceAtLeast(0.1f)).toInt()
        }

        val baseHeight = totalHeight - topPadding - bottomPadding + verticalGap
        val rowCount = KeyboardParams.DEFAULT_KEYBOARD_ROWS + if (sv.mShowsNumberRow) 1 else 0
        val rowHeight = baseHeight.toFloat() / rowCount
        val bottomRowY = Math.round(topPadding.toFloat() + (rowCount - 1) * rowHeight)
        val bottomRowKeyHeight = (rowHeight - verticalGap).toInt()
        val bottomRowAreaHeight = totalHeight - bottomRowY

        val extra = heightChange(bottomRowKeyHeight, sv.mBottomRowHeightScale)
        return Dimensions(
            bottomRowY = bottomRowY,
            bottomRowKeyHeight = bottomRowKeyHeight + extra,
            bottomRowAreaHeight = bottomRowAreaHeight + extra,
            bottomPadding = bottomPadding,
            totalKeyboardHeight = totalHeight + extra
        )
    }

    /**
     * A key of the lowest row. This is usually the space bar's row, but not every layout has the space bar there
     * (Japanese 12-key grid, custom layouts).
     */
    internal fun findBottomRowKey(sortedKeys: List<Key>): Key? {
        // Keys are in row/column order. Keep the first real key on the last nonempty row.
        var first: Key? = null
        for (i in sortedKeys.indices.reversed()) {
            val key = sortedKeys[i]
            if (first != null && key.y != first.y) break
            if (!key.isSpacer) first = key
        }
        return first
    }
}
