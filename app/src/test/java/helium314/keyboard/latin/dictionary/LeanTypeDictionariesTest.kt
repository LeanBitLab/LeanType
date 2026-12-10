// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.dictionary

import helium314.keyboard.settings.preferences.backupFilePatterns
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LeanTypeDictionariesTest {
    private fun entry(locale: String, version: Int, status: String = "ready") =
        """{"locale":"$locale","version":$version,"status":"$status","files":{
           "lite":{"url":"u/l","sha256":"a","bytes":1},"full":{"url":"u/f","sha256":"b","bytes":2}}}"""
    private val manifest = """{"languages":{"en":${entry("en-US", 3)},"he":${entry("he", 1, "beta")}}}"""

    @Test fun findsTheLanguageOfAnyRegion() {
        assertEquals(null, LeanTypeDictionaries.find(manifest, Locale.forLanguageTag("en-GB")))
        assertEquals(3, LeanTypeDictionaries.find(manifest, Locale.forLanguageTag("en"))!!.version)
        assertEquals("u/f", LeanTypeDictionaries.find(manifest, Locale.forLanguageTag("en-US"))!!.full.url)
        assertEquals(true, LeanTypeDictionaries.find(manifest, Locale("iw", "IL"))!!.isBeta)
        assertEquals(null, LeanTypeDictionaries.find(manifest, Locale.forLanguageTag("fr")))
    }

    @Test fun takesTheDictionaryOfTheRegion() {
        val english = """{"languages":{"en":${entry("en-US", 3)},"en_GB":${entry("en-GB", 4)}}}"""
        assertEquals(4, LeanTypeDictionaries.find(english, Locale.forLanguageTag("en-GB"))!!.version)
        assertEquals(null, LeanTypeDictionaries.find(english, Locale.forLanguageTag("en-IN")))
    }

    @Test fun backupKeepsTheNextWordFiles() {
        fun backedUp(path: String) = backupFilePatterns.any { path.matches(it) }
        assertEquals(true, backedUp("dicts/en-US/${MainDictChoice.LEANTYPE}"))
        assertEquals(true, backedUp("dicts/en-US/ngram.dict/ngram.dict.header"))
        assertEquals(true, backedUp("dicts/en-US/ngram.dict/ngram.dict.body"))
        assertEquals(false, backedUp("dicts/en-US/main.dict.download"))
    }
}
