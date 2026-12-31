// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VoiceModelChecksumTest {
    private val data = "model".toByteArray()
    private val digest = MessageDigest.getInstance("SHA-256").digest(data)
    private val hex = digest.joinToString("") { "%02x".format(it) }

    @Test fun matchingChecksumIsAccepted() {
        assertTrue(VoiceDownloadDispatcher.checksumMatches(hex, digest))
        assertTrue(VoiceDownloadDispatcher.checksumMatches(hex.uppercase(), digest))
    }

    @Test fun differentChecksumIsRejected() {
        assertFalse(VoiceDownloadDispatcher.checksumMatches("0".repeat(64), digest))
        assertFalse(VoiceDownloadDispatcher.checksumMatches(hex, MessageDigest.getInstance("SHA-256").digest("other".toByteArray())))
    }

    @Test fun everyOfficialModelHasAChecksum() {
        val models = VoiceModelRegistry.models
        assertEquals(44, models.size)
        assertEquals(models.size, models.map { it.id }.toSet().size)
        models.forEach { assertTrue(Regex("[0-9a-f]{64}").matches(it.sha256), "checksum of ${it.id}") }
        assertEquals(models.size, models.map { it.sha256 }.toSet().size)
    }

    private fun recommended(vararg languages: String) = VoiceModelRegistry.recommendedFor(languages.toList()).map { it.languageCode }

    @Test fun recommendsOneTinyAsrModelPerLanguage() {
        assertEquals(listOf("en-es-it-pt"), recommended("en"))
        assertEquals(listOf("en-es-it-pt", "fr-de"), recommended("en", "de", "es"))
        assertEquals(listOf("ta-te-kn-ml", "en-es-it-pt"), recommended("ml", "en"))
        // one model with both languages is better than two
        assertEquals(listOf("en-ru-uk"), recommended("en", "uk"))
    }

    @Test fun recommendsNothingForOtherLanguages() {
        assertEquals(emptyList(), recommended("ca", "auto", "follow_keyboard", ""))
    }

    @Test fun recommendsForOldAndNorwegianCodes() {
        assertEquals(listOf("he", "id-ms"), recommended("iw", "in"))
        assertEquals(listOf("nl-sv-no-da-is-af"), recommended("nb", "nn"))
    }

    @Test fun tinyAsrModelsHaveTheirOwnPlaceOnlyInNewPlugins() {
        val bengali = VoiceModelRegistry.findById("tinyasr-bn")!!
        assertEquals("tinyasr-bn", VoiceModelRegistry.slotOf(bengali, 2))
        assertEquals("whisper", VoiceModelRegistry.slotOf(bengali, 1))
        assertEquals("whisper", VoiceModelRegistry.slotOf(bengali, null))
        assertEquals("whisper", VoiceModelRegistry.slotOf(VoiceModelRegistry.models.last(), 2))
        // the plugin accepts no other names
        VoiceModelRegistry.tinyAsrModels.forEach { assertTrue(Regex("tinyasr(-[a-z]{2,3})+").matches(it.id), it.id) }
    }
}
