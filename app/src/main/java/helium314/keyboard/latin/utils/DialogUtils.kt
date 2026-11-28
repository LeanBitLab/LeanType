package helium314.keyboard.latin.utils

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.CheckedTextView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings

private const val MAX_CORNER_RADIUS_DP = 28
private const val WINDOW_INSET_DP = 16
private const val MIN_ACCENT_CONTRAST = 4.5

// todo: ideally the custom InputMethodPicker would be removed / replaced with compose dialog, then this can be removed
fun getPlatformDialogThemeContext(context: Context): Context {
    // light or dark like the keyboard, not like the system, so everything the dialog draws itself stays readable
    // An activity theme, because {@link AlertDialog.Builder.create()} doesn't honor a specified dialog theme with
    // createThemeContextWrapper=false, the result dialog box would have unneeded paddings around it.
    val isLight = ColorUtils.calculateLuminance(keyboardDialogBackgroundColor()) > 0.4
    return ContextThemeWrapper(context,
        if (isLight) android.R.style.Theme_DeviceDefault_Light else android.R.style.Theme_DeviceDefault)
}

private fun keyboardDialogBackgroundColor() =
    ColorUtils.setAlphaComponent(Settings.getValues().mColors.get(ColorType.MAIN_BACKGROUND), 0xFF)

/** Gives a dialog opened from the keyboard the keyboard's colours and corners. Call after [AlertDialog.show]. */
fun AlertDialog.applyKeyboardStyle() {
    val window = window ?: return
    val colors = Settings.getValues().mColors
    val density = context.resources.displayMetrics.density
    val background = keyboardDialogBackgroundColor()
    val textColor = ColorUtils.setAlphaComponent(colors.get(ColorType.KEY_TEXT), 0xFF)
    val accent = ColorUtils.setAlphaComponent(colors.get(ColorType.ACTION_KEY_BACKGROUND), 0xFF)
    val accentIsReadable = ColorUtils.calculateContrast(accent, background) >= MIN_ACCENT_CONTRAST
    val shape = GradientDrawable().apply {
        // the largest key radius would cut into the text
        cornerRadius = minOf(keyboardCornerRadiusPx(context.resources), MAX_CORNER_RADIUS_DP * density)
        setColor(background)
    }
    window.setBackgroundDrawable(InsetDrawable(shape, (WINDOW_INSET_DP * density).toInt()))

    val titleId = context.resources.getIdentifier("alertTitle", "id", "android")
    if (titleId != 0) findViewById<TextView>(titleId)?.setTextColor(textColor)
    findViewById<TextView>(android.R.id.message)?.setTextColor(textColor)
    for (which in intArrayOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) {
        getButton(which)?.setTextColor(if (accentIsReadable) accent else textColor)
    }

    val list = listView ?: return
    fun styleRow(row: View) {
        if (row !is TextView) return
        row.setTextColor(textColor)
        if (row is CheckedTextView) row.checkMarkTintList = ColorStateList.valueOf(textColor)
    }
    list.setBackgroundColor(Color.TRANSPARENT)
    // rows are created while the list is laid out, which may be after this
    list.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
        override fun onChildViewAdded(parent: View?, child: View) = styleRow(child)
        override fun onChildViewRemoved(parent: View?, child: View?) = Unit
    })
    for (i in 0 until list.childCount) styleRow(list.getChildAt(i))
}
