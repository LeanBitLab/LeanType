// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.content.res.Configuration
import android.view.inputmethod.EditorInfo
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ScriptUtils
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class SettingsOrientationTest {
    @Test
    fun orientationComesFromThePassedContext() {
        // the application context can lag behind the keyboard's context while the screen rotates
        val app = ApplicationProvider.getApplicationContext<Context>()
        for (orientation in listOf(Configuration.ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_PORTRAIT)) {
            val config = Configuration(app.resources.configuration)
            config.orientation = orientation
            val keyboardContext = app.createConfigurationContext(config)
            Settings.init(app)
            Settings.getInstance().loadSettings(keyboardContext, Locale.US,
                InputAttributes(EditorInfo(), false, app.packageName), ScriptUtils.SCRIPT_LATIN)
            assertEquals(orientation, Settings.getValues().mDisplayOrientation)
        }
    }
}
