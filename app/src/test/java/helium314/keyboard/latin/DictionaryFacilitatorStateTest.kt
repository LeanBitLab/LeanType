// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.util.LruCache
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.common.Constants
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals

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

    @Test fun `closing ends the wait for the dictionaries`() {
        val latch = CountDownLatch(1)
        DictionaryFacilitatorImpl::class.java.getDeclaredField("mLatchForWaitingLoadingMainDictionaries")
            .apply { isAccessible = true }.set(facilitator, latch)
        facilitator.closeDictionaries()
        assertEquals(0, latch.count)
    }
}
