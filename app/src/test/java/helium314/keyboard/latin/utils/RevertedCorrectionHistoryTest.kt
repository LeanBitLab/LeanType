// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.App
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RevertedCorrectionHistoryTest {

    @Before
    fun setUp() {
        RevertedCorrectionHistory.clear()
    }

    @After
    fun tearDown() {
        RevertedCorrectionHistory.clear()
    }

    @Test
    fun testRecordAndCheckRecentlyReverted() {
        assertFalse(RevertedCorrectionHistory.isRecentlyReverted("thier", "their"))

        RevertedCorrectionHistory.record("thier", "their")
        assertTrue(RevertedCorrectionHistory.isRecentlyReverted("thier", "their"))
        // Case insensitive matching
        assertTrue(RevertedCorrectionHistory.isRecentlyReverted("Thier", "Their"))

        // Different candidate or typed word
        assertFalse(RevertedCorrectionHistory.isRecentlyReverted("thier", "there"))
        assertFalse(RevertedCorrectionHistory.isRecentlyReverted("other", "their"))
    }

    @Test
    fun testRemove() {
        RevertedCorrectionHistory.record("thier", "their")
        assertTrue(RevertedCorrectionHistory.isRecentlyReverted("thier", "their"))

        RevertedCorrectionHistory.remove("Thier", "Their")
        assertFalse(RevertedCorrectionHistory.isRecentlyReverted("thier", "their"))
    }

    @Test
    fun testKeepsSeveralCandidatesPerTypedWord() {
        RevertedCorrectionHistory.record("thier", "their")
        RevertedCorrectionHistory.record("thier", "there")
        assertTrue(RevertedCorrectionHistory.isRecentlyReverted("thier", "their"))
        assertTrue(RevertedCorrectionHistory.isRecentlyReverted("thier", "there"))

        // picking the typed word or an unrelated one keeps the rejections
        RevertedCorrectionHistory.remove("thier", "thier")
        RevertedCorrectionHistory.remove("thier", "tier")
        assertTrue(RevertedCorrectionHistory.isRecentlyReverted("thier", "their"))

        RevertedCorrectionHistory.remove("thier", "their")
        assertFalse(RevertedCorrectionHistory.isRecentlyReverted("thier", "their"))
        assertTrue(RevertedCorrectionHistory.isRecentlyReverted("thier", "there"))
    }

    @Test
    fun testClear() {
        RevertedCorrectionHistory.record("wrod1", "word1")
        RevertedCorrectionHistory.record("wrod2", "word2")
        assertTrue(RevertedCorrectionHistory.isRecentlyReverted("wrod1", "word1"))
        assertTrue(RevertedCorrectionHistory.isRecentlyReverted("wrod2", "word2"))

        RevertedCorrectionHistory.clear()
        assertFalse(RevertedCorrectionHistory.isRecentlyReverted("wrod1", "word1"))
        assertFalse(RevertedCorrectionHistory.isRecentlyReverted("wrod2", "word2"))
    }

    // #1074: the swap of two short words that differ by an accent stays rejected after leaving the text field
    @Test
    fun testRevertedAccentSwapIsRemembered() {
        val context = ApplicationProvider.getApplicationContext<App>()
        RevertedCorrectionHistory.init(context)
        RevertedCorrectionHistory.record("E", "È")
        RevertedCorrectionHistory.record("si", "sì", remember = false) // incognito
        RevertedCorrectionHistory.record("citta", "città") // longer
        RevertedCorrectionHistory.record("ab", "an") // not only an accent
        RevertedCorrectionHistory.clear() // leaving the field

        assertTrue(RevertedCorrectionHistory.isRecentlyReverted("e", "è"))
        assertFalse(RevertedCorrectionHistory.isRecentlyReverted("è", "e"))
        assertFalse(RevertedCorrectionHistory.isRecentlyReverted("si", "sì"))
        assertFalse(RevertedCorrectionHistory.isRecentlyReverted("citta", "città"))
        assertFalse(RevertedCorrectionHistory.isRecentlyReverted("ab", "an"))

        RevertedCorrectionHistory.forgetAccentSwaps(context) // clearing learned words
        assertFalse(RevertedCorrectionHistory.isRecentlyReverted("e", "è"))
    }

    @Test fun choosingLiteralSuppressesOnlyThatCandidateWhenLearningIsAllowed() {
        RevertedCorrectionHistory.onManualPick("pou", "pou", null)
        assertFalse(RevertedCorrectionHistory.isRecentlyReverted("pou", "you"))
        RevertedCorrectionHistory.onManualPick("pou", "pou", "you")
        assertTrue(RevertedCorrectionHistory.isRecentlyReverted("Pou", "You"))
        assertFalse(RevertedCorrectionHistory.isRecentlyReverted("pou", "pop"))
        RevertedCorrectionHistory.onManualPick("pou", "you", null)
        assertFalse(RevertedCorrectionHistory.isRecentlyReverted("pou", "you"))
        RevertedCorrectionHistory.onManualPick("pou", "pou", "you")
        RevertedCorrectionHistory.clear()
        assertFalse(RevertedCorrectionHistory.isRecentlyReverted("pou", "you"))
    }
}
