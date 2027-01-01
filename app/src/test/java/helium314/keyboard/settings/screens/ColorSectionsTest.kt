// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import helium314.keyboard.latin.common.ColorType
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorSectionsTest {
    @Test fun everyColorTypeIsInAShownSection() {
        ColorType.entries.forEach { assertTrue("${it.name} has no section in the list", it.section() in colorSections) }
    }

    @Test fun pressedKeysAndFlickLabelsHaveSeparateColors() {
        assertTrue(ColorType.PRESSED_KEY_BACKGROUND in additionalColorTypes)
        assertTrue(ColorType.PRESSED_FUNCTIONAL_KEY_BACKGROUND in additionalColorTypes)
        assertTrue(ColorType.SWIPE_KEY_LETTERS_AND_DIGITS in additionalColorTypes)
        assertTrue(ColorType.SWIPE_KEY_SYMBOLS in additionalColorTypes)
    }

    @Test fun everyMainColorIsInAShownSection() {
        colorPrefsAndResIds.forEach { assertTrue("${it.first} has no section", mainColorSection(it.first) in colorSections) }
    }

    @Test fun exportWithOnlyMainColorsStaysReadableAndKeepsTheOldFormat() {
        val old = """{"name":"t","moreColors":1,"colors":{"accent":{"first":5,"second":false}}}"""
        val read = Json.decodeFromString<SaveThoseColors>(old)
        assertEquals(emptyMap<String, Int>(), read.allColors)
        assertEquals(old, Json.encodeToString(read))
    }

    @Test fun exportKeepsMainAndOtherColorsTogether() {
        val mixed = SaveThoseColors("t", 2, mapOf("accent" to (5 to false)), mapOf("KEY_TEXT" to 7))
        assertEquals(mixed, Json.decodeFromString<SaveThoseColors>(Json.encodeToString(mixed)))
    }
}
