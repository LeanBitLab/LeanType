// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.dictionary

import helium314.keyboard.latin.utils.ChecksumCalculator
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import helium314.keyboard.latin.utils.Log
import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * Installs a v403 dictionary pack (zip with the dictionary files at its root) as the directory [localeDir]/[name].
 * Order: sha256 of the zip, safe unzip into [stagingRoot] (must be on the same filesystem as [localeDir], and not inside the dicts folder),
 * [validate] on the staged directory, then swap. An existing install is only replaced once the new one is complete and valid.
 */
object DictPackInstaller {
    private const val TAG = "DictPackInstaller"
    const val NGRAM_DICT = "ngram.dict"
    private const val PACK_EMOJI_DICT = "emoji.dict"
    // the type of a dictionary file is its name up to the first "_"
    const val EMOJI_DICT = "emoji_leantype.dict"
    private const val MAX_ENTRIES = 16
    private const val MAX_UNPACKED_BYTES = 64L shl 20

    /**
     * Installs a pack unpacked by [unpackLanguagePack] into [localeDir]. Next-word data of an earlier pack is removed
     * if this one has none. Returns the installed main dictionary, or null if it could not be installed.
     */
    fun installLanguagePack(main: File, localeDir: File): File? {
        val ngram = File(main.parentFile, NGRAM_DICT)
        val backup = File(main.parentFile, "old")
        val target = File(localeDir, MainDictChoice.LEANTYPE)
        if (!replace(main, target, backup)) return null
        backup.deleteRecursively()
        val ngramTarget = File(localeDir, NGRAM_DICT)
        if (ngram.isDirectory) replace(ngram, ngramTarget, backup) else ngramTarget.deleteRecursively()
        backup.deleteRecursively()
        // an emoji dictionary the user added stays the one in use
        val emoji = File(main.parentFile, PACK_EMOJI_DICT)
        val emojiTarget = File(localeDir, EMOJI_DICT)
        val userEmoji = localeDir.listFiles().orEmpty().any { it.name.startsWith("emoji_") && it.name != EMOJI_DICT }
        if (emoji.isFile && !userEmoji) replace(emoji, emojiTarget, backup) else emojiTarget.delete()
        backup.deleteRecursively()
        return target
    }

    /** Moves [staged] to [target]; an existing target is moved to [backup] first and put back if the move fails. */
    fun replace(staged: File, target: File, backup: File): Boolean {
        target.parentFile?.mkdirs()
        val hadOld = target.exists()
        if (hadOld && !target.renameTo(backup)) return false
        if (staged.renameTo(target)) return true
        if (hadOld) backup.renameTo(target) // put the old pack back
        return false
    }

    /**
     * Unpacks a language zip (main.dict, and optionally emoji.dict and the next-word files ngram.dict.header + ngram.dict.body) into [dir].
     * Returns the main dictionary, with the next-word files moved into the directory [NGRAM_DICT] beside it, or null if
     * this is not such a zip.
     */
    fun unpackLanguagePack(zip: File, dir: File): File? {
        dir.deleteRecursively()
        dir.mkdirs()
        val main = File(dir, DictionaryInfoUtils.MAIN_DICT_FILE_NAME)
        val ok = runCatching { unzipSafe(zip, dir) }.getOrDefault(false) && main.isFile
        val parts = listOf("header", "body").map { File(dir, "$NGRAM_DICT.$it") }
        if (!ok || parts.count { it.isFile } == 1) {
            dir.deleteRecursively()
            return null
        }
        if (parts.all { it.isFile }) {
            val ngramDir = File(dir, NGRAM_DICT).apply { mkdirs() }
            parts.forEach { it.renameTo(File(ngramDir, it.name)) }
        }
        return main
    }

    fun isZip(file: File) = file.inputStream().use { it.read() == 'P'.code && it.read() == 'K'.code }

    // flat files only: no sub-directories, no path tricks, bounded size and count
    private fun unzipSafe(zip: File, dir: File): Boolean {
        var count = 0
        var total = 0L
        ZipInputStream(zip.inputStream().buffered()).use { zin ->
            while (true) {
                val entry = zin.nextEntry ?: break
                val entryName = entry.name
                if (entry.isDirectory || ++count > MAX_ENTRIES || entryName.any { it == '/' || it == '\\' } || entryName.startsWith(".")) {
                    Log.e(TAG, "rejected zip entry $entryName")
                    return false
                }
                File(dir, entryName).outputStream().use { out ->
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = zin.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_UNPACKED_BYTES) return false
                        out.write(buf, 0, n)
                    }
                }
            }
        }
        return count > 0
    }
}
