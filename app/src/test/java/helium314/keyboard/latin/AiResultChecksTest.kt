// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.ai.AiResultChecks
import helium314.keyboard.latin.ai.AiResultChecks.cutPromptTurns
import helium314.keyboard.latin.ai.AiResultChecks.cutReasoning
import helium314.keyboard.latin.ai.AiResultChecks.isCutOff
import helium314.keyboard.latin.ai.AiResultChecks.isFarTooLong
import helium314.keyboard.latin.ai.AiResultChecks.stripAddedQuotes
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

    @Test fun `a short translation into Chinese, Japanese or Korean is complete`() {
        for (result in listOf("我马上就到", "すぐ着くよ", "곧 도착해"))
            assertEquals(false, isCutOff(result, "I'll be there shortly", AiResultChecks.MIN_TRANSLATION_SHARE), result)
        // really cut off
        assertEquals(true, isCutOff("我", "I'll be there shortly", AiResultChecks.MIN_TRANSLATION_SHARE))
        assertEquals(true, isCutOff("我".repeat(9), "x".repeat(100), AiResultChecks.MIN_TRANSLATION_SHARE))
        assertEquals(true, isCutOff("I'll be", "我马上就到".repeat(5), AiResultChecks.MIN_TRANSLATION_SHARE))
        // a correction in Chinese is judged as before
        assertEquals(true, isCutOff("我".repeat(69), "我".repeat(100), AiResultChecks.MIN_PROOFREAD_SHARE))
        assertEquals(false, isCutOff("我".repeat(70), "我".repeat(100), AiResultChecks.MIN_PROOFREAD_SHARE))
    }

    @Test fun `a translation from Chinese may be much longer`() {
        assertEquals(false, isFarTooLong("x".repeat(400), "我".repeat(100)))
        assertEquals(true, isFarTooLong("x".repeat(700), "我".repeat(100)))
        assertEquals(false, isFarTooLong("x".repeat(220), "x".repeat(100)))
        assertEquals(true, isFarTooLong("x".repeat(221), "x".repeat(100)))
    }

    @Test fun `only a preamble at the start with a colon is removed`() {
        assertEquals("Bonjour", stripTranslationPreamble("Translation: Bonjour"))
        assertEquals("Bonjour", stripTranslationPreamble("Sure! Here is the translation in French:\nBonjour"))
        assertEquals("Bonjour", stripTranslationPreamble("Output:\nBonjour"))
        for (text in listOf("Results are in: we won", "Hello\nResults are in", "Hello\nOutput: 5", "Surely you jest",
                "Translation is hard"))
            assertEquals(text, stripTranslationPreamble(text))
    }

    @Test fun `a note added by the model is cut, one of the user is kept`() {
        assertEquals("Hello", cutReasoning("Hello\n\nNote: I fixed the spelling.", "Helo"))
        assertEquals("Hello", cutReasoning("Hello\nExplanation of changes: none", "Helo"))
        assertEquals("Hello", cutReasoning("Hello\nReasoning\nit was wrong", "Helo"))
        assertEquals("a\nNote: b", cutReasoning("a\nNote: b\n\nExplanation: fixed", "a\nnote: b"))
        for ((output, input) in listOf(
            "Buy milk\nNote: no sugar" to "Buy milc\nNote: no sugar",
            "Buy milk\nNote: no sugar" to "Milch kaufen\nHinweis: kein Zucker", // translated
            "Buy milk.\nNote: no sugar" to "Buy milc. Note: no sugar", // new line by the model
            "Note: x" to "Hinweis: x",
            "a\nExplanations are hard" to "a", // no section
            "```\na\nNote: b\n```" to "a\nHinweis: b",
        )) assertEquals(output, cutReasoning(output, input))
    }

    @Test fun `another prompt turn is cut, a chat of the user is kept`() {
        assertEquals("Hello", cutPromptTurns("Hello\nInput: Hi\nOutput: Hi", "Helo"))
        assertEquals("Bot: hi\nUser: hello", cutPromptTurns("Bot: hi\nUser: hello", "Bot: hi\nUser: helo"))
    }

    @Test fun `only quotes added by the model are removed`() {
        for ((output, input) in listOf("\"Hello\"" to "Helo", "'It's fine'" to "its fine", "\"5\" pipe\"" to "5\" pip"))
            assertEquals(output.substring(1, output.length - 1), stripAddedQuotes(output, input))
        assertEquals("He said \"hello\"", stripAddedQuotes("\"He said \"hello\"\"", "Er sagte „hallo“"))
        for ((output, input) in listOf(
            "\"Hello\"" to "\"Helo\"",
            "\"Hi\" and \"bye\"" to "\"Hi\" and \"by\"",
            "\"hi\" and \"bye\"" to "say \"hi\" and \"bye\"",
            "\"Hello\"" to "„Hallo“",
            "\"" to "x", "" to "x", "Hello" to "Helo",
        )) assertEquals(output, stripAddedQuotes(output, input))
    }

    @Test fun `thoughts are split from the answer`() {
        assertEquals("a\nNote: b" to "Hello", AiResultChecks.splitThoughts("<think>\na\nNote: b\n</think>\n\nHello"))
        assertEquals("only thoughts" to "", AiResultChecks.splitThoughts("<think>only thoughts"))
        assertEquals("a" to "", AiResultChecks.splitThoughts("<think>a</think>"))
        assertEquals("" to "Hello <think> there", AiResultChecks.splitThoughts("Hello <think> there"))
    }
}
