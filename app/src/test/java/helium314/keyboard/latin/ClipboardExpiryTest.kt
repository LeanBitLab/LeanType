// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ClipboardExpiryTest {
    private lateinit var dao: ClipboardDao
    private lateinit var clipboard: ClipboardManager
    private lateinit var manager: ClipboardHistoryManager

    @BeforeTest fun setUp() = setUp(retentionMinutes = 5)

    private fun setUp(retentionMinutes: Int?, historyEnabled: Boolean = true) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.prefs().edit(commit = true) {
            if (retentionMinutes == null) remove(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME)
            else putInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, retentionMinutes)
            putBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, historyEnabled)
        }
        Settings.init(context)
        dao = ClipboardDao.getInstance(context)!!
        dao.clear()
        val ime = Robolectric.buildService(LatinIME::class.java).create().get()
        clipboard = ime.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager = ClipboardHistoryManager(ime)
        manager.onCreate()
    }

    private fun copy(text: String, minutesAgo: Int) {
        clipboard.setPrimaryClip(ClipData.newPlainText("", text))
        setAge(minutesAgo)
        assertEquals(text, content()) // the clip and its age have to arrive, or the tests below prove nothing
        assertEquals(minutesAgo.toLong(), (System.currentTimeMillis() - clipboard.primaryClipDescription!!.timestamp) / 60_000L)
    }

    // after copying, because that sets the time
    private fun setAge(minutes: Int) {
        ClipDescription::class.java.getDeclaredMethod("setTimestamp", Long::class.java)
            .invoke(clipboard.primaryClipDescription, System.currentTimeMillis() - minutes * 60_000L)
    }

    private fun content() = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty()

    @Test fun `an expired clip can't be pasted any more`() {
        copy("old", minutesAgo = 6)
        manager.onStartInputView()
        assertEquals("", content())
    }

    @Test fun `a clip expires while the keyboard stays open`() {
        copy("recent", minutesAgo = 4)
        manager.onStartInputView()
        assertEquals("recent", content())
        // the clip gets older by the real clock, the timer runs on the looper clock
        setAge(5)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(61))
        assertEquals("", content())
    }

    @Test fun `a pinned clip stays`() {
        dao.addClip(System.currentTimeMillis(), true, "pinned")
        copy("pinned", minutesAgo = 6)
        manager.onStartInputView()
        assertEquals("pinned", content())
    }

    @Test fun `with the default limit the clip stays`() {
        setUp(retentionMinutes = null)
        copy("old", minutesAgo = 60)
        manager.onStartInputView()
        assertEquals("old", content())
    }

    @Test fun `without a limit the clip stays`() {
        setUp(retentionMinutes = 121)
        copy("old", minutesAgo = 6000)
        manager.onStartInputView()
        assertEquals("old", content())
    }

    @Test fun `without clipboard history the clip stays`() {
        setUp(retentionMinutes = 5, historyEnabled = false)
        copy("old", minutesAgo = 6)
        manager.onStartInputView()
        assertEquals("old", content())
    }
}
