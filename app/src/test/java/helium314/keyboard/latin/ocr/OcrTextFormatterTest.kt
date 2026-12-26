// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ocr

import kotlin.test.Test
import kotlin.test.assertEquals

class OcrTextFormatterTest {
    private fun format(vararg lines: String) = OcrTextFormatter.formatLines(lines.toList(), keepLineBreaks = true,
        trimWhitespace = true, casing = "as_is", joinFormat = "newline", dehyphenate = true,
        normalizePunctuation = false, stripBullets = false, removeNoise = true)

    @Test fun joinsHyphenatedWordButKeepsDashes() {
        assertEquals(listOf("keyboard"), format("key-", "board"))
        assertEquals(listOf("Hello —", "world"), format("Hello —", "world"))
        assertEquals(listOf("1990 –", "2000"), format("1990 –", "2000"))
    }
}
