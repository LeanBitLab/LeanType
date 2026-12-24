// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import helium314.keyboard.latin.voice.VoiceInputManager.Companion.needsSpaceBefore
import helium314.keyboard.latin.voice.VoiceInputManager.Companion.whisperLanguageCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VoiceTextBeforeCursorTest {
    @Test fun dictationDoesNotStickToTheTextBefore() {
        for (before in listOf("on", "n.", "5", "?", "ते", "؟", "한")) assertTrue(needsSpaceBefore(before, "Hello"), before)
    }

    @Test fun noSpaceWhereNoneBelongs() {
        assertFalse(needsSpaceBefore(null, "Hello"))
        for (before in listOf("", " ", "\n", "\u00a0", "(", "@", "/", "#", "-", "\"")) assertFalse(needsSpaceBefore(before, "Hello"), before)
        assertFalse(needsSpaceBefore("on", ", and"))
        assertFalse(needsSpaceBefore("on", ""))
    }

    @Test fun noSpaceInScriptsWithoutSpaces() {
        assertFalse(needsSpaceBefore("你", "好"))
        assertFalse(needsSpaceBefore("す", "か"))
        assertFalse(needsSpaceBefore("ー", "カ"))
        assertFalse(needsSpaceBefore("ก", "ข"))
        assertTrue(needsSpaceBefore("안", "녕"))
    }

    @Test fun languageCodesForWhisper() {
        assertEquals("en", whisperLanguageCode("en-US"))
        assertEquals("no", whisperLanguageCode("nb-NO"))
        assertEquals("nn", whisperLanguageCode("nn"))
        assertEquals("zh", whisperLanguageCode("zh-TW"))
        assertNull(whisperLanguageCode("zz"))
    }
}
