// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import helium314.keyboard.ShadowInputMethodManager2
import helium314.keyboard.ShadowLocaleManagerCompat
import helium314.keyboard.ShadowProximityInfo
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.RichInputMethodSubtype
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.LayoutType
import helium314.keyboard.latin.utils.LayoutType.Companion.toExtraValue
import helium314.keyboard.latin.utils.SubtypeUtilsAdditional
import helium314.keyboard.latin.utils.prefs
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [
    ShadowInputMethodManager2::class,
    ShadowLocaleManagerCompat::class,
    ShadowProximityInfo::class,
])
class SplitSpaceTest {
    private lateinit var ime: LatinIME
    private lateinit var subtype: RichInputMethodSubtype
    private val width = 2000

    @Before
    fun setUp() {
        ime = Robolectric.setupService(LatinIME::class.java)
        val layouts = LayoutType.getLayoutMap(null).apply { put(LayoutType.MAIN, "qwerty") }
        subtype = RichInputMethodSubtype.get(SubtypeUtilsAdditional.createAdditionalSubtype(
            Locale.US, "${Constants.Subtype.ExtraValue.KEYBOARD_LAYOUT_SET}=${layouts.toExtraValue()}", true, true
        ))
        RichInputMethodManager.forceSubtype(subtype.rawSubtype)
    }

    @After
    fun tearDown() {
        if (::ime.isInitialized) ime.onDestroy()
        RichInputMethodManager::class.java.getDeclaredField("forcedSubtypeForTesting")
            .apply { isAccessible = true }.set(null, null)
        KeyboardLayoutSet.clearKeyboardCache()
    }

    private fun spaceKeys(keepWhole: Boolean) = keys(keepWhole).filter { it.code == Constants.CODE_SPACE }

    private fun keys(keepWhole: Boolean): List<Key> {
        ime.prefs().edit()
            .putBoolean(Settings.PREF_ENABLE_SPLIT_KEYBOARD, true)
            .putBoolean(Settings.PREF_SPLIT_KEEP_SPACE_WHOLE, keepWhole)
            .commit()
        Settings.getInstance().loadSettings(ime)
        KeyboardLayoutSet.clearKeyboardCache()
        val keyboard = KeyboardLayoutSet.Builder(ime, EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
            .setKeyboardGeometry(width, 800)
            .setSubtype(subtype)
            .setSplitLayoutEnabled(true)
            .build()
            .getKeyboard(KeyboardId.ELEMENT_ALPHABET)
        assertTrue(keyboard.mId.mIsSplitLayout)
        return keyboard.sortedKeys
    }

    @Test fun splitModeSplitsSpaceByDefault() {
        val spaces = spaceKeys(keepWhole = false)
        assertEquals(2, spaces.size)
        assertTrue(spaces.all { it.x + it.width <= width / 2 || it.x >= width / 2 })
    }

    @Test fun keepSpaceWholeSpansTheGap() {
        val spaces = spaceKeys(keepWhole = true)
        assertEquals(1, spaces.size)
        val space = spaces.single()
        assertTrue(space.x < width / 2 && space.x + space.width > width / 2)
    }

    @Test fun keepSpaceWholeLeavesOtherKeysAlone() {
        fun others(keepWhole: Boolean) = keys(keepWhole).filter { it.code != Constants.CODE_SPACE && !it.isSpacer }
            .map { "${it.code}: ${it.x} ${it.width}" }
        assertEquals(others(false), others(true))
    }
}
