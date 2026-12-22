// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SponsorDialogTimingTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L

    @Test fun firstShowWaitsForTheSecondOpen() {
        assertFalse(isSponsorDialogDue(0L, 1, now))
        assertTrue(isSponsorDialogDue(0L, 2, now))
    }

    @Test fun repeatsAfterSixDays() {
        assertFalse(isSponsorDialogDue(now - 6 * day + 1, 50, now))
        assertTrue(isSponsorDialogDue(now - 6 * day, 50, now))
    }

    @Test fun openingASupportPagePausesItFor90Days() {
        val lastShown = lastShownAfterSupport(now)
        assertFalse(isSponsorDialogDue(lastShown, 50, now + 7 * day))
        assertFalse(isSponsorDialogDue(lastShown, 50, now + 90 * day - 1))
        assertTrue(isSponsorDialogDue(lastShown, 50, now + 90 * day))
    }
}
