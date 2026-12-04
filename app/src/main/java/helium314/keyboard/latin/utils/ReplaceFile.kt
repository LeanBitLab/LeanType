// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import java.io.File

/**
 * Replaces [target] with what [write] puts there, and keeps it only if [verify] accepts it. Otherwise, also if one of
 * them throws, the previous file is back.
 */
fun replaceFile(target: File, write: (File) -> Unit, verify: () -> Boolean): Boolean {
    val previous = File(target.path + ".old")
    previous.delete()
    if (target.exists() && !target.renameTo(previous)) return false
    val success = try {
        write(target)
        verify()
    } catch (e: Throwable) {
        Log.e("replaceFile", "could not replace ${target.name}", e)
        false
    }
    if (success) previous.delete()
    else {
        target.delete()
        if (previous.exists()) previous.renameTo(target)
    }
    return success
}
