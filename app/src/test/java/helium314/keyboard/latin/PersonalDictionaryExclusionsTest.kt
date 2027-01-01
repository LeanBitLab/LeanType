// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class PersonalDictionaryExclusionsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val rules = PersonalDictionaryExclusions

    @Test fun localExceptionsApplyAtWriteTimeAndCanBeReversed() {
        val saved = mutableListOf<String>()
        fun save(text: String, locale: Locale?) = rules.addIfAllowed(context, locale, text) { saved.add(text) }
        val pending = { save("Sample", Locale.US) }
        rules.exclude(context, Locale.US, listOf("sample", "word’s", "sample"))
        pending()
        save("WORD'S", Locale.US)
        save("else", Locale.US)
        save("Sample", Locale.UK)
        assertEquals(listOf("else", "Sample"), saved)
        assertEquals(setOf("sample", "word's"), rules.words(context, Locale.US))
        rules.allow(context, Locale.US, "SAMPLE")
        pending()
        assertEquals(listOf("else", "Sample", "Sample"), saved)
        assertEquals(setOf("word's"), rules.words(context, Locale.US))
    }

    @Test fun localAndGlobalRulesUseTheirOwnCasingAndKeepPreviousSnapshotsIntact() {
        val turkish = Locale.forLanguageTag("tr-TR")
        rules.exclude(context, turkish, listOf(" IŞIK "))
        val snapshot = rules.words(context, turkish)
        rules.exclude(context, turkish, listOf("İzmir"))
        rules.exclude(context, null, listOf("INPUT"))
        val saved = mutableListOf<String>()
        for (word in listOf("ışık", "izmir", "input", "işik"))
            rules.addIfAllowed(context, turkish, word) { saved.add(word) }
        assertEquals(listOf("işik"), saved)
        assertEquals(setOf("ışık"), snapshot)
    }

    @Test fun globalExceptionsCoverEveryLanguageWithoutErasingLocalChoices() {
        rules.exclude(context, null, listOf("global"))
        rules.exclude(context, Locale.US, listOf("global"))
        val saved = mutableListOf<Locale?>()
        fun attemptAll() {
            for (locale in listOf(null, Locale.US, Locale.FRANCE))
                rules.addIfAllowed(context, locale, "Global") { saved.add(locale) }
        }
        attemptAll()
        assertEquals(emptyList(), saved)
        rules.allow(context, null, "global")
        attemptAll()
        assertEquals(listOf(null, Locale.FRANCE), saved)
    }
}
