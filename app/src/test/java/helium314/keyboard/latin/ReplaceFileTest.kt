// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.utils.replaceFile
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class) // the failure is logged
class ReplaceFileTest {
    private val target = File(createTempDirectory().toFile(), "plugin.apk").apply { writeText("working") }

    @Test fun `an accepted file replaces the previous one`() {
        assertEquals(true, replaceFile(target, { it.writeText("new") }) { true })
        assertEquals("new", target.readText())
        assertEquals(listOf("plugin.apk"), target.parentFile!!.list()!!.toList())
    }

    @Test fun `the previous file stays when the new one is rejected or can't be written`() {
        assertEquals(false, replaceFile(target, { it.writeText("broken") }) { false })
        assertEquals("working", target.readText())
        assertEquals(false, replaceFile(target, { error("no input") }) { true })
        assertEquals("working", target.readText())
    }
}
