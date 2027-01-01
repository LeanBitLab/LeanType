/*
 * Copyright (C) 2014 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */
package helium314.keyboard.keyboard

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.TypedValue
import android.view.ContextThemeWrapper
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.AllColors
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Colors
import helium314.keyboard.latin.common.DefaultColors
import helium314.keyboard.latin.common.DynamicColors
import helium314.keyboard.latin.common.FlickLabelColors
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.brightenOrDarken
import helium314.keyboard.latin.utils.isBrightColor
import helium314.keyboard.latin.utils.isGoodContrast
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsActivity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.EnumMap
import androidx.core.graphics.toColorInt

class KeyboardTheme // Note: The themeId should be aligned with "themeId" attribute of Keyboard style in values/themes-<style>.xml.
private constructor(val themeId: Int, val mStyleId: Int) {
    override fun equals(other: Any?) = if (other === this) true
        else (other as? KeyboardTheme)?.themeId == themeId

    override fun hashCode(): Int {
        return themeId
    }

    companion object {
        // old themes, now called styles
        const val STYLE_MATERIAL = "Material"
        const val STYLE_HOLO = "Holo"
        const val STYLE_ROUNDED = "Rounded"

        // new themes that are just colors
        const val THEME_LIGHT = "light"
        const val THEME_LEANBITLAB_LIGHT = "leanbitlab_light"
        const val THEME_LEANBITLAB_DARK = "leanbitlab_dark"
        const val THEME_HOLO_WHITE = "holo_white"
        const val THEME_DARK = "dark"
        const val THEME_DARKER = "darker"
        const val THEME_BLACK = "black"
        const val THEME_DYNAMIC = "dynamic"
        const val THEME_BLUE_GRAY = "blue_gray"
        const val THEME_BROWN = "brown"
        const val THEME_CHOCOLATE = "chocolate"
        const val THEME_CLOUDY = "cloudy"
        const val THEME_FOREST = "forest"
        const val THEME_INDIGO = "indigo"
        const val THEME_MINT_AND_PINK = "mint_and_pink"
        const val THEME_PINK = "pink"
        const val THEME_SAND = "sand"
        const val THEME_VIOLETTE = "violette"
        const val THEME_DYNAMIC_VIVID = "dynamic_vivid"
        const val THEME_WARM_NIGHT = "warm_night"
        const val THEME_HIGH_CONTRAST_LIGHT = "high_contrast_light"
        const val THEME_HIGH_CONTRAST_DARK = "high_contrast_dark"
        const val THEME_ARCTIC = "arctic"
        const val THEME_SOLAR_LIGHT = "solar_light"
        const val THEME_SOLAR_DARK = "solar_dark"
        const val THEME_OCEAN = "ocean"
        const val THEME_DYNAMIC_SUBTLE = "dynamic_subtle"
        const val THEME_CLEAN_LIGHT = "clean_light"
        const val THEME_CLEAN_DARK = "clean_dark"
        const val THEME_GRAPHITE = "graphite"
        const val THEME_PURE_BLACK = "pure_black"
        const val THEME_DEEP_SEA = "deep_sea"
        const val THEME_PASTEL = "pastel"
        /** built-in names added after users could already have saved themes under them */
        val NEWER_THEMES = setOf(
            THEME_DYNAMIC_VIVID, THEME_WARM_NIGHT, THEME_HIGH_CONTRAST_LIGHT, THEME_HIGH_CONTRAST_DARK,
            THEME_ARCTIC, THEME_SOLAR_LIGHT, THEME_SOLAR_DARK, THEME_OCEAN, THEME_DYNAMIC_SUBTLE,
            THEME_CLEAN_LIGHT, THEME_CLEAN_DARK, THEME_GRAPHITE, THEME_PURE_BLACK, THEME_DEEP_SEA, THEME_PASTEL,
        )
        /** names that user themes can't be given, whether or not the theme is currently available */
        private val BUILT_IN_THEMES = NEWER_THEMES + setOf(
            THEME_LIGHT, THEME_LEANBITLAB_LIGHT, THEME_LEANBITLAB_DARK, THEME_HOLO_WHITE, THEME_DARK, THEME_DARKER,
            THEME_BLACK, THEME_DYNAMIC, THEME_BLUE_GRAY, THEME_BROWN, THEME_CHOCOLATE, THEME_CLOUDY, THEME_FOREST,
            THEME_INDIGO, THEME_MINT_AND_PINK, THEME_PINK, THEME_SAND, THEME_VIOLETTE,
        )
        fun getAvailableDefaultColors(prefs: SharedPreferences, isNight: Boolean) = listOfNotNull(
            if (!isNight) THEME_LIGHT else null,
            if (!isNight) THEME_LEANBITLAB_LIGHT else null,
            THEME_LEANBITLAB_DARK,
            THEME_DARK,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) THEME_DYNAMIC else null,
            if (prefs.getString(Settings.PREF_THEME_STYLE, Defaults.PREF_THEME_STYLE) == STYLE_HOLO) THEME_HOLO_WHITE else null,
            THEME_DARKER,
            THEME_BLACK,
            if (!isNight) THEME_BLUE_GRAY else null,
            if (!isNight) THEME_BROWN else null,
            THEME_CHOCOLATE,
            THEME_CLOUDY,
            THEME_FOREST,
            if (!isNight) THEME_INDIGO else null,
            if (!isNight) THEME_PINK else null,
            THEME_MINT_AND_PINK,
            if (!isNight) THEME_SAND else null,
            THEME_VIOLETTE,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) THEME_DYNAMIC_VIVID else null,
            THEME_WARM_NIGHT,
            if (!isNight) THEME_HIGH_CONTRAST_LIGHT else null,
            THEME_HIGH_CONTRAST_DARK,
            THEME_ARCTIC,
            if (!isNight) THEME_SOLAR_LIGHT else null,
            THEME_SOLAR_DARK,
            if (!isNight) THEME_OCEAN else null,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) THEME_DYNAMIC_SUBTLE else null,
            if (!isNight) THEME_CLEAN_LIGHT else null,
            THEME_CLEAN_DARK,
            THEME_GRAPHITE,
            THEME_PURE_BLACK,
            THEME_DEEP_SEA,
            if (!isNight) THEME_PASTEL else null,
        )
        val STYLES = arrayOf(STYLE_MATERIAL, STYLE_HOLO, STYLE_ROUNDED)

        // These should be aligned with Keyboard.themeId and Keyboard.Case.keyboardTheme
        // attributes' values in attrs.xml.
        private const val THEME_ID_HOLO_BASE = 0
        private const val THEME_ID_LXX_BASE = 1
        private const val THEME_ID_LXX_BASE_BORDER = 2
        private const val THEME_ID_ROUNDED_BASE = 3
        private const val THEME_ID_ROUNDED_BASE_BORDER = 4
        private const val DEFAULT_THEME_ID = THEME_ID_LXX_BASE

        private val KEYBOARD_THEMES = arrayOf(
            KeyboardTheme(THEME_ID_HOLO_BASE, R.style.KeyboardTheme_HoloBase),
            KeyboardTheme(THEME_ID_LXX_BASE, R.style.KeyboardTheme_LXX_Base),
            KeyboardTheme(THEME_ID_LXX_BASE_BORDER, R.style.KeyboardTheme_LXX_Base_Border),
            KeyboardTheme(THEME_ID_ROUNDED_BASE, R.style.KeyboardTheme_Rounded_Base),
            KeyboardTheme(THEME_ID_ROUNDED_BASE_BORDER, R.style.KeyboardTheme_Rounded_Base_Border)
        )

        // named colors, with names from old settings
        const val COLOR_ACCENT = "accent"
        const val COLOR_GESTURE = "gesture"
        const val COLOR_SUGGESTION_TEXT = "suggestion_text"
        const val COLOR_TEXT = "text"
        const val COLOR_HINT_TEXT = "hint_text"
        const val COLOR_KEYS = "keys"
        const val COLOR_FUNCTIONAL_KEYS = "functional_keys"
        const val COLOR_SPACEBAR = "spacebar"
        const val COLOR_SPACEBAR_TEXT = "spacebar_text"
        const val COLOR_BACKGROUND = "background"
        const val COLOR_STRIP_BACKGROUND = "strip_background"
        const val COLOR_TOOLBAR_KEY = "toolbar_key"

        fun getKeyboardTheme(context: Context): KeyboardTheme {
            val prefs = context.prefs()
            val style = prefs.getString(Settings.PREF_THEME_STYLE, Defaults.PREF_THEME_STYLE)
            val borders = prefs.getBoolean(Settings.PREF_THEME_KEY_BORDERS, Defaults.PREF_THEME_KEY_BORDERS)
            val matchingId = when (style) {
                STYLE_HOLO -> THEME_ID_HOLO_BASE
                STYLE_ROUNDED -> if (borders) THEME_ID_ROUNDED_BASE_BORDER else THEME_ID_ROUNDED_BASE
                else -> if (borders) THEME_ID_LXX_BASE_BORDER else THEME_ID_LXX_BASE
            }
            return KEYBOARD_THEMES.firstOrNull { it.themeId == matchingId } ?: KEYBOARD_THEMES[DEFAULT_THEME_ID]
        }

        fun getThemeActionAndEmojiKeyLabelFlags(themeId: Int): Int {
            return if (themeId == THEME_ID_LXX_BASE || themeId == THEME_ID_ROUNDED_BASE) Key.LABEL_FLAGS_KEEP_BACKGROUND_ASPECT_RATIO else 0
        }

        fun getColorsForCurrentTheme(context: Context): Colors {
            val prefs = context.prefs()
            val isNight = SettingsActivity.forceNight
                ?: (ResourceUtils.isNight(context.resources) && prefs.getBoolean(Settings.PREF_THEME_DAY_NIGHT, Defaults.PREF_THEME_DAY_NIGHT))
            val themeName = SettingsActivity.forceTheme ?: if (isNight)
                prefs.getString(Settings.PREF_THEME_COLORS_NIGHT, Defaults.PREF_THEME_COLORS_NIGHT)
            else
                prefs.getString(Settings.PREF_THEME_COLORS, Defaults.PREF_THEME_COLORS)
            val themeStyle = prefs.getString(Settings.PREF_THEME_STYLE, Defaults.PREF_THEME_STYLE)

            val safeThemeName = themeName ?: Defaults.PREF_THEME_COLORS
            val safeThemeStyle = themeStyle ?: Defaults.PREF_THEME_STYLE
            return getThemeColors(safeThemeName, safeThemeStyle, context, prefs, isNight)
        }

        fun getThemeColors(
            themeName: String, themeStyle: String, context: Context, prefs: SharedPreferences, isNight: Boolean,
            loadBackgroundImage: Boolean = true,
        ): Colors {
            val hasBorders = prefs.getBoolean(Settings.PREF_THEME_KEY_BORDERS, Defaults.PREF_THEME_KEY_BORDERS)
            val backgroundImage = if (loadBackgroundImage) Settings.readUserBackgroundImage(context, isNight) else null
            // a user theme saved under one of the newer built-in names keeps its own colors
            val builtInName = if (themeName in NEWER_THEMES && themeName in getExistingThemeNames(prefs)) null else themeName
            fun flick(letters: String, symbols: String, pressed: FlickLabelColors? = null) =
                FlickLabelColors(letters.toColorInt(), symbols.toColorInt(), pressed)
            fun simple(
                accent: String, background: String, key: String, functionalKey: String, text: String, hint: String,
                autoCorrect: String, typedWord: String, suggestion: String? = null,
                flickLabels: FlickLabelColors? = null,
            ) = DefaultColors(
                themeStyle, hasBorders, accent.toColorInt(), background.toColorInt(), key.toColorInt(),
                functionalKey.toColorInt(), key.toColorInt(), text.toColorInt(), hint.toColorInt(),
                keyboardBackground = backgroundImage, autoCorrectOverride = autoCorrect.toColorInt(),
                typedWordOverride = typedWord.toColorInt(), suggestionOverride = suggestion?.toColorInt(),
                flickLabels = flickLabels,
                highContrast = themeName == THEME_HIGH_CONTRAST_DARK || themeName == THEME_HIGH_CONTRAST_LIGHT
            )
            return when (builtInName) {
                THEME_DYNAMIC, THEME_DYNAMIC_VIVID, THEME_DYNAMIC_SUBTLE -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                        DynamicColors(
                            context, themeStyle, hasBorders, backgroundImage, when (themeName) {
                                THEME_DYNAMIC_VIVID -> DynamicColors.Variant.VIVID
                                THEME_DYNAMIC_SUBTLE -> DynamicColors.Variant.SUBTLE
                                else -> DynamicColors.Variant.DEFAULT
                            }
                        )
                    else getThemeColors(if (isNight) THEME_DARK else THEME_LIGHT, themeStyle, context, prefs, isNight, loadBackgroundImage)
                }
                THEME_WARM_NIGHT -> simple("#E0954A", "#1C1712", "#2A231C", "#352C23", "#F1D9B5", "#A88F70", "#F0A050", "#E39BB0")
                THEME_HIGH_CONTRAST_LIGHT -> simple("#0040DD", "#C8C8C8", "#FFFFFF", "#A0A0A0", "#000000", "#000000", "#0030B0", "#A0001C")
                THEME_HIGH_CONTRAST_DARK -> simple("#FFD400", "#000000", "#2A2A2A", "#4A4A4A", "#FFFFFF", "#FFD400", "#FFD400", "#4FC3F7")
                THEME_ARCTIC -> simple("#88C0D0", "#2E3440", "#3B4252", "#434C5E", "#ECEFF4", "#A5ADBA", "#88C0D0", "#D8A8CE")
                THEME_SOLAR_LIGHT -> simple("#268BD2", "#EEE8D5", "#FDF6E3", "#E2DBC6", "#073642", "#657B83", "#165E96", "#B02A6C")
                THEME_SOLAR_DARK -> simple("#2AA198", "#002B36", "#073642", "#0B4552", "#EEE8D5", "#93A1A1", "#2AA198", "#E36BA8")
                THEME_OCEAN -> simple("#0277BD", "#D7ECF5", "#FFFFFF", "#A9D3E6", "#0B2E40", "#4A6B7C", "#01659F", "#B0184F")
                THEME_CLEAN_LIGHT -> simple("#3E7BFA", "#EEF0F3", "#FFFFFF", "#D8DCE2", "#1B1B1F", "#6B6F76", "#1F5FD6", "#B8205E")
                THEME_CLEAN_DARK -> simple("#5A9BFF", "#17181A", "#2A2B2E", "#3A3C40", "#F2F2F4", "#A0A3A8", "#5A9BFF", "#FF6FA5")
                THEME_GRAPHITE -> simple(
                    "#1CB8ED", "#000000", "#575757", "#212121", "#FFFFFF", "#3CC3F2", "#FFFFFF", "#FF4FA0", "#1CB8ED",
                    flickLabels = if (themeStyle == STYLE_HOLO) null else flick("#64F4FF", "#C7C7C7"),
                )
                THEME_PURE_BLACK -> simple("#8AB4F8", "#000000", "#141414", "#222222", "#D6D6D6", "#8A8A8A", "#8AB4F8", "#F28AB8")
                THEME_DEEP_SEA -> simple("#4FC3F7", "#0A1A26", "#12283A", "#1A3549", "#E1F2FB", "#8BA9BC", "#4FC3F7", "#FF8A80")
                THEME_PASTEL -> simple("#9E63CC", "#F3ECF7", "#FFFFFF", "#E3D3EE", "#3A2A45", "#7D6A8A", "#7B3BB0", "#C2185B")
                THEME_LEANBITLAB_LIGHT -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    "#9AA0A6".toColorInt(), // Accent (Google Grey 500) - Darker than functional (#DADCE0)
                    "#F1F3F4".toColorInt(), // Background (Google Light Grey)
                    "#FFFFFF".toColorInt(), // Key Bg
                    "#DADCE0".toColorInt(), // Functional Key (Google Grey)
                    "#FFFFFF".toColorInt(), // Spacebar
                    "#000000".toColorInt(), // Text
                    "#B3000000".toColorInt(), // Hint
                    keyboardBackground = backgroundImage
                )
                THEME_LEANBITLAB_DARK -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    "#5F6368".toColorInt(), // Accent (Google Grey 700) - Lighter than functional (#3C4043)
                    "#202124".toColorInt(), // Background (Google Dark)
                    "#303134".toColorInt(), // Key Bg (Google Dark Key)
                    "#3C4043".toColorInt(), // Functional Key (Google Dark Lighter)
                    "#303134".toColorInt(), // Spacebar
                    "#FFFFFF".toColorInt(), // Text
                    "#B3FFFFFF".toColorInt(), // Hint
                    keyboardBackground = backgroundImage
                )
                THEME_LIGHT -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    ContextCompat.getColor(context, R.color.gesture_trail_color_lxx_light),
                    ContextCompat.getColor(context, R.color.keyboard_background_lxx_light_border),
                    ContextCompat.getColor(context, R.color.key_background_normal_lxx_light_border),
                    ContextCompat.getColor(context, R.color.key_background_functional_lxx_light_border),
                    ContextCompat.getColor(context, R.color.key_background_normal_lxx_light_border),
                    ContextCompat.getColor(context, R.color.key_text_color_lxx_light),
                    ContextCompat.getColor(context, R.color.key_hint_letter_color_lxx_light),
                    keyboardBackground = backgroundImage
                )
                THEME_DARK -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    ContextCompat.getColor(context, R.color.gesture_trail_color_lxx_dark),
                    "#263238".toColorInt(),
                    "#364248".toColorInt(),
                    "#2d393f".toColorInt(),
                    "#364248".toColorInt(),
                    ContextCompat.getColor(context, R.color.key_text_color_lxx_dark),
                    ContextCompat.getColor(context, R.color.key_hint_letter_color_lxx_dark),
                    keyboardBackground = backgroundImage
                )
                THEME_HOLO_WHITE -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    Color.WHITE,
                    "#282828".toColorInt(),
                    Color.WHITE, // drawable is transparent
                    "#444444".toColorInt(), // should be 222222, but the key drawable is already grey
                    Color.WHITE,
                    Color.WHITE,
                    "#282828".toColorInt(),
                    Color.WHITE,
                    "#80FFFFFF".toColorInt(),
                    keyboardBackground = backgroundImage,
                    // The Holo drawable adds a light gradient over the dark keyboard.
                    flickLabels = flick("#FFFFFF", "#C4C4C4")
                )
                THEME_DARKER -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    ContextCompat.getColor(context, R.color.gesture_trail_color_lxx_dark),
                    ContextCompat.getColor(context, R.color.keyboard_background_lxx_dark_border),
                    ContextCompat.getColor(context, R.color.key_background_normal_lxx_dark_border),
                    ContextCompat.getColor(context, R.color.key_background_functional_lxx_dark_border),
                    ContextCompat.getColor(context, R.color.key_background_normal_lxx_dark_border),
                    ContextCompat.getColor(context, R.color.key_text_color_lxx_dark),
                    ContextCompat.getColor(context, R.color.key_hint_letter_color_lxx_dark),
                    keyboardBackground = backgroundImage
                )
                THEME_BLACK -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    ContextCompat.getColor(context, R.color.gesture_trail_color_lxx_dark),
                    ContextCompat.getColor(context, R.color.background_amoled_black),
                    ContextCompat.getColor(context, R.color.background_amoled_dark),
                    ContextCompat.getColor(context, R.color.background_amoled_dark),
                    ContextCompat.getColor(context, R.color.background_amoled_dark),
                    ContextCompat.getColor(context, R.color.key_text_color_lxx_dark),
                    ContextCompat.getColor(context, R.color.key_hint_letter_color_lxx_dark),
                    keyboardBackground = backgroundImage
                )
                THEME_BLUE_GRAY -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    Color.rgb(120, 144, 156),
                    Color.rgb(236, 239, 241),
                    Color.WHITE,
                    Color.rgb(207, 216, 220),
                    Color.WHITE,
                    Color.BLACK,
                    Color.BLACK,
                    keyboardBackground = backgroundImage,
                    flickLabels = flick("#004A78", "#656B6E",
                        pressed = if (themeStyle == STYLE_HOLO) flick("#96E7FF", "#BFC3C6") else null),
                )
                THEME_BROWN -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    Color.rgb(141, 110, 99),
                    Color.rgb(239, 235, 233),
                    Color.WHITE,
                    Color.rgb(215, 204, 200),
                    Color.WHITE,
                    Color.BLACK,
                    Color.BLACK,
                    keyboardBackground = backgroundImage,
                    flickLabels = flick("#7C2E0C", "#706764",
                        pressed = if (themeStyle == STYLE_HOLO) flick("#FFD5AA", "#C6C3C0") else null),
                )
                THEME_CHOCOLATE -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    Color.rgb(80, 128, 255),
                    Color.rgb(140, 112, 94),
                    Color.rgb(193, 163, 146),
                    Color.rgb(168, 127, 103),
                    Color.rgb(193, 163, 146),
                    Color.WHITE,
                    Color.WHITE,
                    keyboardBackground = backgroundImage,
                    flickLabels = flick("#CEDEFF", "#E7D9CF"),
                )
                THEME_CLOUDY -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    Color.rgb(255, 113, 129),
                    Color.rgb(81, 97, 113),
                    Color.rgb(117, 128, 142),
                    Color.rgb(99, 109, 121),
                    Color.rgb(117, 128, 142),
                    Color.WHITE,
                    Color.WHITE,
                    keyboardBackground = backgroundImage,
                    flickLabels = flick("#FFDBDE", "#C3CCD5"),
                )
                THEME_FOREST -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    Color.rgb(75, 110, 75),
                    Color.rgb(181, 125, 88),
                    Color.rgb(228, 212, 191),
                    Color.rgb(212, 186, 153),
                    Color.rgb(228, 212, 191),
                    Color.rgb(0, 50, 0),
                    Color.rgb(0, 50, 0),
                    Color.rgb(0, 50, 0),
                    Color.rgb(0, 80, 0),
                    keyboardBackground = backgroundImage
                )
                THEME_INDIGO -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    Color.rgb(92, 107, 192),
                    Color.rgb(232, 234, 246),
                    Color.WHITE,
                    Color.rgb(197, 202, 233),
                    Color.WHITE,
                    Color.BLACK,
                    Color.BLACK,
                    keyboardBackground = backgroundImage
                )
                THEME_MINT_AND_PINK -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    -290689, // accent
                    -1447458, // background
                    -530, // keyBg
                    -7088225, // functionalKeyBg
                    -530, // spacebarBg
                    Color.BLACK,
                    Color.BLACK,
                    keyboardBackground = backgroundImage
                )
                THEME_PINK -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    Color.rgb(236, 64, 122),
                    Color.rgb(252, 228, 236),
                    Color.WHITE,
                    Color.rgb(248, 187, 208),
                    Color.WHITE,
                    Color.BLACK,
                    Color.BLACK,
                    keyboardBackground = backgroundImage
                )
                THEME_SAND -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    Color.rgb(110, 155, 255),
                    Color.rgb(242, 232, 218),
                    Color.WHITE,
                    Color.rgb(234, 211, 185),
                    Color.WHITE,
                    Color.BLACK,
                    Color.BLACK,
                    keyboardBackground = backgroundImage
                )
                THEME_VIOLETTE -> DefaultColors(
                    themeStyle,
                    hasBorders,
                    Color.rgb(255, 96, 255),
                    Color.rgb(112, 112, 174),
                    Color.rgb(150, 150, 216),
                    Color.rgb(123, 123, 206),
                    Color.rgb(150, 150, 216),
                    Color.WHITE,
                    Color.WHITE,
                    keyboardBackground = backgroundImage,
                    flickLabels = flick("#FFD5FF", "#D4D4E6"),
                )
                else -> { // user-defined theme
                    val colorSettings = readUserColors(prefs, themeName)
                    val colors = readUserColorTheme(themeStyle, hasBorders, colorSettings, context, isNight, backgroundImage)
                    if (readUserMoreColors(prefs, themeName) == 2)
                        AllColors(readUserAllColors(prefs, themeName, colors), themeStyle, hasBorders, backgroundImage)
                    else {
                        colors
                    }
                }
            }
        }

        fun readUserColorTheme(themeStyle: String, hasBorders: Boolean, colorSettings: List<ColorSetting>, context: Context, isNight: Boolean, backgroundImage: Drawable?): Colors {
            return DefaultColors(
                themeStyle,
                hasBorders,
                determineUserColor(colorSettings, context, COLOR_ACCENT, isNight),
                determineUserColor(colorSettings, context, COLOR_BACKGROUND, isNight),
                determineUserColor(colorSettings, context, COLOR_KEYS, isNight),
                determineUserColor(colorSettings, context, COLOR_FUNCTIONAL_KEYS, isNight),
                determineUserColor(colorSettings, context, COLOR_SPACEBAR, isNight),
                determineUserColor(colorSettings, context, COLOR_TEXT, isNight),
                determineUserColor(colorSettings, context, COLOR_HINT_TEXT, isNight),
                determineUserColor(colorSettings, context, COLOR_SUGGESTION_TEXT, isNight),
                determineUserColor(colorSettings, context, COLOR_SPACEBAR_TEXT, isNight),
                determineUserColor(colorSettings, context, COLOR_GESTURE, isNight),
                backgroundImage,
                stripBackgroundOverride = colorSettings.firstOrNull { it.name == COLOR_STRIP_BACKGROUND && it.auto != true }?.color,
                toolbarKeyOverride = colorSettings.firstOrNull { it.name == COLOR_TOOLBAR_KEY && it.auto != true }?.color,
                userTheme = true,
            )
        }

        fun writeUserColors(prefs: SharedPreferences, themeName: String, colors: List<ColorSetting>) {
            val key = Settings.PREF_USER_COLORS_PREFIX + themeName
            val value = Json.encodeToString(colors.filter { it.color != null || it.auto == false })
            prefs.edit { putString(key, value) }
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        }

        fun readUserColors(prefs: SharedPreferences, themeName: String): List<ColorSetting> {
            val key = Settings.PREF_USER_COLORS_PREFIX + themeName
            val json = prefs.getString(key, Defaults.PREF_USER_COLORS) ?: Defaults.PREF_USER_COLORS
            return Json.decodeFromString(json)
        }

        fun writeUserMoreColors(prefs: SharedPreferences, themeName: String, value: Int) {
            val key = Settings.PREF_USER_MORE_COLORS_PREFIX + themeName
            prefs.edit { putInt(key, value) }
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        }

        fun readUserMoreColors(prefs: SharedPreferences, themeName: String): Int {
            val key = Settings.PREF_USER_MORE_COLORS_PREFIX + themeName
            return prefs.getInt(key, Defaults.PREF_USER_MORE_COLORS)
        }

        fun writeUserAllColors(prefs: SharedPreferences, themeName: String, colorMap: EnumMap<ColorType, Int>) {
            val key = Settings.PREF_USER_ALL_COLORS_PREFIX + themeName
            prefs.edit { putString(key, colorMap.map { "${it.key},${it.value}" }.joinToString(";")) }
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        }

        fun readUserAllColors(prefs: SharedPreferences, themeName: String, fallback: Colors?): EnumMap<ColorType, Int> {
            val key = Settings.PREF_USER_ALL_COLORS_PREFIX + themeName
            val colorsString = prefs.getString(key, Defaults.PREF_USER_ALL_COLORS) ?: Defaults.PREF_USER_ALL_COLORS
            val colorMap = EnumMap<ColorType, Int>(ColorType::class.java)
            colorsString.split(";").forEach {
                val ct = try {
                    ColorType.valueOf(it.substringBefore(",").uppercase())
                } catch (_: IllegalArgumentException) {
                    return@forEach
                }
                val i = it.substringAfter(",").toIntOrNull() ?: return@forEach
                colorMap[ct] = i
            }
            if (fallback != null && colorMap.size < ColorType.entries.size) {
                ColorType.entries.forEach {
                    if (it in colorMap) return@forEach
                    // Resolve these against the final key colors, including imported overrides.
                    if (it == ColorType.PRESSED_KEY_BACKGROUND || it == ColorType.PRESSED_FUNCTIONAL_KEY_BACKGROUND ||
                        it == ColorType.SWIPE_KEY_LETTERS_AND_DIGITS || it == ColorType.SWIPE_KEY_SYMBOLS) return@forEach
                    colorMap[it] = fallback.get(it)
                }
            }
            return colorMap
        }

        /** Colors of [themeName] for the small preview in the theme list, without reading the background image */
        fun getThemeColorsForPreview(themeName: String, context: Context, isNight: Boolean): Colors {
            val prefs = context.prefs()
            // without day/night switching, dynamic colors follow the system and not [isNight]
            val night = if (themeName in listOf(THEME_DYNAMIC, THEME_DYNAMIC_VIVID, THEME_DYNAMIC_SUBTLE)
                && !prefs.getBoolean(Settings.PREF_THEME_DAY_NIGHT, Defaults.PREF_THEME_DAY_NIGHT)
            ) ResourceUtils.isNight(context.resources) else isNight
            val style = prefs.getString(Settings.PREF_THEME_STYLE, Defaults.PREF_THEME_STYLE)!!
            return getThemeColors(themeName, style, Settings.getDayNightContext(context, night), prefs, isNight, false)
        }

        /** Starts the user theme [to] with the colors of [from], so it is adjusted instead of built from scratch */
        fun copyTheme(from: String, to: String, context: Context, isNight: Boolean) {
            val prefs = context.prefs()
            if (from in getExistingThemeNames(prefs)) {
                writeUserColors(prefs, to, readUserColors(prefs, from))
                writeUserAllColors(prefs, to, readUserAllColors(prefs, from, null))
                writeUserMoreColors(prefs, to, readUserMoreColors(prefs, from))
                return
            }
            val colors = getThemeColorsForPreview(from, context, isNight)
            writeUserColors(prefs, to, listOf(
                COLOR_BACKGROUND to ColorType.MAIN_BACKGROUND,
                COLOR_KEYS to ColorType.KEY_BACKGROUND,
                COLOR_FUNCTIONAL_KEYS to ColorType.FUNCTIONAL_KEY_BACKGROUND,
                COLOR_SPACEBAR to ColorType.SPACE_BAR_BACKGROUND,
                COLOR_TEXT to ColorType.KEY_TEXT,
                COLOR_HINT_TEXT to ColorType.KEY_HINT_TEXT,
                COLOR_ACCENT to ColorType.ACTION_KEY_BACKGROUND,
            ).map { (name, type) -> ColorSetting(name, false, colors.get(type)) })
            writeUserMoreColors(prefs, to, Defaults.PREF_USER_MORE_COLORS)
        }

        fun getUnusedThemeName(initialName: String, prefs: SharedPreferences): String {
            val existingNames = getExistingThemeNames(prefs) + BUILT_IN_THEMES
            if (initialName !in existingNames) return initialName
            var i = 1
            while ("$initialName$i" in existingNames)
                i++
            return "$initialName$i"
        }

        private fun getExistingThemeNames(prefs: SharedPreferences) =
            prefs.all.keys.mapNotNull {
                when {
                    it.startsWith(Settings.PREF_USER_COLORS_PREFIX) -> it.substringAfter(Settings.PREF_USER_COLORS_PREFIX)
                    it.startsWith(Settings.PREF_USER_ALL_COLORS_PREFIX) -> it.substringAfter(Settings.PREF_USER_ALL_COLORS_PREFIX)
                    it.startsWith(Settings.PREF_USER_MORE_COLORS_PREFIX) -> it.substringAfter(Settings.PREF_USER_MORE_COLORS_PREFIX)
                    else -> null
                }
            }.toSortedSet()

        // returns false if not renamed due to invalid name or collision
        fun renameUserColors(from: String, to: String, prefs: SharedPreferences): Boolean {
            if (to.isBlank()) return false // don't want that
            if (to == from) return true // nothing to do
            val existingNames = getExistingThemeNames(prefs)
            if (to in existingNames || to in BUILT_IN_THEMES) return false
            // all good, now rename
            prefs.edit {
                if (prefs.contains(Settings.PREF_USER_COLORS_PREFIX + from)) {
                    putString(Settings.PREF_USER_COLORS_PREFIX + to, prefs.getString(Settings.PREF_USER_COLORS_PREFIX + from, ""))
                    remove(Settings.PREF_USER_COLORS_PREFIX + from)
                }
                if (prefs.contains(Settings.PREF_USER_ALL_COLORS_PREFIX + from)) {
                    putString(Settings.PREF_USER_ALL_COLORS_PREFIX + to, prefs.getString(Settings.PREF_USER_ALL_COLORS_PREFIX + from, ""))
                    remove(Settings.PREF_USER_ALL_COLORS_PREFIX + from)
                }
                if (prefs.contains(Settings.PREF_USER_MORE_COLORS_PREFIX + from)) {
                    putInt(Settings.PREF_USER_MORE_COLORS_PREFIX + to, prefs.getInt(Settings.PREF_USER_MORE_COLORS_PREFIX + from, 0))
                    remove(Settings.PREF_USER_MORE_COLORS_PREFIX + from)
                }
                if (prefs.getString(Settings.PREF_THEME_COLORS, Defaults.PREF_THEME_COLORS) == from)
                    putString(Settings.PREF_THEME_COLORS, to)
                if (prefs.getString(Settings.PREF_THEME_COLORS_NIGHT, Defaults.PREF_THEME_COLORS_NIGHT) == from)
                    putString(Settings.PREF_THEME_COLORS_NIGHT, to)
            }
            return true
        }

        fun determineUserColor(colors: List<ColorSetting>, context: Context, colorName: String, isNight: Boolean): Int {
            val c = colors.firstOrNull { it.name == colorName }
            val color = c?.color
            val auto = c?.auto ?: true
            return if (auto || color == null)
                determineAutoColor(colors, colorName, isNight, context)
            else color
        }

        private fun determineAutoColor(colors: List<ColorSetting>, colorName: String, isNight: Boolean, context: Context): Int {
            when (colorName) {
                COLOR_ACCENT -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                        // try determining accent color on Android 10 & 11, accent is not available in resources
                        val wrapper: Context = ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault)
                        val value = TypedValue()
                        if (wrapper.theme.resolveAttribute(android.R.attr.colorAccent, value, true)) return value.data
                    }
                    return ContextCompat.getColor(Settings.getDayNightContext(context, isNight), R.color.accent)
                }
                COLOR_GESTURE -> return determineUserColor(colors, context, COLOR_ACCENT, isNight)
                COLOR_SUGGESTION_TEXT ->
                    return determineUserColor(colors, context, COLOR_TEXT, isNight)
                COLOR_TEXT -> {
                    // base it on background color, and not key, because it's also used for suggestions
                    val background = determineUserColor(colors, context, COLOR_BACKGROUND, isNight)
                    return if (isBrightColor(background)) {
                        // but if key borders are enabled, we still want reasonable contrast
                        if (!context.prefs().getBoolean(Settings.PREF_THEME_KEY_BORDERS, Defaults.PREF_THEME_KEY_BORDERS)
                            || isGoodContrast(Color.BLACK, determineUserColor(colors, context, COLOR_KEYS, isNight))
                        ) Color.BLACK
                        else Color.GRAY
                    } else Color.WHITE
                }
                COLOR_HINT_TEXT -> {
                    return if (isBrightColor(determineUserColor(colors, context, COLOR_KEYS, isNight))) Color.DKGRAY
                    else determineUserColor(colors, context, COLOR_TEXT, isNight)
                }
                COLOR_KEYS ->
                    return brightenOrDarken(determineUserColor(colors, context, COLOR_BACKGROUND, isNight), isNight)
                COLOR_SPACEBAR -> {
                    val keyColor = determineUserColor(colors, context, COLOR_KEYS, isNight)
                    if (!context.prefs().getBoolean(Settings.PREF_THEME_KEY_BORDERS, Defaults.PREF_THEME_KEY_BORDERS)) {
                        val background = determineUserColor(colors, context, COLOR_BACKGROUND, isNight)
                        return androidx.core.graphics.ColorUtils.blendARGB(background, keyColor, 0.45f)
                    }
                    return keyColor
                }
                COLOR_SPACEBAR_TEXT -> {
                    val spacebar = determineUserColor(colors, context, COLOR_SPACEBAR, isNight)
                    val hintText = determineUserColor(colors, context, COLOR_HINT_TEXT, isNight)
                    if (isGoodContrast(hintText, spacebar)) return hintText and -0x7f000001 // add some transparency
                    val text = determineUserColor(colors, context, COLOR_TEXT, isNight)
                    if (isGoodContrast(text, spacebar)) return text and -0x7f000001
                    return if (isBrightColor(spacebar)) Color.BLACK and -0x7f000001
                    else Color.WHITE and -0x7f000001
                }
                COLOR_BACKGROUND -> return ContextCompat.getColor(
                    Settings.getDayNightContext(context, isNight),
                    R.color.keyboard_background
                )
                COLOR_STRIP_BACKGROUND -> return determineUserColor(colors, context, COLOR_BACKGROUND, isNight)
                COLOR_TOOLBAR_KEY -> return determineUserColor(colors, context, COLOR_SUGGESTION_TEXT, isNight)
                COLOR_FUNCTIONAL_KEYS -> {
                    val keyColor = determineUserColor(colors, context, COLOR_KEYS, isNight)
                    val background = determineUserColor(colors, context, COLOR_BACKGROUND, isNight)
                    return androidx.core.graphics.ColorUtils.blendARGB(background, keyColor, 0.5f)
                }
                else -> return ContextCompat.getColor(Settings.getDayNightContext(context, isNight), R.color.keyboard_background)
            }
        }
    }
}

@Serializable
data class ColorSetting(val name: String, val auto: Boolean?, val color: Int?) {
    var displayName = name
}
