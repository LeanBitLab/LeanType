// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.ai.chatParams
import kotlin.test.Test
import kotlin.test.assertEquals

class ChatParamsTest {
    @Test fun `the instruction is the system message and the text the user message`() {
        val params = chatParams(" Fix this. ", "he go", false)
        assertEquals("Fix this.", params["chat_system"])
        assertEquals("he go", params["chat_user"])
        assertEquals(false, params["enable_thinking"])
    }

    @Test fun `a placeholder or a missing text leaves only a user message`() {
        assertEquals("Shorten he go now", chatParams("Shorten {text} now", "he go", true)["chat_user"])
        assertEquals(null, chatParams("Shorten {text} now", "he go", true)["chat_system"])
        assertEquals("Tell a joke", chatParams("Tell a joke ", "", false)["chat_user"])
        assertEquals(null, chatParams("Tell a joke ", "", false)["chat_system"])
    }
}
