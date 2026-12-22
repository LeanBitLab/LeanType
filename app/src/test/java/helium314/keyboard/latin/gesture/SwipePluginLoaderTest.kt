// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.gesture

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class SwipePluginLoaderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val installed = File(context.filesDir, "swipe_plugin.apk")

    @Test fun `a file that is not a plugin is refused and the earlier plugin stays`() {
        val before = "earlier plugin".toByteArray()
        installed.writeBytes(before)
        installed.setReadOnly()
        val junk = File(context.filesDir, "junk.apk").apply { writeText("not an apk") }

        assertFalse(SwipePluginLoader.install(context, junk))

        assertTrue(installed.exists())
        assertArrayEquals(before, installed.readBytes())
        SwipePluginLoader.remove(context)
        assertFalse(SwipePluginLoader.isInstalled(context))
    }

    @Test fun `a refused file leaves nothing installed when there was no plugin`() {
        SwipePluginLoader.remove(context)
        val junk = File(context.filesDir, "junk.apk").apply { writeText("not an apk") }

        assertFalse(SwipePluginLoader.install(context, junk))

        assertFalse(SwipePluginLoader.isInstalled(context))
    }

    @Test fun `a file that cannot be copied is refused and the earlier plugin stays`() {
        val before = byteArrayOf(1, 2, 3)
        installed.setWritable(true)
        installed.writeBytes(before)
        installed.setReadOnly()

        assertFalse(SwipePluginLoader.install(context, File(context.cacheDir, "missing.apk")))

        assertArrayEquals(before, installed.readBytes())
    }

}
