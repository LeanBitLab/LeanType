// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.ai.AiResultChecks
import helium314.keyboard.latin.ai.AiResultChecks.isCutOff
import helium314.keyboard.latin.ai.AiResultChecks.stripTranslationPreamble
import kotlin.test.Test
import kotlin.test.assertEquals

class AiResultChecksTest {
    @Test fun `a proofread result missing most of the text is cut off`() {
        val input = "x".repeat(286)
        assertEquals(true, isCutOff("x".repeat(101), input, AiResultChecks.MIN_PROOFREAD_SHARE))
        assertEquals(false, isCutOff("x".repeat(270), input, AiResultChecks.MIN_PROOFREAD_SHARE))
        assertEquals(false, isCutOff("x".repeat(101), input, AiResultChecks.MIN_TRANSLATION_SHARE))
        assertEquals(false, isCutOff("ok", "okkkkkk", AiResultChecks.MIN_PROOFREAD_SHARE)) // short texts
    }

    @Test fun `only a preamble at the start with a colon is removed`() {
        assertEquals("Bonjour", stripTranslationPreamble("Translation: Bonjour"))
        assertEquals("Bonjour", stripTranslationPreamble("Sure! Here is the translation in French:\nBonjour"))
        assertEquals("Bonjour", stripTranslationPreamble("Output:\nBonjour"))
        for (text in listOf("Results are in: we won", "Hello\nResults are in", "Hello\nOutput: 5", "Surely you jest",
                "Translation is hard"))
            assertEquals(text, stripTranslationPreamble(text))
    }
}
