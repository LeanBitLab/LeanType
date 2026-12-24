// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import com.leanbitlab.leantype.voice.ModelState
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceImportResultTest {
    private fun state(state: Int, imports: Int? = null) =
        ModelState("whisper", state, if (imports == null) "Model loaded" else "Model loaded, imports=$imports")

    private fun check(expected: Boolean?, before: ModelState?, now: ModelState?) =
        assertEquals("$before -> $now", expected, VoicePluginManager.importResult(before, now))

    @Test
    fun aCountTellsTheResultFromTheOldState() {
        for (old in listOf(ModelState.STATE_READY, ModelState.STATE_ERROR, ModelState.STATE_MISSING)) {
            val before = state(old, 1)
            check(null, before, before)
            check(null, before, state(ModelState.STATE_LOADING, 2))
            check(true, before, state(ModelState.STATE_READY, 2))
            check(false, before, state(ModelState.STATE_ERROR, 2))
            check(false, before, state(ModelState.STATE_MISSING, 2))
        }
    }

    @Test
    fun anOldPluginHasNoCount() {
        val missing = state(ModelState.STATE_MISSING)
        val error = state(ModelState.STATE_ERROR)
        val ready = state(ModelState.STATE_READY)
        check(null, missing, missing)
        check(true, missing, ready)
        check(false, missing, error)
        check(null, error, error)
        check(true, error, ready)
        check(null, ready, null)
    }
}
