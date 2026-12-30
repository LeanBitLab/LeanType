// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.App
import helium314.keyboard.settings.preferences.BackupCategory
import helium314.keyboard.settings.preferences.getCategoryForPrefKey
import helium314.keyboard.settings.preferences.restoreMainPreferencesAndApiKeys
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ProofreadServiceSettingsTest {
    private lateinit var context: Context
    private lateinit var service: ProofreadService

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext<App>()
        DeviceProtectedUtils::class.java.getDeclaredField("prefs").apply { isAccessible = true }.set(null, null)
        ProofreadService::class.java.getDeclaredField("sharedSecurePrefs").apply { isAccessible = true }.set(null, null)
        context.prefs().edit().clear().commit()
        context.getSharedPreferences("gemini_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        service = ProofreadService(context)
    }

    @Test
    fun nonSecretAiSettingsAreStoredInMainPrefsAndGeneralBackupCategory() {
        service.setProvider(ProofreadService.AIProvider.OPENAI)
        service.setModelName("gemini-2.5-pro")
        service.setTranslateModelName("gemini-2.5-flash")
        service.setVoiceGeminiModel("gemini-flash-lite-latest")
        service.setGroqModel("llama-3.3-70b-versatile")
        service.setTranslateGroqModel("llama-3.1-8b-instant")
        service.setVoiceGroqModel("whisper-large-v3")
        service.setHuggingFaceModel("gpt-5-mini")
        service.setTranslateHuggingFaceModel("gpt-4.1-mini")
        service.setVoiceHuggingFaceModel("whisper-1")
        service.setHuggingFaceEndpoint("https://example.com/v1/chat/completions")
        service.setSourceLanguage("fr")
        service.setTargetLanguage("de")

        service.setApiKey("gem-secret")
        service.setGroqToken("groq-secret")
        service.setHuggingFaceToken("hf-secret")

        val mainPrefs = context.prefs()
        for (key in ProofreadService.NON_SECRET_AI_KEYS) {
            assertTrue(mainPrefs.contains(key), "Expected $key in main prefs")
            assertEquals(BackupCategory.GENERAL_SETTINGS, getCategoryForPrefKey(key), "Expected $key in GENERAL_SETTINGS")
        }

        val secureSettings = service.getSecureSettings()
        assertEquals(
            mapOf(
                "gemini_api_key" to "gem-secret",
                "groq_token" to "groq-secret",
                "huggingface_token" to "hf-secret",
            ),
            secureSettings
        )
    }

    @Test
    fun migratesLegacyNonSecretSettingsOutOfSecurePrefs() {
        val securePrefs = context.getSharedPreferences("gemini_prefs", Context.MODE_PRIVATE)
        securePrefs.edit()
            .putString("gemini_api_key", "gem-secret")
            .putString("gemini_model_name", "gemini-2.5-pro")
            .putString("groq_model", "real-groq-model")
            .putString("huggingface_endpoint", "https://local.example/v1/chat/completions")
            .putString("gemini_target_language", "es")
            .commit()
        context.prefs().edit()
            .putString("groq_model", "stale-shadow-model")
            .commit()

        service.migrateNonSecretSettings()

        assertEquals("gemini-2.5-pro", service.getModelName())
        assertEquals("real-groq-model", service.getGroqModel())
        assertEquals("https://local.example/v1/chat/completions", context.prefs().getString("huggingface_endpoint", null))
        assertEquals("es", service.getTargetLanguage())
        assertEquals("gem-secret", service.getApiKey())
        assertFalse(securePrefs.contains("gemini_model_name"))
        assertFalse(securePrefs.contains("groq_model"))
        assertFalse(securePrefs.contains("huggingface_endpoint"))
        assertFalse(securePrefs.contains("gemini_target_language"))
    }

    @Test
    fun clearSecureSettingsPreservesNonSecretAiSettings() {
        service.setModelName("gemini-2.5-pro")
        service.setApiKey("gem-secret")
        service.setGroqToken("groq-secret")

        service.clearSecureSettings()

        assertNull(service.getApiKey())
        assertNull(service.getGroqToken())
        assertEquals("gemini-2.5-pro", service.getModelName())
    }

    @Test
    fun restoreSecureSettingsRestoresSecretsAndOnlyMissingLegacyNonSecretSettings() {
        context.prefs().edit()
            .putString("gemini_model_name", "from-preferences-json")
            .commit()

        service.restoreSecureSettings(
            mapOf(
                "gemini_api_key" to "restored-secret",
                "gemini_model_name" to "from-legacy-api-keys",
                "huggingface_model" to "legacy-hf-model",
            )
        )

        assertEquals("restored-secret", service.getApiKey())
        assertEquals("from-preferences-json", service.getModelName())
        assertEquals("legacy-hf-model", service.getHuggingFaceModel())
    }

    private fun restore(backup: Map<String, String>, migrated: Boolean, apiKeys: Map<String, Any>?) =
        restoreMainPreferencesAndApiKeys(
            context,
            listOf(
                "boolean settings", if (migrated) "{\"ai_settings_migrated_to_prefs\":true}" else "{}",
                "string settings", backup.entries.joinToString(",", "{", "}") { "\"${it.key}\":\"${it.value}\"" }
            ),
            null, BackupCategory.entries.toSet(), setOf(BackupCategory.GENERAL_SETTINGS), apiKeys
        )

    @Test
    fun olderBackupWithoutApiKeysKeepsAiSettings() {
        service.setModelName("current-model")
        service.setHuggingFaceEndpoint("https://own.example/v1")
        service.setApiKey("current-secret")

        restore(mapOf("other" to "restored"), migrated = false, apiKeys = null)

        assertEquals("restored", context.prefs().getString("other", null))
        assertEquals("current-model", service.getModelName())
        assertEquals("https://own.example/v1", service.getHuggingFaceEndpoint())
        assertEquals("current-secret", service.getApiKey())
    }

    @Test
    fun newerBackupReplacesAiSettings() {
        service.setModelName("current-model")
        service.setGroqModel("current-groq-model")

        restore(mapOf("groq_model" to "restored-groq-model"), migrated = true, apiKeys = null)

        assertEquals("restored-groq-model", service.getGroqModel())
        assertFalse(context.prefs().contains("gemini_model_name")) // the default when the backup was made
    }

    @Test
    fun olderBackupWithApiKeysReplacesAiSettingsThatWereNotMigratedYet() {
        val securePrefs = context.getSharedPreferences("gemini_prefs", Context.MODE_PRIVATE)
        securePrefs.edit().putString("gemini_model_name", "current-model").commit()

        restore(emptyMap(), migrated = false,
            apiKeys = mapOf("gemini_api_key" to "restored-secret", "gemini_model_name" to "restored-model"))

        assertEquals("restored-model", service.getModelName())
        assertEquals("restored-secret", service.getApiKey())
    }
}
