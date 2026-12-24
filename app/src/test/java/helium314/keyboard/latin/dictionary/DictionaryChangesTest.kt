// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.dictionary

import android.content.Context
import android.provider.UserDictionary
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.DictionaryFacilitatorImpl
import helium314.keyboard.latin.gesture.SwipeDecoder
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A word that was deleted must not be suggested any more (#1243). */
@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.android.inputmethod.latin"]) // no native library here
class DictionaryChangesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private class Words(context: Context, val onLoad: Words.(Int) -> Unit) :
        ExpandableBinaryDictionary(context, "test", Locale.GERMAN, TYPE_USER, File(context.cacheDir, "test.dict")) {
        val loads = AtomicInteger()
        override fun loadInitialContentsLocked() = onLoad(loads.incrementAndGet())
        fun change() = setNeedsToRecreate()
    }

    private fun loadsAfter(changes: Int, onLoad: Words.(Int) -> Unit): Int {
        val words = Words(context, onLoad)
        words.reloadDictionaryIfRequired()
        words.awaitChanges()
        repeat(changes) {
            words.change()
            words.awaitChanges()
        }
        return words.loads.get()
    }

    @Test fun `each change is read once`() {
        assertEquals(1, loadsAfter(0) {})
        assertEquals(3, loadsAfter(2) {})
    }

    @Test fun `a change while reading is read too`() = assertEquals(2, loadsAfter(0) { if (it == 1) change() })

    @Test fun `a failed reload is tried again`() = assertEquals(3, loadsAfter(1) { if (it == 2) error("provider is gone") })

    private fun rebuildsSwipeWords(change: () -> Unit) {
        val generation = SwipeDecoder::class.java.getDeclaredField("generation").apply { isAccessible = true }
        val before = generation.getInt(SwipeDecoder)
        change()
        assertTrue(generation.getInt(SwipeDecoder) > before)
    }

    @Test fun `swiping forgets removed words`() {
        val facilitator = DictionaryFacilitatorImpl()
        rebuildsSwipeWords { facilitator.removeWord("Nicht") }
        rebuildsSwipeWords { facilitator.removeLearnedWord("Nicht", Locale.GERMAN) }
        rebuildsSwipeWords { facilitator.clearUserHistoryDictionary(context) }
        val personal = UserBinaryDictionary.getDictionary(context, Locale.GERMAN, File(context.cacheDir, "user.dict"), "")
        rebuildsSwipeWords { context.contentResolver.notifyChange(UserDictionary.Words.CONTENT_URI, null) }
        personal.close()
    }
}
