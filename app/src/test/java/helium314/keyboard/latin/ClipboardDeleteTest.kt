// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.settings.Settings
import org.junit.runner.RunWith
import org.mockito.Mockito.never
import org.mockito.Mockito.spy
import org.mockito.Mockito.verify
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ClipboardDeleteTest {
    @Test fun `deleting a screenshot keeps unrelated copied text`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Settings.init(context)
        val dao = ClipboardDao.getInstance(context)!!
        dao.clear()
        dao.addClip(System.currentTimeMillis(), true, "[Screenshot]", "/nowhere/img_abc.jpg")
        val ime = Robolectric.buildService(LatinIME::class.java).create().get()
        val clipboard = ime.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val manager = ClipboardHistoryManager(ime)
        manager.onCreate()
        clipboard.setPrimaryClip(ClipData.newPlainText("", "keep me"))

        manager.deleteEntryById(dao.getClips().first { it.imageUri != null }.id)

        assertEquals("keep me", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    }

    // the system keeps the manager of a removed listener for a while, and with it a whole keyboard per keyboard switch
    @Test fun theListenerDoesNotLeadToTheService() {
        Settings.init(ApplicationProvider.getApplicationContext())
        val ime = spy(Robolectric.buildService(LatinIME::class.java).create().get())
        ClipboardHistoryManager(ime).onCreate()
        verify(ime, never()).getSystemService(Context.CLIPBOARD_SERVICE)
    }
}
