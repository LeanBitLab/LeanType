// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ClipboardImageTest {
    @Test fun `a second image with the same uri is not the first one`() = copyImages(compress = false)

    @Test fun `a second compressed image with the same uri is not the first one`() = copyImages(compress = true)

    private fun copyImages(compress: Boolean) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.prefs().edit(commit = true) { putBoolean(Settings.PREF_COMPRESS_SCREENSHOTS, compress) }
        Settings.init(context)
        val ime = Robolectric.buildService(LatinIME::class.java).create().get()
        val manager = ClipboardHistoryManager(ime)
        val method = ClipboardHistoryManager::class.java
            .getDeclaredMethod("cacheImage", Uri::class.java, Boolean::class.java).apply { isAccessible = true }
        val uri = Uri.parse("content://editor/current.png")
        var content = "first"
        shadowOf(ime.contentResolver).registerInputStreamSupplier(uri) { content.byteInputStream() }
        fun copy(uriReused: Boolean = true) = method.invoke(manager, uri, uriReused) as String?

        val first = copy()!!
        assertEquals(first, copy()) // the same image is stored once
        content = "second"
        val second = copy()!!
        assertNotEquals(first, second)
        if (!compress) {
            assertEquals("first", File(first).readText())
            assertEquals("second", File(second).readText())
        }
        assertEquals(compress, second.endsWith("_compressed.jpg"))
        content = ""
        assertNull(copy())

        content = "screenshot"
        val screenshot = copy(uriReused = false)
        content = "not read again"
        assertEquals(screenshot, copy(uriReused = false))
        assertEquals(3, File(ime.filesDir, "clipboard_images").list()!!.size) // no temporary files
    }
}
