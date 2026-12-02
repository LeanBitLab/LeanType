// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import helium314.keyboard.settings.screens.dictionaryRank
import kotlin.test.Test
import kotlin.test.assertEquals

class DictionaryOrderTest {
    @Test fun mainComesBeforeEmojiBeforeOthers() {
        val names = listOf("emoji_en.dict", "addon_user.dict", "main.dict")
        assertEquals(listOf("main.dict", "emoji_en.dict", "addon_user.dict"), names.sortedBy { dictionaryRank(it) })
    }
}
