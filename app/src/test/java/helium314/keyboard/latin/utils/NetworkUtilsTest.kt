// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URL

class NetworkUtilsTest {
    @Test(timeout = 10000) fun `a download from a server that does not answer ends`() {
        // connections are accepted by the system, but nothing is ever sent
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val url = URL("http://127.0.0.1:${server.localPort}/plugin.apk")
            assertThrows(SocketTimeoutException::class.java) { NetworkUtils.openDownload(url, readTimeoutMs = 200).responseCode }
        }
    }

    @Test fun `downloads have timeouts by default`() {
        val connection = NetworkUtils.openDownload(URL("https://example.com"))
        assertEquals(15000, connection.connectTimeout)
        assertEquals(30000, connection.readTimeout)
    }
}
