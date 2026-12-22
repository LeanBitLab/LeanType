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
        val models = VoiceModelRegistry.whisperModels
        assertEquals(6, models.size)
        models.forEach { assertTrue(Regex("[0-9a-f]{64}").matches(it.sha256), "checksum of ${it.id}") }
        assertEquals(models.size, models.map { it.sha256 }.toSet().size)
    }
}
