// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.Context
import android.os.Build
import android.os.Process
import java.io.File
import java.util.zip.ZipFile

/** ABIs this process can load native libraries for: a 32-bit library crashes a 64-bit process (and the reverse) */
fun processAbis(): Array<String> = if (Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS else Build.SUPPORTED_32_BIT_ABIS

/**
 * The ABI to take from a plugin with the zip entries [names]: null if it has no libraries. Throws if it has some,
 * but none for this process: it would load, and crash the keyboard when the library is first used.
 */
fun pluginAbi(names: List<String>, abis: Array<String> = processAbis()): String? {
    val libs = names.filter { it.startsWith("lib/") && it.endsWith(".so") }
    if (libs.isEmpty()) return null
    return checkNotNull(abis.firstOrNull { abi -> libs.any { it.startsWith("lib/$abi/") } }) {
        "no library for this device, use the ${abis.firstOrNull()} file"
    }
}

/** Unpacks the libraries of the plugin [apk] into [outputDir], see [pluginAbi] */
fun extractPluginLibs(context: Context, apk: File, outputDir: File) {
    ZipFile(apk).use { zip ->
        val entries = zip.entries().asSequence().toList()
        val abi = try {
            pluginAbi(entries.map { it.name })
        } catch (e: IllegalStateException) {
            PluginTrust.showRejected(context, "${apk.path}:abi:${apk.lastModified()}", e.message.orEmpty())
            throw e
        } ?: return
        outputDir.mkdirs()
        for (entry in entries) {
            if (!entry.name.startsWith("lib/$abi/") || !entry.name.endsWith(".so")) continue
            val out = File(outputDir, entry.name.substringAfterLast('/')) // no path from the archive
            if (out.exists() && out.length() == entry.size) continue
            out.delete()
            zip.getInputStream(entry).use { input -> out.outputStream().use { input.copyTo(it) } }
            out.setReadable(true, false)
            out.setExecutable(true, false)
            out.setReadOnly()
        }
    }
}
