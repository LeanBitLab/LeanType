// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ClipboardHistoryLimitTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var dao: ClipboardDao

    @Before
    fun setup() {
        Settings.init(context)
        setLimit(null)
        dao = ClipboardDao.getInstance(context)!!
        dao.clear()
    }

    // above the retention slider's 120 minutes, so only the entry limit removes anything
    private fun setLimit(limit: Int?) {
        context.prefs().edit {
            putInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, 121)
            if (limit == null) remove(Settings.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES)
            else putInt(Settings.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES, limit)
        }
        Settings.getInstance().stopListener()
        Settings.getInstance().startListener()
        Settings.getInstance().onSharedPreferenceChanged(context.prefs(), Settings.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES)
        Settings.getInstance().loadSettings(context)
    }

    private fun add(count: Int) {
        val now = System.currentTimeMillis()
        for (i in 1..count) dao.addClip(now + i, false, "clip $i")
    }

    private fun texts() = dao.getClips().map { it.text }.toSet()

    @Test
    fun noLimitByDefault() {
        add(25)
        dao.clearOldClips(true)
        assertEquals(25, dao.count())
    }

    @Test
    fun keepsNewestUnpinnedAndAllPinned() {
        setLimit(10)
        dao.addClip(1, true, "pinned")
        add(13)
        assertEquals((4..13).map { "clip $it" }.toSet() + "pinned", texts())
    }

    @Test
    fun loweringTheLimitTrimsOnCleanup() {
        add(25)
        setLimit(20)
        dao.clearOldClips(true)
        assertEquals((6..25).map { "clip $it" }.toSet(), texts())
    }

    @Test
    fun waitsWhileTheClipboardIsShown() {
        setLimit(10)
        dao.listener = object : ClipboardDao.Listener {
            override fun onClipInserted(position: Int) {}
            override fun onClipsRemoved(removed: List<ClipboardHistoryEntry>) {}
            override fun onClipMoved(oldPosition: Int, newPosition: Int) {}
        }
        add(12)
        assertEquals(12, dao.count())
        dao.listener = null
        dao.clearOldClips(true)
        assertEquals(10, dao.count())
    }

    @Test
    fun undoKeepsAClipThatReusedTheId() {
        add(2)
        val deleted = dao.deleteClipById(dao.getClips().first { it.text == "clip 2" }.id)!!
        dao.addClip(System.currentTimeMillis() + 10, false, "newer")
        dao.restoreClip(deleted)
        assertEquals(setOf("clip 1", "clip 2", "newer"), texts())
        assertEquals(3, dao.getClips().map { it.id }.toSet().size)
    }
}
