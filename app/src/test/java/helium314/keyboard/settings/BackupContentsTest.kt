// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import helium314.keyboard.settings.preferences.BackupCategory
import helium314.keyboard.settings.preferences.categoriesInBackup
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class BackupContentsTest {
    private fun zip(vararg names: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for (name in names) {
                zip.putNextEntry(ZipEntry(name))
                zip.write("content of $name".repeat(100).toByteArray())
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    @Test fun `only the categories with files in the backup are replaced`() {
        val backup = zip("preferences.json", "layouts/custom.main.txt", "api_keys.json")
        assertEquals(setOf(BackupCategory.LAYOUTS, BackupCategory.API_KEYS), categoriesInBackup(ByteArrayInputStream(backup)))
    }

    @Test fun `a wrong or damaged file is refused`() {
        assertFails { categoriesInBackup(ByteArrayInputStream("not a zip at all".toByteArray())) }
        assertFails { categoriesInBackup(ByteArrayInputStream(zip("photo.jpg"))) }
        val backup = zip("preferences.json", "layouts/custom.main.txt")
        assertFails { categoriesInBackup(ByteArrayInputStream(backup.copyOf(60))) }
    }
}
