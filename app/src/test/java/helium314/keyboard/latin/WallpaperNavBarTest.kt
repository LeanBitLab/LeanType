// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class WallpaperNavBarTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs get() = context.prefs()
    private fun colored() = prefs.getBoolean(Settings.PREF_NAVBAR_COLOR, true)
    private fun reset(colored: Boolean) = prefs.edit { clear(); putBoolean(Settings.PREF_NAVBAR_COLOR, colored) }

    @Test @Config(sdk = [35]) fun `setting a wallpaper switches the color off until it is removed`() {
        reset(true)
        Settings.adjustNavBarColorForWallpaper(context, true)
        assertEquals(false, colored())
        Settings.adjustNavBarColorForWallpaper(context, true) // a second wallpaper keeps the restore
        Settings.adjustNavBarColorForWallpaper(context, false)
        assertEquals(true, colored())
    }

    @Test @Config(sdk = [35]) fun `a color that was already off stays off`() {
        reset(false)
        Settings.adjustNavBarColorForWallpaper(context, true)
        Settings.adjustNavBarColorForWallpaper(context, false)
        assertEquals(false, colored())
    }

    @Test @Config(sdk = [35]) fun `color is not restored while the system wallpaper is still used`() {
        reset(true)
        Settings.adjustNavBarColorForWallpaper(context, true)
        prefs.edit { putBoolean(Settings.PREF_USE_SYSTEM_WALLPAPER, true) }
        Settings.adjustNavBarColorForWallpaper(context, false)
        assertEquals(false, colored())
    }

    @Test @Config(sdk = [34]) fun `nothing changes before Android 15`() {
        reset(true)
        Settings.adjustNavBarColorForWallpaper(context, true)
        assertEquals(true, colored())
    }
}
