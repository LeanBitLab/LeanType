// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PluginAbiTest {
    private val v7 = listOf("classes.dex", "lib/armeabi-v7a/libx.so")
    private val v8 = "lib/arm64-v8a/libx.so"

    @Test
    fun takesTheLibrariesOfTheProcess() {
        assertEquals("arm64-v8a", pluginAbi(v7 + v8, arrayOf("arm64-v8a")))
        assertEquals("armeabi-v7a", pluginAbi(v7 + v8, arrayOf("armeabi-v7a", "armeabi")))
    }

    @Test
    fun rejectsLibrariesOfAnotherAbiOnly() {
        assertThrows(IllegalStateException::class.java) { pluginAbi(v7, arrayOf("arm64-v8a")) }
    }

    @Test
    fun pluginsWithoutLibrariesAreFine() {
        assertNull(pluginAbi(listOf("classes.dex"), arrayOf("arm64-v8a")))
    }
}
