// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.dictionary

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MainDictChoiceTest {
    private val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("choice", 0)
    private val downloaded = File("en/main.dict")
    private val leantype = File("en/${MainDictChoice.LEANTYPE}")
    private val imported = File("en/${MainDictChoice.IMPORTED}")
    private val emoji = File("en/emoji_user.dict")

    @Test fun withoutAChoiceTheImportedFileWins() {
        assertEquals(imported, MainDictChoice.selected(arrayOf(emoji, downloaded, leantype, imported), prefs))
        assertEquals(leantype, MainDictChoice.selected(arrayOf(downloaded, leantype), prefs))
        assertEquals(null, MainDictChoice.selected(arrayOf(emoji), prefs))
    }

    @Test fun savedChoiceWinsAndFallsBackWhenItIsGone() {
        MainDictChoice.select(downloaded, prefs)
        assertEquals(downloaded, MainDictChoice.selected(arrayOf(imported, leantype, downloaded), prefs))
        assertEquals(imported, MainDictChoice.selected(arrayOf(imported, leantype), prefs))
    }
}
