// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.utils.NetworkUtils
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalHostTest {
    @Test fun serversOnTheNetworkAreLocal() {
        listOf("localhost", "nas", "server.local", "box.lan", "nas.fritz.box", "pi.home.arpa", "127.0.0.1", "10.1.2.3", "192.168.1.10",
            "172.16.0.1", "172.31.255.1", "100.100.1.1", "169.254.1.1", "::1", "[::1]", "fd12:3456::1", "fe80::1")
            .forEach { assertTrue(NetworkUtils.isLocalHost(it), it) }
    }

    @Test fun publicHostsAreNotLocal() {
        listOf("api.openai.com", "openrouter.ai", "api.mistral.ai.", "8.8.8.8", "172.32.0.1", "100.128.0.1",
            "192.169.1.1", "local.example.org", "192.168.1.10.example.org", "2606:4700::1", "fd.example.org",
            "3232235777", "0x7f000001", "evil.box", "")
            .forEach { assertFalse(NetworkUtils.isLocalHost(it), it) }
    }
}
