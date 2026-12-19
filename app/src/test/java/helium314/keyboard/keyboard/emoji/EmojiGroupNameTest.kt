// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class EmojiGroupNameTest {
    private val groups = listOf(
        "Classic", "Smiling", "Love", "Hugging", "Cheering", "Flexing", "Animals", "Surprise", "Worried", "Crying",
        "Look of Disapproval", "Pointing", "Dancing", "Shruggie", "Table Flip",
        "Math & Logic", "Fractions & Scripts", "Arrows & Pointers", "Greek & Letterlike", "Currencies",
        "Geometric & Shapes", "Box & Block", "Typographic & Marks", "Enclosed & Badges"
    )

    @Test fun everyKnownGroupHasASymbol() {
        groups.forEach { assertNotEquals("no symbol for $it", it, EmojiCategory.getEmoticonGroupDisplayName(it)) }
    }

    @Test fun symbolsAreDistinct() {
        assertEquals(groups.size, groups.map { EmojiCategory.getEmoticonGroupDisplayName(it) }.toSet().size)
    }

    @Test fun unknownGroupKeepsItsName() {
        assertEquals("My own group", EmojiCategory.getEmoticonGroupDisplayName("My own group"))
    }
}
