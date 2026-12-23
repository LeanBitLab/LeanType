// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import helium314.keyboard.latin.BuildConfig
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Plugins run inside the keyboard and see what is typed, so release builds only load official ones: signed with a
 * LeanBitLab key, or one of the old unsigned handwriting releases. Debug builds accept any, to test local builds.
 * A new signing key needs a keyboard release before plugins signed with it load.
 */
object PluginTrust {
    private const val TAG = "PluginTrust"
    private const val REJECTED_KEY = "not signed by LeanBitLab"
    private const val REJECTED_UNSIGNED = "not signed, and not a known release"

    // SHA-256 of the certificates of the plugin releases
    private val CERTIFICATES = setOf(
        "01cfc72120c539ec4cc846cd70d25f83e3fc694d8bdcd2211454a8c993c4f5a3", // CJK, GIF, translation
        "963156a08ca5dd16325f8f49fbd906f5ae16a51b2d0d08c6d68913c392105b4d", // handwriting, OCR, offline AI
        "6479a4c67f065eca12026910f7d48b6b1faf9d6f9ce3351852b97b3570bf51ab", // swipe
    )

    // SHA-256 of the handwriting plugin releases 1.0.0 to 1.0.6, which are not signed
    private val UNSIGNED_RELEASES = setOf(
        "7b666ed6f020561182529e30ce106b34ea977cc355bb54d66c9a4f8306f230ed",
        "264d2c1242cf0e9ae43d867370d0b01cb95ade0471b4ef8ec619bca2b6568338",
        "3565cb3d7e53180d25f8ad320efa43f2ce5fc29d891ee3fa3d4c2b2224a42edb",
        "5f7b96a7bf2dd7beb9cb4eae120819e3c73273cf326b500123fd492efb8ef807",
        "f626910eaea998788863a3462d657cfaeedd7e38e0f2672823371a01ea733792",
        "00e65a445922d11d5014a91e032f13cbdae2c538575140f4883627361bfe81a6",
        "75fd358279492ee82e07587ec73708c99a7f17f1402cb8a2c45a1df3c6abc1cc", // 1.0.6 arm64-v8a
        "ec6bc10d102ea77c90e5fa4c60dc773877ecaaadd18711e931407b1bb50709cb", // 1.0.6 armeabi-v7a
        "bb209cce3a870b14249d6bb6395136c961499127b7f64d57f8a48a5b804fac76", // 1.0.6 x86
        "0a4d7ee666c902d5bbd9a86b09eae7375b2af952c3237aa94bf7c27ecb6a111a", // 1.0.6 x86_64
    )

    // per file: loaders retry on every use, and reading a signature goes through the whole APK
    private val verdicts = ConcurrentHashMap<String, Boolean>()

    // loaders retry on every use, so each reason is shown once
    private val shown = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    /** Tells the user why a plugin is not used. Not translated: only self-built or tampered plugins get here. */
    fun showRejected(context: Context, plugin: String, reason: String) {
        Log.w(TAG, "rejected $plugin: $reason")
        if (!shown.add(plugin)) return
        val appContext = context.applicationContext
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(appContext, "Plugin rejected: $reason", Toast.LENGTH_LONG).show()
        }
    }

    /** Throws if [apk] is not an official plugin; call before extracting or loading anything of it. */
    fun require(context: Context, apk: File) =
        check(isTrusted(context, apk)) { "the plugin is not signed with a trusted key" }

    private fun isTrusted(context: Context, apk: File): Boolean {
        if (BuildConfig.DEBUG) return true
        val key = "${apk.path}:${apk.length()}:${apk.lastModified()}"
        verdicts[key]?.let {
            if (!it) showRejected(context, key, REJECTED_KEY)
            return it
        }
        // GET_SIGNING_CERTIFICATES needs Android 9, and several versions ignore it for an APK file that is not installed
        @Suppress("DEPRECATION")
        val certificates = context.packageManager
            .getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNATURES)
            ?.signatures.orEmpty().map { sha256(it.toByteArray()) }
        val trusted = isOfficial(certificates) { sha256(apk) }
        // without a certificate the file may just not have been readable this time, so check it again
        if (trusted || certificates.isNotEmpty()) verdicts[key] = trusted
        if (!trusted) showRejected(context, key, if (certificates.isEmpty()) REJECTED_UNSIGNED else REJECTED_KEY)
        return trusted
    }

    fun isOfficial(certificates: List<String>, fileHash: () -> String) =
        if (certificates.isEmpty()) fileHash() in UNSIGNED_RELEASES else certificates.all { it in CERTIFICATES }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
