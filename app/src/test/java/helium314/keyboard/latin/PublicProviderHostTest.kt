// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.utils.NetworkUtils
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PublicProviderHostTest {
    @Test fun onlyBuiltInProvidersAreAlwaysChecked() {
        assertTrue(NetworkUtils.isPublicProviderHost("API.OpenAI.com."))
        assertTrue(NetworkUtils.isPublicProviderHost("api.groq.com"))
        assertFalse(NetworkUtils.isPublicProviderHost("192.168.1.10"))
        assertFalse(NetworkUtils.isPublicProviderHost("api.openai.com.example.org"))
    }
}
