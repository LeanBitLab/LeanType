// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoicePromptTest {
    @Test fun nothingGivesNoPrompt() {
        assertNull(transcriptionPrompt(null, null))
        assertNull(transcriptionPrompt("  ", ""))
    }

    @Test fun onlyHintsKeepsTheOldPrompt() = assertEquals("LeanType Poco", transcriptionPrompt(" LeanType Poco ", null))

    @Test fun previousTextFollowsTheHints() =
        assertEquals("LeanType and then we went", transcriptionPrompt("LeanType", " and then we went "))

    @Test fun previousTextAlone() = assertEquals("and then we went", transcriptionPrompt("", "and then we went"))
}
