// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import helium314.keyboard.settings.preferences.BackupCategory
import helium314.keyboard.settings.preferences.backupFilePatterns
import helium314.keyboard.settings.preferences.belongsInProtectedStorage
import helium314.keyboard.settings.preferences.categoriesInBackup
import helium314.keyboard.settings.preferences.deleteReplacedFiles
import helium314.keyboard.settings.preferences.getCategoryForFilePath
import helium314.keyboard.settings.preferences.restoreEntryToDir
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.io.path.createTempDirectory
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

    // it matches the background image pattern and stays inside the app files, but would replace a plugin
    @Test fun `an entry that climbs out of its folder is not restored`() {
        val name = "custom_background_image/../plugin.apk"
        val dir = createTempDirectory("restore").toFile()
        val plugin = File(dir, "plugin.apk").apply { writeText("installed") }
        fun restore(entry: String) = ZipInputStream(ByteArrayInputStream(zip(entry))).use {
            it.nextEntry
            restoreEntryToDir(it, dir, entry)
        }
        assertFalse(restore(name))
        assertEquals("installed", plugin.readText())
        assertTrue(restore("plugin.apk")) // the same call does write a plain name
        assertTrue(plugin.readText().startsWith("content of plugin.apk"))
        assertFails { categoriesInBackup(ByteArrayInputStream(zip(name))) }
        dir.deleteRecursively()
    }

    @Test fun `clipboard images are in the backup, unfinished ones are not`() {
        fun backedUp(name: String) = backupFilePatterns.any { name.matches(it) }
        assertTrue(backedUp("clipboard_images/img_1a_compressed.jpg"))
        assertFalse(backedUp("clipboard_images/img_1a.jpg123.tmp"))
        assertFalse(backedUp("clipboard_images/img_x/y"))
        assertEquals(BackupCategory.CLIPBOARD, getCategoryForFilePath("clipboard_images/img_1a.jpg"))
    }

    @Test fun `the files that are replaced are deleted from both storages`() {
        val filesDir = createTempDirectory("files").toFile()
        val protectedDir = createTempDirectory("protected").toFile()
        val names = listOf("layouts/main/custom.a.txt", "UserHistoryDictionary.en.dict/UserHistoryDictionary.en.dict.body",
            "custom_font", "custom_emoji_font", "custom_background_image_night")
        val files = listOf(filesDir, protectedDir).flatMap { dir -> names.map { File(dir, it) } }
        files.forEach { it.parentFile!!.mkdirs(); it.writeText("old") }
        deleteReplacedFiles(setOf(BackupCategory.CLIPBOARD), filesDir, protectedDir)
        assertTrue(files.all { it.exists() })
        deleteReplacedFiles(setOf(BackupCategory.LAYOUTS, BackupCategory.TYPING_HISTORY, BackupCategory.THEME_APPEARANCE), filesDir, protectedDir)
        assertEquals(emptyList(), files.filter { it.exists() })
        filesDir.deleteRecursively()
        protectedDir.deleteRecursively()
    }

    @Test fun `layouts and fonts of an Android 6 backup go to the protected storage`() {
        fun isProtected(name: String) = belongsInProtectedStorage(getCategoryForFilePath(name))
        listOf("layouts/main/custom.a.txt", "custom_font", "custom_background_image").forEach { assertTrue(isProtected(it), it) }
        listOf("dicts/en/main.dict", "clipboard_images/img_1.jpg", "UserHistoryDictionary.en.dict/x.body").forEach { assertFalse(isProtected(it), it) }
    }

    @Test fun `only files can match the background image`() {
        fun backedUp(name: String) = backupFilePatterns.any { name.matches(it) }
        listOf("custom_background_image", "custom_background_image_night", "custom_background_image_landscape",
            "layouts/main/custom.qwerty.txt", "dicts/en/ngram.dict/ngram.dict.body").forEach { assertTrue(backedUp(it), it) }
        assertFalse(backedUp("custom_background_image/x"))
    }

    @Test fun `a wrong or damaged file is refused`() {
        assertFails { categoriesInBackup(ByteArrayInputStream("not a zip at all".toByteArray())) }
        assertFails { categoriesInBackup(ByteArrayInputStream(zip("photo.jpg"))) }
        val backup = zip("preferences.json", "layouts/custom.main.txt")
        assertFails { categoriesInBackup(ByteArrayInputStream(backup.copyOf(60))) }
    }
}
