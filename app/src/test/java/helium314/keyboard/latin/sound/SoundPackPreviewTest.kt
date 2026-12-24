// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.sound

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class SoundPackPreviewTest {
    @Test fun `replacing a pack removes only its own previews`() {
        val context = RuntimeEnvironment.getApplication()
        val manager = CustomSoundManager.getInstance(context)
        @Suppress("UNCHECKED_CAST")
        val cache = CustomSoundManager::class.java.getDeclaredField("previewCache").apply { isAccessible = true }
            .get(manager) as MutableMap<String, Int>
        fun sample(pack: String) = File(SoundPackImporter.getPackDir(context, pack), "a.ogg").absolutePath
        cache[sample("wood")] = 1
        cache[sample("wood2")] = 2
        manager.reloadIfActive("wood")
        assertEquals(setOf(sample("wood2")), cache.keys.toSet())
    }
}
