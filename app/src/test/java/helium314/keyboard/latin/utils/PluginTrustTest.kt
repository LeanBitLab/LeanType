// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginTrustTest {
    private val key = "6479a4c67f065eca12026910f7d48b6b1faf9d6f9ce3351852b97b3570bf51ab"
    private val handwriting100 = "7b666ed6f020561182529e30ce106b34ea977cc355bb54d66c9a4f8306f230ed"

    @Test
    fun signedPluginsNeedOnlyTrustedKeys() {
        assertTrue(PluginTrust.isOfficial(listOf(key)) { error("not hashed") })
        assertFalse(PluginTrust.isOfficial(listOf("00")) { handwriting100 })
        assertFalse(PluginTrust.isOfficial(listOf(key, "00")) { handwriting100 })
    }

    @Test
    fun unsignedFilesMustBeAKnownRelease() {
        assertTrue(PluginTrust.isOfficial(emptyList()) { handwriting100 })
        assertFalse(PluginTrust.isOfficial(emptyList()) { "00" })
    }
}
