// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.event

import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HangulCombinerTest {
    private val combiner = HangulCombiner()

    private fun type(codePoint: Int) =
        combiner.processEvent(null, Event.createSoftwareKeypressEvent(codePoint, 0, 0, 0, 0, false))

    private fun delete() =
        combiner.processEvent(null, Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, KeyCode.DELETE, 0, 0, 0, false))

    @Test fun emojiIsKeptAndDeletedWhole() {
        "가".forEach { type(it.code) }
        type(0x1F600)
        assertEquals("가😀", combiner.combiningStateFeedback.toString())
        delete()
        assertEquals("가", combiner.combiningStateFeedback.toString())
    }

    @Test fun loneEmojiIsDeletedWhole() {
        type(0x1F600)
        delete()
        assertEquals("", combiner.combiningStateFeedback.toString())
    }
}
