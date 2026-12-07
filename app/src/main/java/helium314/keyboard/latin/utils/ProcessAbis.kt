// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.os.Build
import android.os.Process

/** ABIs this process can load native libraries for: a 32-bit library crashes a 64-bit process (and the reverse) */
fun processAbis(): Array<String> = if (Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS else Build.SUPPORTED_32_BIT_ABIS
