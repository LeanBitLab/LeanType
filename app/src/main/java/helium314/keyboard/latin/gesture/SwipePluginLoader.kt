// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.gesture

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dalvik.system.DexClassLoader
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.utils.Log
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Loads the swipe engine and its model from the companion APK (LeanType swipe plugin), so neither is part of the
 * keyboard's own size. The APK is copied to private storage, its library and model are unpacked next to it, and the
 * entry class is loaded in this process.
 */
object SwipePluginLoader {
    private const val TAG = "SwipePluginLoader"
    private const val APK_NAME = "swipe_plugin.apk"
    private const val ENTRY_CLASS = "com.leanbitlab.leantype.swipe.plugin.SwipeEngineImpl"
    private const val INTERFACE_VERSION = 1
    private const val MODEL_ENTRY = "assets/swipe-model.bin"

    // SHA-256 of the certificates the plugin may be signed with. Debug builds accept any, to test local plugin builds.
    private val TRUSTED_CERTIFICATES = setOf("6479a4c67f065eca12026910f7d48b6b1faf9d6f9ce3351852b97b3570bf51ab")

    private var engine: ISwipeEngine? = null
    private var loadedStamp = 0L
    private var classLoader: ClassLoader? = null // one native library path per loader: keep it across reloads
    private var classLoaderDir: String? = null

    private fun apkFile(context: Context) = File(context.applicationContext.filesDir, APK_NAME)

    fun isInstalled(context: Context) = apkFile(context).let { it.exists() && it.length() > 0 }

    fun version(context: Context): String? = runCatching {
        context.packageManager.getPackageArchiveInfo(apkFile(context).absolutePath, 0)?.versionName
    }.getOrNull()

    /** Model unpacked from the plugin, or null when no plugin is loaded. */
    fun modelPath(context: Context): String? =
        File(libDir(context), "swipe-model.bin").takeIf { it.exists() }?.absolutePath

    private fun libDir(context: Context) =
        File(context.applicationContext.noBackupFilesDir, "swipe_plugin_${apkFile(context).lastModified()}")

    /** The engine of the installed plugin, or null if there is none or it can't be loaded. */
    @Synchronized
    fun getEngine(context: Context): ISwipeEngine? {
        val apk = apkFile(context)
        if (!apk.exists()) return null.also { engine = null }
        if (engine != null && loadedStamp == apk.lastModified()) return engine
        engine = null
        return try {
            check(isTrusted(context, apk)) { "the plugin is not signed with a trusted key" }
            val dir = unpack(context, apk)
            val loader = classLoader?.takeIf { classLoaderDir == dir.absolutePath }
                ?: DexClassLoader(apk.absolutePath, context.codeCacheDir.absolutePath, dir.absolutePath, context.classLoader)
                    .also { classLoader = it; classLoaderDir = dir.absolutePath }
            val loaded = loader.loadClass(ENTRY_CLASS).getDeclaredConstructor().newInstance() as ISwipeEngine
            check(loaded.getInterfaceVersion() == INTERFACE_VERSION) { "the plugin does not match this keyboard" }
            loadedStamp = apk.lastModified()
            engine = loaded
            loaded
        } catch (e: Throwable) {
            Log.e(TAG, "could not load the swipe plugin", e)
            null
        }
    }

    /** Takes over [file] as the plugin if it loads, and deletes it otherwise. */
    @Synchronized
    fun install(context: Context, file: File): Boolean {
        val target = apkFile(context)
        val old = target.takeIf { it.exists() }?.readBytes()
        target.setWritable(true)
        // an APK must be read-only before it is loaded (Android 14)
        file.copyTo(target, overwrite = true)
        target.setReadOnly()
        file.delete()
        engine = null
        val ok = getEngine(context) != null
        if (!ok) {
            target.setWritable(true)
            if (old != null) target.writeBytes(old).also { target.setReadOnly() } else target.delete()
            engine = null
        }
        return ok
    }

    @Synchronized
    fun remove(context: Context) {
        engine = null
        classLoader = null
        classLoaderDir = null
        apkFile(context).apply { setWritable(true); delete() }
        context.applicationContext.noBackupFilesDir.listFiles { f -> f.name.startsWith("swipe_plugin_") }
            ?.forEach { it.deleteRecursively() }
    }

    private fun isTrusted(context: Context, apk: File): Boolean {
        if (BuildConfig.DEBUG) return true
        // GET_SIGNING_CERTIFICATES needs Android 9, and several versions ignore it for an APK file that is not installed
        @Suppress("DEPRECATION")
        val signers = context.packageManager.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNATURES)
            ?.signatures ?: return false
        return signers.isNotEmpty() && signers.all {
            MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) } in TRUSTED_CERTIFICATES
        }
    }

    /** Unpacks the arm64 library and the model, returns the directory holding them. */
    private fun unpack(context: Context, apk: File): File {
        val dir = libDir(context)
        dir.parentFile?.listFiles { f -> f.name.startsWith("swipe_plugin_") && f != dir }?.forEach { it.deleteRecursively() }
        dir.mkdirs()
        ZipFile(apk).use { zip ->
            val abi = Build.SUPPORTED_64_BIT_ABIS.firstOrNull { zip.getEntry("lib/$it/libjni_swipe.so") != null }
                ?: error("the plugin has no library for this device")
            for ((name, entry) in listOf("libjni_swipe.so" to "lib/$abi/libjni_swipe.so", "swipe-model.bin" to MODEL_ENTRY)) {
                val out = File(dir, name)
                val e = zip.getEntry(entry) ?: error("missing $entry")
                if (out.exists() && out.length() == e.size) continue
                out.delete()
                zip.getInputStream(e).use { input -> out.outputStream().use { input.copyTo(it) } }
                out.setReadable(true, false)
                if (name.endsWith(".so")) out.setExecutable(true, false)
                out.setReadOnly()
            }
        }
        return dir
    }
}
