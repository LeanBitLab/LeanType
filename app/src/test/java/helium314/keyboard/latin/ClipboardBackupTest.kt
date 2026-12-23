// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.database.Database
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ClipboardBackupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val copy = context.getDatabasePath(Database.NAME + "_restored")
    private lateinit var dao: ClipboardDao

    @Before fun setup() {
        context.prefs().edit {
            putInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, 10)
            putInt(Settings.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES, 10)
        }
        Settings.init(context)
        Settings.getInstance().onSharedPreferenceChanged(context.prefs(), null)
        Settings.getInstance().loadSettings(context)
        dao = ClipboardDao.getInstance(context)!!
    }

    @After fun close() {
        ClipboardDao.closeInstance()
        Database.closeInstance()
    }

    private fun textsIn(file: File) = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
        db.rawQuery("SELECT TEXT FROM CLIPBOARD ORDER BY ID", null).use { generateSequence { if (it.moveToNext()) it.getString(0) else null }.toList() }
    }

    @Test fun `a backup has the clips that are still in the write-ahead log`() {
        Database.getInstance(context).setWriteAheadLoggingEnabled(true)
        dao.addClip(System.currentTimeMillis(), false, "recent")
        ClipboardDao.copyDatabase(context, copy)
        assertEquals(listOf("recent"), textsIn(copy))
    }

    @Test fun `restoring keeps old clips and more than the current limit`() {
        for (i in 1L..15L) dao.addClip(i, false, "clip $i", cleanUp = false)
        ClipboardDao.copyDatabase(context, copy)
        Database.copyFromDb(copy, context)
        assertEquals(15, dao.count())
    }

    @Test fun `restored image clips point to the files of this app`() {
        val foreign = "/data/user/0/another.app/files/clipboard_images/img_1a.jpg"
        dao.addClip(1, true, "[Image]", foreign, cleanUp = false)
        dao.addClip(2, true, "[Image]", "/somewhere/else.jpg", cleanUp = false)
        ClipboardDao.copyDatabase(context, copy)
        Database.copyFromDb(copy, context)
        assertEquals(setOf(File(context.filesDir, "clipboard_images/img_1a.jpg").absolutePath, "/somewhere/else.jpg"),
            dao.getClips().map { it.imageUri }.toSet())
    }
}
