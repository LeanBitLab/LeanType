// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.dictionary.Dictionary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import java.util.Locale

class LearnedWordsTest {
    private fun learn(word: String, autoCapitalized: Boolean, vararg known: String) =
        unknownWordToLearn(word, autoCapitalized, Locale.GERMAN) { it in known }

    @Test fun `a capitalized form of a known word is not learned`() {
        assertNull(learn("Sie", false, "sie"))
        assertNull(learn("Sie", true, "sie"))
        assertNull(learn("Berlin", false, "Berlin"))
        assertNull(learn("Berlin", true, "Berlin"))
    }

    @Test fun `unknown words are learned`() {
        assertEquals("Xaver", learn("Xaver", false, "sie"))
        assertEquals("xaver", learn("Xaver", true, "sie"))
        assertEquals("SIE", learn("SIE", false, "sie")) // only the first letter is changed
    }

    private fun top(words: Map<String, Int>, count: Int, accepted: (String) -> Boolean = { true }): List<String> {
        val dictionary = mock(Dictionary::class.java, CALLS_REAL_METHODS)
        doReturn(words).`when`(dictionary).getAllWordsWithFrequency()
        return mostFrequentWords(dictionary, count, accepted)
    }

    @Test fun `most frequent words are the same as when sorting all of them`() {
        val words = (1..500).associate { "word$it" to (it * 7919) % 1009 } // all different
        val accepted = { word: String -> !word.endsWith("3") }
        val expected = words.entries.filter { accepted(it.key) }.sortedByDescending { it.value }.map { it.key }
        for (count in listOf(1, 5)) assertEquals(expected.take(count), top(words, count, accepted))
    }

    @Test fun `few, short and rejected words`() {
        assertEquals(emptyList<String>(), top(emptyMap(), 5))
        assertEquals(listOf("bb", "cc"), top(mapOf("a" to 9, "cc" to 1, "bb" to 2), 5))
        assertEquals(listOf("cc"), top(mapOf("bb" to 9, "cc" to 1), 1) { it != "bb" })
    }
}
