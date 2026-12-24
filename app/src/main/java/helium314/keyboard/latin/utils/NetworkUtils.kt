// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.HttpURLConnection
import java.net.NetworkInterface
import java.net.URL

object NetworkUtils {
    private const val TAG = "NetworkUtils"

    /** Without timeouts a server that stops answering would keep a download waiting forever. The read timeout is per read, not in total. */
    fun openDownload(url: URL, connectTimeoutMs: Int = 15000, readTimeoutMs: Int = 30000): HttpURLConnection =
        (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
        }

    fun isNetworkAvailable(context: Context): Boolean {
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm != null) {
                val network = cm.activeNetwork
                if (network != null) {
                    val capabilities = cm.getNetworkCapabilities(network)
                    if (capabilities != null) {
                        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    }
                }
                return false
            }
        } catch (e: Throwable) {
            Log.w(TAG, "ConnectivityManager check failed", e)
        }

        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return true
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()
                if (name.startsWith("dummy") || name.startsWith("bond") || name.startsWith("sit") || name.startsWith("ip_vti")) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && !addr.isLinkLocalAddress && !addr.isAnyLocalAddress) {
                        return true
                    }
                }
            }
            return false
        } catch (e: Throwable) {
            Log.w(TAG, "NetworkInterface check failed", e)
        }

        return true
    }

    /** The transcription address of the server with this chat endpoint, or null if it can't be told. */
    fun audioEndpointFor(endpoint: String): String? = when {
        "/chat/completions" in endpoint -> endpoint.replace("/chat/completions", "/audio/transcriptions")
        endpoint.trimEnd('/').endsWith("/v1") -> endpoint.trimEnd('/') + "/audio/transcriptions"
        else -> null
    }

    /**
     * A server on this device or network: only there may certificate errors be ignored. A public host with a
     * self-signed certificate needs its CA installed on the device, user certificates are trusted.
     */
    fun isLocalHost(host: String): Boolean {
        val name = host.trim('[', ']').trimEnd('.').lowercase()
        if (':' in name) // IPv6: loopback, unique local, link local
            return name == "::1" || Regex("^(f[cd][0-9a-f]{2}|fe[89ab][0-9a-f]):.*").matches(name)
        val ip = name.split('.').mapNotNull { it.toIntOrNull()?.takeIf { n -> n in 0..255 } }
        if (ip.size == 4 && name.count { it == '.' } == 3) {
            val (a, b) = ip
            // 100.64/10 is what VPNs like Tailscale hand out
            return a == 10 || a == 127 || (a == 192 && b == 168) || (a == 172 && b in 16..31)
                || (a == 169 && b == 254) || (a == 100 && b in 64..127)
        }
        // a single word is a LAN name, but not a number, which would be an IP address written differently
        if ('.' !in name) return name.isNotEmpty() && !name[0].isDigit()
        return listOf(".local", ".lan", ".home", ".home.arpa", ".internal", ".fritz.box").any { name.endsWith(it) }
    }
}
