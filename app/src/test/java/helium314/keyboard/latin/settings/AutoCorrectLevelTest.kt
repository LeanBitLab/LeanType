// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.settings

import androidx.core.content.edit
import helium314.keyboard.latin.utils.prefs
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class AutoCorrectLevelTest {
    private val prefs = RuntimeEnvironment.getApplication().prefs()

    private fun level(threshold: Float, more: Boolean): Int {
        prefs.edit {
            remove(Settings.PREF_AUTO_CORRECT_AGGRESSIVENESS)
            putFloat(Settings.PREF_AUTO_CORRECT_THRESHOLD, threshold)
            putBoolean(Settings.PREF_MORE_AUTO_CORRECTION, more)
        }
        return Settings.readAutoCorrectAggressiveness(prefs)
    }

    @Test fun levelFollowsTheOtherSettings() {
        assertEquals(Settings.AUTO_CORRECT_LEVEL_MODEST, level(0.185f, false))
        assertEquals(Settings.AUTO_CORRECT_LEVEL_MODEST, level(0.185f, true)) // showed aggressive
        assertEquals(Settings.AUTO_CORRECT_LEVEL_BALANCED, level(0.067f, false))
        assertEquals(Settings.AUTO_CORRECT_LEVEL_AGGRESSIVE, level(0.067f, true))
        assertEquals(Settings.AUTO_CORRECT_LEVEL_VERY_AGGRESSIVE, level(-1f, true))
    }
}
