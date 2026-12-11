// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.dictionary

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class) // failures are logged
class DictPackInstallerTest {
    private val root = createTempDirectory("dictpack").toFile()

    private fun zip(vararg entries: Pair<String, String>) = File(root, "p${System.nanoTime()}.zip").also { f ->
        ZipOutputStream(f.outputStream()).use { z -> entries.forEach { (n, c) -> z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray()); z.closeEntry() } }
    }

    @Test fun installsBesideOtherDictionaries() {
        val localeDir = File(root, "en-US").apply { mkdirs() }
        val downloaded = File(localeDir, "main.dict").apply { writeText("heliboard") }
        fun install(vararg entries: Pair<String, String>) = DictPackInstaller.installLanguagePack(
            DictPackInstaller.unpackLanguagePack(zip(*entries), File(root, "pack"))!!, localeDir)!!

        val installed = install("main.dict" to "m", "ngram.dict.header" to "h", "ngram.dict.body" to "b")
        assertEquals(MainDictChoice.LEANTYPE, installed.name)
        assertEquals("b", File(localeDir, "ngram.dict/ngram.dict.body").readText())
        assertEquals("heliboard", downloaded.readText())

        assertEquals("m2", install("main.dict" to "m2").readText())
        assertFalse(File(localeDir, "ngram.dict").exists())
        assertEquals(setOf("main.dict", MainDictChoice.LEANTYPE), localeDir.list()!!.toSet())
    }

    @Test fun emojiDictOfPackKeepsTheUsersOwn() {
        val localeDir = File(root, "emojiLocale")
        fun install(vararg entries: Pair<String, String>) = DictPackInstaller.installLanguagePack(
            DictPackInstaller.unpackLanguagePack(zip(*entries), File(root, "pack"))!!, localeDir)
        val ours = File(localeDir, DictPackInstaller.EMOJI_DICT)
        install("main.dict" to "m", "emoji.dict" to "e")
        assertEquals("e", ours.readText())
        install("main.dict" to "m") // a pack without emoji removes the old one
        assertFalse(ours.exists())
        File(localeDir, "emoji_en.dict").writeText("user")
        install("main.dict" to "m", "emoji.dict" to "e")
        assertFalse(ours.exists())
        assertEquals("user", File(localeDir, "emoji_en.dict").readText())
    }

    @Test fun unpacksLanguageZip() {
        val dir = File(root, "pack")
        val main = DictPackInstaller.unpackLanguagePack(zip("main.dict" to "m", "ngram.dict.header" to "h", "ngram.dict.body" to "b"), dir)!!
        assertEquals("m", main.readText())
        assertEquals("b", File(dir, "ngram.dict/ngram.dict.body").readText())
        assertTrue(DictPackInstaller.isZip(zip("main.dict" to "m")))
        assertFalse(DictPackInstaller.isZip(main))
    }

    @Test fun refusesOtherZips() {
        val dir = File(root, "pack")
        assertEquals(null, DictPackInstaller.unpackLanguagePack(zip("ngram.dict.header" to "h", "ngram.dict.body" to "b"), dir))
        assertEquals(null, DictPackInstaller.unpackLanguagePack(zip("main.dict" to "m", "ngram.dict.body" to "b"), dir))
        assertEquals(null, DictPackInstaller.unpackLanguagePack(zip("main.dict" to "m", "../evil" to "x"), dir))
        assertFalse(dir.exists())
    }
}
