// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.text.InputType
import android.util.LruCache
import android.view.inputmethod.EditorInfo
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ScriptUtils
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class DictionaryFacilitatorStateTest {
    private val facilitator = DictionaryFacilitatorImpl()
    private val readCache = LruCache<String, Boolean>(5).also { facilitator.setValidSpellingWordReadCache(it) }
    private val writeCache = LruCache<String, Boolean>(5).also { facilitator.setValidSpellingWordWriteCache(it) }

    private fun cachedAfter(change: () -> Unit): Int {
        readCache.put("Teh", true)
        writeCache.put("teh", true)
        change()
        return readCache.size() + writeCache.size()
    }

    @Test fun `removed words are checked again`() {
        assertEquals(2, cachedAfter { })
        assertEquals(0, cachedAfter { facilitator.removeWord("teh") })
        assertEquals(0, cachedAfter { facilitator.removeLearnedWord("teh", Locale.ENGLISH) })
        assertEquals(0, cachedAfter { facilitator.reloadBlacklist() })
        assertEquals(0, cachedAfter { facilitator.clearUserHistoryDictionary(ApplicationProvider.getApplicationContext<Context>()) })
        assertEquals(0, cachedAfter { facilitator.unlearnFromUserHistory("teh", NgramContext.EMPTY_PREV_WORDS_INFO, 0, Constants.EVENT_REVERT) })
        assertEquals(2, cachedAfter { facilitator.unlearnFromUserHistory("teh", NgramContext.EMPTY_PREV_WORDS_INFO, 0, Constants.EVENT_BACKSPACE) })
    }

    @Test fun `forcing suggestions does not allow learning in restricted fields`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Settings.init(context)
        context.prefs().edit().putBoolean(Settings.PREF_ALWAYS_SHOW_SUGGESTIONS, true).apply()
        fun commit(variation: Int) {
            val editor = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT or variation }
            Settings.getInstance().loadSettings(context, Locale.US,
                InputAttributes(editor, false, context.packageName), ScriptUtils.SCRIPT_LATIN)
            facilitator.addToUserHistory("zorbax", false, NgramContext.EMPTY_PREV_WORDS_INFO, 1L, true)
        }
        for (field in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)) {
            commit(field)
            assertEquals(0, writeCache.size(), "field $field")
        }
        commit(InputType.TYPE_TEXT_VARIATION_NORMAL)
        assertTrue(writeCache.snapshot().containsKey("zorbax"))
    }

    @Test fun `closing ends the wait for the dictionaries`() {
        val latch = CountDownLatch(1)
        DictionaryFacilitatorImpl::class.java.getDeclaredField("mLatchForWaitingLoadingMainDictionaries")
            .apply { isAccessible = true }.set(facilitator, latch)
        facilitator.closeDictionaries()
        assertEquals(0, latch.count)
    }
}
