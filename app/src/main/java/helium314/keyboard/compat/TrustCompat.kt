// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.compat

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.Log
import java.io.InputStream
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Android 6 does not know the Let's Encrypt roots, so downloads from GitHub and Codeberg fail there.
 * Android 7 and newer get them from network_security_config.xml, which Android 6 ignores.
 */
fun trustLetsEncryptOnAndroid6(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) return
    try {
        val roots = context.resources.openRawResource(R.raw.lets_encrypt_roots).use { trustManagerFor(it) }
        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, arrayOf(ExtraRootsTrustManager(trustManager(null), roots)), null)
        HttpsURLConnection.setDefaultSSLSocketFactory(sslContext.socketFactory)
    } catch (e: GeneralSecurityException) {
        // the system's own checks stay in place: some downloads fail, but the keyboard has to start
        Log.e("TrustCompat", "could not add the Let's Encrypt roots", e)
    }
}

/** Accepts only chains that end in one of the certificates in [pem]. */
internal fun trustManagerFor(pem: InputStream): X509TrustManager {
    val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) }
    CertificateFactory.getInstance("X.509").generateCertificates(pem)
        .forEachIndexed { i, certificate -> keyStore.setCertificateEntry("root$i", certificate) }
    return trustManager(keyStore)
}

/** null means the system's certificates */
private fun trustManager(keyStore: KeyStore?): X509TrustManager =
    TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        .apply { init(keyStore) }
        .trustManagers.filterIsInstance<X509TrustManager>().first()

/** A server has to pass the full check of [system] or of [extra]. */
@SuppressLint("CustomX509TrustManager") // only combines two real trust managers
internal class ExtraRootsTrustManager(
    private val system: X509TrustManager,
    private val extra: X509TrustManager,
) : X509TrustManager {
    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        try {
            system.checkServerTrusted(chain, authType)
        } catch (e: CertificateException) {
            try {
                extra.checkServerTrusted(chain, authType)
            } catch (_: CertificateException) {
                throw e
            }
        }
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
        system.checkClientTrusted(chain, authType)

    override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers + extra.acceptedIssuers
}
