// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.compat

import java.io.File
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TrustCompatTest {
    private val rootsPem = File("src/main/res/raw/lets_encrypt_roots.pem").readText()
    private val roots = certificates(rootsPem)
    private val unknown = certificates(UNKNOWN_CA).single()

    private fun certificates(pem: String) = CertificateFactory.getInstance("X.509")
        .generateCertificates(pem.byteInputStream()).map { it as X509Certificate }

    private fun X509Certificate.isTrustedBy(system: String, extra: String) =
        ExtraRootsTrustManager(trustManagerFor(system.byteInputStream()), trustManagerFor(extra.byteInputStream()))
            .checkServerTrusted(arrayOf(this), "ECDHE_RSA")

    @Test fun containsBothLetsEncryptRoots() = assertEquals(
        listOf("ISRG Root X1", "ISRG Root X2"),
        roots.map { it.subjectX500Principal.name.substringAfter("CN=").substringBefore(",") }
    )

    @Test fun acceptsWhatTheSystemOrTheExtraRootsTrust() {
        roots.forEach { it.isTrustedBy(system = UNKNOWN_CA, extra = rootsPem) }
        unknown.isTrustedBy(system = UNKNOWN_CA, extra = rootsPem)
    }

    @Test fun rejectsWhatNeitherTrusts() {
        assertFailsWith<CertificateException> { unknown.isTrustedBy(system = rootsPem, extra = rootsPem) }
        assertFailsWith<CertificateException> { roots[0].isTrustedBy(system = UNKNOWN_CA, extra = UNKNOWN_CA) }
    }

    @Test fun networkConfigsDifferOnlyInTheExtraRoots() {
        fun rules(dir: String) = File("src/main/res/$dir/network_security_config.xml").readText()
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            .lines().map { it.trim() }.filter { it.isNotEmpty() }
        val extraRoots = "<certificates src=\"@raw/lets_encrypt_roots\" />"
        assertEquals(2, rules("xml").count { it == extraRoots })
        assertEquals(rules("xml-v26"), rules("xml").filter { it != extraRoots })
    }
}

private const val UNKNOWN_CA = """-----BEGIN CERTIFICATE-----
MIIBizCCATGgAwIBAgIUVd3q7L69GQmLL+1C30pJPJ1Tm98wCgYIKoZIzj0EAwIw
GjEYMBYGA1UEAwwPVW5rbm93biB0ZXN0IENBMCAXDTI2MTIyMzExMjExNFoYDzIx
MjYxMTI5MTEyMTE0WjAaMRgwFgYDVQQDDA9Vbmtub3duIHRlc3QgQ0EwWTATBgcq
hkjOPQIBBggqhkjOPQMBBwNCAASLxzQ/4phrzH72E15GDRhetiOr9HS7Eax6tdsl
qlMLL/HEMSAKVu4ywYnBxbdoQ2fC4fJAjmfdZU/DJVdtXu4uo1MwUTAdBgNVHQ4E
FgQUo6RXVX9bej6vX5e3t7XsLwf0SQowHwYDVR0jBBgwFoAUo6RXVX9bej6vX5e3
t7XsLwf0SQowDwYDVR0TAQH/BAUwAwEB/zAKBggqhkjOPQQDAgNIADBFAiB+Dbna
4vxVVLcHYOA8JlXzhJpPog7LS3GsaSVLrc+ltgIhAKblFM6Fzosg1cEk2728JqjE
adLXJWsOxnjv5fkAPXf6
-----END CERTIFICATE-----"""
