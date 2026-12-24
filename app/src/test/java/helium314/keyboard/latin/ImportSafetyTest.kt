// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.handwriting.HandwritingModelImporter
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.sound.CustomSoundManager
import helium314.keyboard.latin.sound.SoundPackImporter
import helium314.keyboard.latin.translation.TranslationModelImporter
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ImportSafetyTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    // the manager keeps the context of the test that created it, whose files are gone for later tests
    @AfterTest fun forgetSoundManager() {
        CustomSoundManager::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
    }

    private fun zip(name: String, content: ByteArray) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry(name)); it.write(content); it.closeEntry() }
    }.toByteArray()

    private fun importModel(bytes: ByteArray, name: String) =
        TranslationModelImporter.importForLanguageFromStream(context, bytes.inputStream(), "fr", name)

    @Test fun damagedTranslationZipFailsAndKeepsTheModel() {
        val model = ByteArray(4000) { it.toByte() }
        val good = zip("model.bin", model)
        assertEquals("en_fr", importModel(good, "fr.zip"))
        assertEquals(null, importModel(good.copyOf(good.size / 3), "fr.zip"))
        val installed = File(context.noBackupFilesDir, "com.google.mlkit.translate.models/en_fr/0")
        assertEquals(listOf("model.bin"), installed.list()!!.toList())
        assertTrue(File(installed, "model.bin").readBytes().contentEquals(model))
        assertEquals("en_fr", importModel(model, "bare.bin")) // a model file without a zip still works
    }

    @Test fun translationModelOfAnotherLanguageIsRefused() {
        val model = ByteArray(4000) { it.toByte() }
        val installed = File(context.noBackupFilesDir, "com.google.mlkit.translate.models/en_fr/0")
        assertEquals(null, importModel(zip("dict.en_es_25/merged_dict_en_es_25_both.bin", model), "fr.zip"))
        assertEquals(null, importModel(model, "merged_dict_en_es_25_both.bin"))
        assertTrue(installed.list().isNullOrEmpty())
        assertEquals("en_fr", importModel(zip("merged_dict_en_fr_25_both.bin", model), "x.zip"))
        assertEquals("en_fr", importModel(zip("merged_dict_en_xx_25_both.bin", model), "x.zip")) // a code the app doesn't know
    }

    @Test fun soundPackWithDotsAsIdIsRefused() {
        val other = File(SoundPackImporter.getSoundPacksDir(context), "mine/pack.json").apply { parentFile!!.mkdirs(); writeText("{}") }
        for (id in listOf(".", "..")) {
            val manifest = """{"schemaVersion":1,"id":"$id","name":"n","summary":"s","sounds":{"keypress.default":{"files":["a.wav"]}}}"""
            val file = File(context.cacheDir, "pack.zip").apply { writeBytes(zip("pack.json", manifest.toByteArray())) }
            assertEquals(null, SoundPackImporter.importFromZipFile(context, file))
            assertTrue(other.exists())
        }
    }

    private fun importPack(vararg files: Pair<String, String>, sourceName: String = "pack"): String? {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            files.forEach { (name, content) -> zip.putNextEntry(ZipEntry(name)); zip.write(content.toByteArray()); zip.closeEntry() }
        }
        val file = File(context.cacheDir, "pack.zip").apply { writeBytes(out.toByteArray()) }
        return SoundPackImporter.importFromZipFile(context, file, sourceName = sourceName)
    }

    private fun manifest(vararg files: String) =
        """{"schemaVersion":1,"id":"mine","name":"n","sounds":{"keypress.default":{"files":[${files.joinToString { "\"$it\"" }}]}}}"""

    @Test fun `a sound pack without its sounds does not replace the working one`() {
        assertEquals("mine", importPack("pack.json" to manifest("a.ogg"), "a.ogg" to "old"))
        val sound = File(SoundPackImporter.getPackDir(context, "mine"), "a.ogg")

        assertEquals(null, importPack("pack.json" to manifest("b.ogg"), "c.ogg" to "new"))
        assertEquals("old", sound.readText())

        // one missing variant is no reason to refuse a pack
        assertEquals("mine", importPack("pack.json" to manifest("a.ogg", "b.ogg"), "a.ogg" to "new"))
        assertEquals("new", sound.readText())
    }

    @Test fun `a sound pack with an unreadable manifest gets a new one`() {
        val id = importPack("pack.json" to "{bad", "click.ogg" to "x")!!
        assertEquals(listOf("click.ogg"), SoundPackImporter.getManifest(context, id)!!.sounds["keypress.default"]!!.files)
        assertEquals(null, importPack("pack.json" to "{bad"))
    }

    @Test fun `a sound pack without a manifest keeps its name and subfolders`() {
        val id = importPack("click.ogg" to "x", "extra/space.ogg" to "y", sourceName = "My_Keys")!!
        assertTrue(id.startsWith("custom_my_keys_"), id)
        val pack = SoundPackImporter.getManifest(context, id)!!
        assertEquals("My Keys", pack.name)
        assertEquals(listOf("extra/space.ogg"), pack.sounds["keypress.space"]!!.files)
    }

    @Test fun `a zipped handwriting model is unpacked even without its name`() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use {
            it.putNextEntry(ZipEntry("recospec"))
            it.write(1)
        }

        HandwritingModelImporter.importForLanguageFromStream(context, "fr", bytes.toByteArray().inputStream(), "document")

        val dir = File(context.noBackupFilesDir, "com.google.mlkit.models")
        assertTrue(dir.walkTopDown().any { it.name == "recospec" })
    }

}
