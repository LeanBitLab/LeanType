// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class BlockedWordsImportTest {
    private fun parse(line: String) = parseBlockedWordLine(line, Locale.GERMAN).let { it.first to it.second.toLanguageTag() }

    @Test fun wordWithLanguage() {
        assertEquals("word" to "en-US", parse("word,en-US"))
        assertEquals("word" to "en-US", parse("word,en_US"))
        assertEquals("word" to "hsb", parse("word\thsb"))
        assertEquals("word" to "zz", parse("word, zz"))
        assertEquals("word" to "en", parse("\"word\",\"en\""))
    }

    @Test fun wordWithoutLanguage() {
        assertEquals("word" to "de", parse("word"))
        assertEquals("word" to "de", parse("word,"))
        assertEquals("word" to "de", parse("\"word\""))
    }

    @Test fun commaInTheWord() {
        assertEquals("1,5" to "de", parse("1,5"))
        assertEquals("one,twelve" to "de", parse("one,twelve"))
        assertEquals("one, no" to "de", parse("\"one, no\""))
        assertEquals("1,5" to "en", parse("1,5,en"))
        assertEquals("a,b" to "en", parse("a,b\ten"))
        assertEquals("a,b" to "en", parse("\"a,b\",en"))
    }
}
