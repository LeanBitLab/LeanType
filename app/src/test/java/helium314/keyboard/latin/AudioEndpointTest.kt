// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.utils.NetworkUtils
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AudioEndpointTest {
    @Test fun audioStaysOnTheConfiguredServer() {
        val expected = "https://host/v1/audio/transcriptions"
        assertEquals(expected, NetworkUtils.audioEndpointFor("https://host/v1/chat/completions"))
        assertEquals(expected, NetworkUtils.audioEndpointFor("https://host/v1/"))
        assertNull(NetworkUtils.audioEndpointFor("https://host/api/chat"))
    }
}
