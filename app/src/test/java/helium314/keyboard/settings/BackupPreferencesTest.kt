// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.TextExpanderUtils
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.protectedPrefs
import helium314.keyboard.settings.preferences.BackupCategory
import helium314.keyboard.settings.preferences.backupFilePatterns
import helium314.keyboard.settings.preferences.getCategoryForFilePath
import helium314.keyboard.settings.preferences.getCategoryForPrefKey
import helium314.keyboard.settings.preferences.moveFilesInto
import helium314.keyboard.settings.preferences.restoreMainPreferences
import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BackupPreferencesTest {
    private lateinit var context: Context
    private lateinit var credentialContext: Context
    private lateinit var prefs: SharedPreferences
    private val allCategories = BackupCategory.entries.toSet()
    private val shortcuts = mapOf(";greet" to TextExpanderUtils.ShortcutEntry("Hello\n\"reader\"", ";"))

    @Before
    fun setup() {
        credentialContext = ApplicationProvider.getApplicationContext<Context>()
        context = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
            credentialContext.createDeviceProtectedStorageContext() else credentialContext
        // Bind the process-wide cache to this test's storage context, not application setup's.
        DeviceProtectedUtils::class.java.getDeclaredField("prefs").apply { isAccessible = true }.set(null, null)
        prefs = context.prefs()
        assertTrue(prefs.edit().clear().commit())
        assertTrue(credentialContext.protectedPrefs().edit().clear().commit())
        TextExpanderUtils.clearCache()
    }

    @Test
    fun emptyProtectedArchiveDoesNotEraseRestoredTextExpander() {
        TextExpanderUtils.saveShortcuts(context, shortcuts)
        val saved = requireNotNull(prefs.getString(TextExpanderUtils.PREF_DATA, null))
        // Both accessors resolve to the same file when the activity's default storage is device-protected.
        val protectedPrefs = context.protectedPrefs()
        assertEquals(saved, protectedPrefs.getString(TextExpanderUtils.PREF_DATA, null))
        assertTrue(prefs.edit().clear().commit())
        assertTrue(TextExpanderUtils.getShortcuts(context).isEmpty())
        restoreMainPreferences(context, lines(mapOf(TextExpanderUtils.PREF_DATA to saved)),
            lines(emptyMap()), allCategories)
        assertEquals(shortcuts, TextExpanderUtils.getShortcuts(context))
    }

    @Test
    fun aPartialBackupKeepsTheOtherSettings() {
        TextExpanderUtils.saveShortcuts(context, shortcuts)
        assertTrue(prefs.edit().putBoolean(Settings.PREF_AUTO_CAP, true).putBoolean("other_general", true).commit())
        // everything is ticked, but the backup only has general settings
        restoreMainPreferences(context, lines(mapOf(Settings.PREF_AUTO_CAP to "x")), lines(emptyMap()), allCategories)
        TextExpanderUtils.clearCache()
        assertEquals(shortcuts, TextExpanderUtils.getShortcuts(context))
        assertFalse(prefs.contains("other_general")) // general settings are still replaced
    }

    @Test
    fun aListedCategoryWithoutSettingsIsReset() {
        TextExpanderUtils.saveShortcuts(context, shortcuts)
        assertTrue(prefs.edit().putBoolean("other_general", true).commit())
        restoreMainPreferences(context, lines(emptyMap()), lines(emptyMap()), allCategories, setOf(BackupCategory.TEXT_EXPANDER))
        TextExpanderUtils.clearCache()
        assertTrue(TextExpanderUtils.getShortcuts(context).isEmpty())
        assertTrue(prefs.contains("other_general"))
    }

    @Test
    fun restoredFilesReplaceTheOldOnes() {
        val from = File(context.cacheDir, "from")
        val to = File(context.cacheDir, "to")
        File(from, "layouts/main").mkdirs()
        File(from, "layouts/main/a").writeText("new")
        File(to, "layouts/main").mkdirs()
        File(to, "layouts/main/a").writeText("old")
        File(to, "layouts/main/b").writeText("kept")
        moveFilesInto(from, to)
        assertEquals("new", File(to, "layouts/main/a").readText())
        assertEquals("kept", File(to, "layouts/main/b").readText())
        moveFilesInto(File(context.cacheDir, "missing"), to) // a backup without files
    }

    @Test
    fun restoreKeepsTheGestureLibraryChecksum() {
        // the keyboard deletes the installed library if its checksum is removed or replaced
        val key = Settings.PREF_LIBRARY_CHECKSUM
        assertTrue(prefs.edit().putString(key, "installed").commit())
        for (backup in listOf(emptyMap(), mapOf(key to "other"))) {
            restoreMainPreferences(context, lines(backup), lines(backup), allCategories)
            assertEquals("installed", prefs.getString(key, null))
        }
    }

    @Test
    fun separateStoresKeepSeparateArchives() {
        val other = credentialContext.protectedPrefs()
        assertFalse(credentialContext.isDeviceProtectedStorage)
        restoreMainPreferences(credentialContext, lines(mapOf("main" to "one")),
            lines(mapOf("protected" to "two")), allCategories)
        assertEquals(mapOf("main" to "one"), prefs.all)
        assertEquals(mapOf("protected" to "two"), other.all)
    }

    @Test
    fun absentArchiveDoesNotClearItsStore() {
        val other = credentialContext.protectedPrefs()
        assertTrue(other.edit().clear().putString("untouched", "keep").commit())
        restoreMainPreferences(credentialContext, lines(mapOf("main" to "one")), null, allCategories)
        assertEquals("keep", other.getString("untouched", null))
    }

    @Test
    fun categoryFilteringIsPreserved() {
        assertTrue(prefs.edit().putString("theme_style", "keep").putString("pref_text_expander_data", "old").commit())
        restoreMainPreferences(context,
            lines(mapOf("pref_text_expander_data" to "{}")), lines(emptyMap()),
            setOf(BackupCategory.TEXT_EXPANDER))
        assertEquals("keep", prefs.getString("theme_style", null))
        assertEquals("{}", prefs.getString(TextExpanderUtils.PREF_DATA, null))
    }

    @Test
    fun dictionariesDoNotRestoreTextExpander() {
        restoreMainPreferences(context, lines(mapOf(TextExpanderUtils.PREF_DATA to "{}")),
            null, setOf(BackupCategory.DICTIONARIES, BackupCategory.PERSONAL_DICTIONARY))
        assertFalse(prefs.contains(TextExpanderUtils.PREF_DATA))
    }

    @Test
    fun dictionaryFilesAndSettingsStayInDictionaries() {
        assertEquals(BackupCategory.DICTIONARIES, getCategoryForPrefKey("block_potentially_offensive"))
        assertEquals(BackupCategory.DICTIONARIES, getCategoryForFilePath("dicts${File.separator}en${File.separator}main_en.dict"))
        assertEquals(BackupCategory.DICTIONARIES, getCategoryForFilePath("blacklists${File.separator}en.txt"))
        assertEquals(BackupCategory.TEXT_EXPANDER, getCategoryForPrefKey(TextExpanderUtils.PREF_ENABLED))
    }

    @Test
    fun generalSettingsDoNotRestoreTextExpander() {
        restoreMainPreferences(context, lines(mapOf(TextExpanderUtils.PREF_DATA to "{}")),
            null, setOf(BackupCategory.GENERAL_SETTINGS))
        assertFalse(prefs.contains(TextExpanderUtils.PREF_DATA))
    }

    @Test
    fun sharedStoreRetainsBothArchivesWithMainValuesTakingPriority() {
        assertTrue(prefs.edit().putString("old", "remove").commit())
        restoreMainPreferences(context, lines(mapOf("common" to "main", "mainOnly" to "one")),
            lines(mapOf("common" to "legacy", "protectedOnly" to "two")), allCategories)
        assertEquals(mapOf("common" to "main", "mainOnly" to "one", "protectedOnly" to "two"), prefs.all)
    }

    @Test
    fun sharedStoreAcceptsProtectedOnlyBackup() {
        restoreMainPreferences(context, null, lines(mapOf("legacy" to "keep")), allCategories)
        assertEquals(mapOf("legacy" to "keep"), prefs.all)
    }

    @Test
    fun missingBothArchivesLeavesPreferencesUntouched() {
        assertTrue(prefs.edit().putString("old", "keep").commit())
        restoreMainPreferences(context, null, null, allCategories)
        assertEquals(mapOf("old" to "keep"), prefs.all)
    }

    @Test
    fun malformedArchiveReportsFailureWithoutClearingStore() {
        assertTrue(prefs.edit().putString("old", "keep").commit())
        assertFailsWith<IllegalStateException> {
            restoreMainPreferences(context, listOf("string settings", "{broken"),
                lines(mapOf("protectedOnly" to "two")), allCategories)
        }
        assertEquals(mapOf("old" to "keep"), prefs.all)
    }

    @Test
    @Config(sdk = [23])
    fun preDirectBootDeviceAlsoPreservesBothArchives() {
        restoreMainPreferences(context, lines(mapOf("main" to "one")),
            lines(mapOf("protected" to "two")), allCategories)
        assertEquals(mapOf("main" to "one", "protected" to "two"), prefs.all)
    }

    @Test
    fun sharedStoreRestoresEveryPreferenceType() {
        val data = listOf(
            "boolean settings", Json.encodeToString(mapOf("enabled" to true)),
            "int settings", Json.encodeToString(mapOf("count" to 2)),
            "long settings", Json.encodeToString(mapOf("time" to 3L)),
            "float settings", Json.encodeToString(mapOf("scale" to 0.5f)),
            "string settings", Json.encodeToString(mapOf("text" to "line\n\"quote\"")),
            "string set settings", Json.encodeToString(mapOf("set" to setOf("one", "two")))
        )
        restoreMainPreferences(context, data, lines(emptyMap()), allCategories)
        assertEquals(mapOf("enabled" to true, "count" to 2, "time" to 3L, "scale" to 0.5f,
            "text" to "line\n\"quote\"", "set" to setOf("one", "two")), prefs.all)
    }

    @Test
    fun textExpanderImagesUseTextExpanderCategoryAndMatchBackupPattern() {
        val samplePath = "text_expander_images${File.separator}img_1700000000_abcd1234.png"
        val tempPath = "text_expander_images${File.separator}pending_1234.tmp"

        assertEquals(BackupCategory.TEXT_EXPANDER, getCategoryForFilePath("text_expander_images/img_1700000000_abcd1234.png"))
        assertTrue(backupFilePatterns.any { it.matches(samplePath) })
        assertFalse(backupFilePatterns.any { it.matches(tempPath) })
    }

    private fun lines(strings: Map<String, String>) = listOf("string settings", Json.encodeToString(strings))
}
