// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.clipboard

import helium314.keyboard.latin.ClipboardHistoryEntry
import helium314.keyboard.latin.ClipboardHistoryManager
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class ClipboardAdapterTest {
    @Test fun `a deleted clip leaves the search results`() {
        val clips = listOf("one apple", "pear", "two apples").mapIndexed { i, text -> ClipboardHistoryEntry(i.toLong(), i.toLong(), false, text) }
        val manager = mock(ClipboardHistoryManager::class.java)
        `when`(manager.getClips()).thenReturn(clips)
        val adapter = ClipboardAdapter(mock(ClipboardLayoutParams::class.java), mock(OnKeyEventListener::class.java))
        adapter.clipboardHistoryManager = manager
        adapter.filter("Apple")
        assertEquals(listOf(clips[0], clips[2]), adapter.getAllClipEntries())
        `when`(manager.getClips()).thenReturn(clips.drop(1))
        adapter.showUndo(clips.take(1))
        assertEquals(listOf(clips[2]), adapter.getAllClipEntries())
        assertEquals(2, adapter.itemCount) // with the undo card
        adapter.filter("")
        assertEquals(clips.drop(1), adapter.getAllClipEntries())
    }
}
