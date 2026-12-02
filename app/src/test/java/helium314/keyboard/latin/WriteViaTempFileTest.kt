// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.settings.preferences.writeViaTempFile
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class WriteViaTempFileTest {
    @Test fun failedWriteKeepsTheOldFile() {
        val dir = createTempDirectory().toFile()
        val target = File(dir, "dict").apply { writeText("old") }
        val tmp = File(dir, "tmp")

        assertFailsWith<IOException> { writeViaTempFile(target, tmp) { it.writeText("ha"); throw IOException() } }
        assertEquals("old", target.readText())
        assertFalse(tmp.exists())

        writeViaTempFile(target, tmp) { it.writeText("new") }
        assertEquals("new", target.readText())
        dir.deleteRecursively()
    }
}
