// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class VoiceFieldChangeTest {
    private fun field(id: Int, type: Int = InputType.TYPE_CLASS_TEXT) =
        EditorInfo().apply { packageName = "a.b"; fieldId = id; inputType = type }

    @Test fun dictationStaysInItsField() {
        val start = VoiceInputManager.editorKey(field(1))!!
        assertTrue(VoiceInputManager.mayDictateInto(start, field(1)))
        assertFalse(VoiceInputManager.mayDictateInto(start, field(2)))
        val password = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        assertFalse(VoiceInputManager.mayDictateInto(start, field(1, password)))
        assertFalse(VoiceInputManager.mayDictateInto(null, field(1, password)))
    }

    @Test fun dictationOnlyReplacesItsOwnText() {
        assertTrue(VoiceInputManager.endsWithDictated("hello wor", "hello wor"))
        assertTrue(VoiceInputManager.endsWithDictated("Hello\u00a0wor", "hello wor"))
        // the editor doesn't tell its text
        assertTrue(VoiceInputManager.endsWithDictated(null, "hello wor"))
        assertTrue(VoiceInputManager.endsWithDictated("", "hello wor"))
        // the cursor was moved into older text, or something was typed after the dictated text
        assertFalse(VoiceInputManager.endsWithDictated("Dear Anna", "hello wor"))
        assertFalse(VoiceInputManager.endsWithDictated("Hi", "hello wor"))
        assertFalse(VoiceInputManager.endsWithDictated("ello worx", "hello wor"))
    }
}
