// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.updates

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppUpdatesManagerTest {
    @Test fun `newer version is found with and without tag prefixes`() {
        assertTrue(AppUpdatesManager.isNewerVersion("1.0.0", "v1.0.1"))
        assertTrue(AppUpdatesManager.isNewerVersion("1.0.0", "plugin-v1.1.0")) // swipe plugin tags
        assertFalse(AppUpdatesManager.isNewerVersion("1.0.0", "plugin-v1.0.0"))
        assertFalse(AppUpdatesManager.isNewerVersion("1.2.0", "plugin-v1.1.9"))
        assertFalse(AppUpdatesManager.isNewerVersion("4.4.2-beta4", "v4.4.2"))
    }
}
