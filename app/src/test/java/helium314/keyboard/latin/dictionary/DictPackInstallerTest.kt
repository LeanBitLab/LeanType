// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.dictionary

import helium314.keyboard.latin.utils.ChecksumCalculator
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
    private val localeDir = File(root, "dicts/de")
    private val staging = File(root, "staging")

    private fun zip(vararg entries: Pair<String, String>) = File(root, "p${System.nanoTime()}.zip").also { f ->
        ZipOutputStream(f.outputStream()).use { z -> entries.forEach { (n, c) -> z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray()); z.closeEntry() } }
    }

    private fun install(z: File, sha: String = ChecksumCalculator.checksum(z)!!, ok: Boolean = true) =
        DictPackInstaller.install(z, sha, localeDir, "ngram.dict", staging) { ok }

    @Test fun installsAndReplaces() {
        assertTrue(install(zip("a.body" to "v1")))
        assertTrue(install(zip("a.body" to "v2")))
        assertEquals("v2", File(localeDir, "ngram.dict/a.body").readText())
        assertTrue(staging.listFiles().isNullOrEmpty())
    }

    @Test fun badShaKeepsOld() {
        install(zip("a.body" to "v1"))
        assertFalse(install(zip("a.body" to "v2"), sha = "00"))
        assertEquals("v1", File(localeDir, "ngram.dict/a.body").readText())
    }

    @Test fun failedValidationKeepsOld() {
        install(zip("a.body" to "v1"))
        assertFalse(install(zip("a.body" to "v2"), ok = false))
        assertEquals("v1", File(localeDir, "ngram.dict/a.body").readText())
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

    @Test fun rejectsPathTraversalAndSubdirs() {
        assertFalse(install(zip("../evil" to "x")))
        assertFalse(install(zip("sub/a.body" to "x")))
        assertFalse(File(root, "evil").exists())
        assertFalse(File(localeDir, "ngram.dict").exists())
    }
}
