// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.suggestions

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.updateLayoutParams
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.keyboardCornerRadiusPx
import helium314.keyboard.latin.utils.withKeyboardCorners
import kotlin.math.roundToInt

/** The shared look of the chips in the suggestion strip: clipboard, screenshot, calculation and text expander. */
object SuggestionChip {
    /** inset of toolbar_key_background, so a chip is as high as the visible background of a toolbar key */
    private const val TOOLBAR_KEY_INSET_DP = 3
    private const val IMAGE_MARGIN_DP = 3
    private const val CLOSE_BACKGROUND_MARGIN_DP = 3
    // how far the close button background is moved towards white; dark chips need much less to stand out
    private const val CLOSE_LIGHTEN_ON_LIGHT = 0.55f
    private const val CLOSE_LIGHTEN_ON_DARK = 0.14f
    private const val CLOSE_ICON_FRACTION = 0.5f

    /** The margin between the edge of a chip and an icon or image in it, on all sides. */
    fun contentMargin(res: Resources): Int = IMAGE_MARGIN_DP.dpToPx(res)

    fun height(toolbarKeySize: Int, res: Resources): Int =
        (toolbarKeySize - 2 * TOOLBAR_KEY_INSET_DP.dpToPx(res)).coerceAtLeast(1)

    /** Size of an image filling a chip of [chipHeight] in a view of [width], with the same margin on all sides. */
    fun imageSize(width: Int, chipHeight: Int, res: Resources): Pair<Int, Int> {
        val margin = IMAGE_MARGIN_DP.dpToPx(res)
        return (width - 2 * (TOOLBAR_KEY_INSET_DP.dpToPx(res) + margin)).coerceAtLeast(1) to
            (chipHeight - 2 * margin).coerceAtLeast(1)
    }

    /** The chip keeps [height] and stays vertically centered, no matter how high the view is. */
    fun background(context: Context, height: Int): Drawable? {
        val chip = ContextCompat.getDrawable(context, R.drawable.clipboard_suggestion_background)
            ?.withKeyboardCorners(context.resources) as? LayerDrawable ?: return null
        val side = TOOLBAR_KEY_INSET_DP.dpToPx(context.resources)
        chip.setLayerInset(0, side, 0, side, 0)
        chip.setLayerHeight(0, height)
        chip.setLayerGravity(0, Gravity.CENTER_VERTICAL or Gravity.FILL_HORIZONTAL)
        Settings.getValues().mColors.setColor(chip, ColorType.CLIPBOARD_SUGGESTION_BACKGROUND)
        return chip
    }

    /** Styles the views from clipboard_suggestion, screenshot_suggestion and inline_suggestion, others are not changed. */
    fun apply(root: View, toolbarKeySize: Int) {
        val close = root.findViewById<ImageView>(R.id.clipboard_suggestion_close)
            ?: root.findViewById(R.id.screenshot_suggestion_close)
            ?: root.findViewById(R.id.inline_suggestion_close)
            ?: return
        val res = root.resources
        val height = height(toolbarKeySize, res)
        val side = TOOLBAR_KEY_INSET_DP.dpToPx(res)
        root.background = background(root.context, height)
        // set after the background, which would otherwise define the padding
        val thumbnail = root.findViewById<View>(R.id.screenshot_paste_button)
        val extract = root.findViewById<View>(R.id.screenshot_extract_text_button)?.takeIf { it.visibility == View.VISIBLE }
        // no extra padding at the end, so the close button sits at the edge of the chip
        val startExtra = if (thumbnail != null && extract == null) contentMargin(res) else 0 // the chip starts at the inset, so this is the left margin of the thumbnail
        root.setPaddingRelative(side + startExtra, 0, side, 0)
        thumbnail?.updateLayoutParams<LinearLayout.LayoutParams> {
            this.height = height - 2 * CLOSE_BACKGROUND_MARGIN_DP.dpToPx(res)
            gravity = Gravity.CENTER_VERTICAL
            topMargin = 0
            bottomMargin = 0
        }
        // as wide as the close button, so the thumbnail between them is centered in the chip
        extract?.updateLayoutParams<LinearLayout.LayoutParams> {
            width = height
            this.height = height
            gravity = Gravity.CENTER_VERTICAL
        }
        applyToCloseButton(close, height)
    }

    // the view is a square as high as the chip, so the drawn background has the same margin on all sides
    private fun applyToCloseButton(close: ImageView, chipHeight: Int) {
        val res = close.resources
        close.updateLayoutParams<LinearLayout.LayoutParams> {
            width = chipHeight
            height = chipHeight
            gravity = Gravity.CENTER_VERTICAL
        }
        val margin = CLOSE_BACKGROUND_MARGIN_DP.dpToPx(res)
        val size = (chipHeight - 2 * margin).coerceAtLeast(1)
        val shape = GradientDrawable().apply {
            // follows the corners of the chip around it
            cornerRadius = (keyboardCornerRadiusPx(res).coerceAtMost(chipHeight / 2f) - margin).coerceAtLeast(0f)
            setColor(closeBackgroundColor(Settings.getValues().mColors.get(ColorType.CLIPBOARD_SUGGESTION_BACKGROUND)))
        }
        val layers = LayerDrawable(arrayOf<Drawable>(shape)).apply {
            setLayerSize(0, size, size)
            setLayerGravity(0, Gravity.CENTER)
        }
        close.background = RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(Color.GRAY, 0x40)), layers, null)
        val iconSize = (size * CLOSE_ICON_FRACTION).roundToInt()
        val padding = ((chipHeight - iconSize) / 2).coerceAtLeast(0)
        close.setPadding(padding, padding, padding, padding)
    }

    /** Always lighter than the chip, except on a (nearly) white chip, where that would be invisible. */
    internal fun closeBackgroundColor(chipColor: Int): Int {
        val opaque = ColorUtils.setAlphaComponent(chipColor, 0xFF)
        val luminance = ColorUtils.calculateLuminance(opaque)
        return when {
            luminance > 0.85 -> ColorUtils.blendARGB(opaque, Color.BLACK, 0.06f)
            luminance > 0.2 -> ColorUtils.blendARGB(opaque, Color.WHITE, CLOSE_LIGHTEN_ON_LIGHT)
            else -> ColorUtils.blendARGB(opaque, Color.WHITE, CLOSE_LIGHTEN_ON_DARK)
        }
    }
}
