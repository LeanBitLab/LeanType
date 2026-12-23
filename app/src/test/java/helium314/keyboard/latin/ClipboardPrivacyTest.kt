// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.MatrixCursor
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.view.ContextThemeWrapper
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.leanbitlab.leantype.gif.GifItem
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.gif.GifRecentManager
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ExecutorUtils
import helium314.keyboard.latin.utils.ScriptUtils
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowEnvironment
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28]) // Robolectric has no storage volumes for newer versions
class ClipboardPrivacyTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var dao: ClipboardDao
    private lateinit var ime: LatinIME
    private lateinit var clipboard: ClipboardManager
    private lateinit var manager: ClipboardHistoryManager
    private val executor = Executors.newSingleThreadScheduledExecutor() // one thread, so that a test can wait for all work

    @BeforeTest fun setUp() {
        shadowOf(RuntimeEnvironment.getApplication())
            .grantPermissions("${BuildConfig.APPLICATION_ID}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        ExecutorUtils.setExecutorServiceForTests(executor)
        context.prefs().edit(commit = true) { clear() } // kept between tests
        Settings.init(context)
        dao = ClipboardDao.getInstance(context)!!
        dao.clear()
        ime = Robolectric.buildService(LatinIME::class.java).create().get()
        clipboard = ime.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager = ClipboardHistoryManager(ime)
    }

    @AfterTest fun tearDown() {
        ExecutorUtils.setExecutorServiceForTests(null)
        executor.shutdown()
    }

    // the short overload does nothing once settings are loaded
    private fun reloadSettings() = Settings.getInstance()
        .loadSettings(context, Locale.ENGLISH, InputAttributes(EditorInfo(), false, context.packageName), ScriptUtils.SCRIPT_LATIN)

    // -------- dismissed text --------

    private fun copy(text: String) {
        clipboard.setPrimaryClip(ClipData.newPlainText("", text))
        // Robolectric uses the time since boot, which is too old for a suggestion
        ClipDescription::class.java.getDeclaredMethod("setTimestamp", Long::class.java)
            .invoke(clipboard.primaryClipDescription, System.currentTimeMillis())
    }

    private fun textSuggestion(): View? {
        val editor = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        return manager.getClipboardSuggestionView(editor, FrameLayout(ContextThemeWrapper(ime, R.style.platformActivityTheme)))
    }

    @Test fun `a dismissed clip stays hidden and its text is not stored`() {
        context.prefs().edit { putBoolean(Settings.PREF_SUGGEST_CLIPBOARD_CONTENT, true) }
        reloadSettings()
        manager.onCreate()
        copy("hunter2")
        assertNotNull(textSuggestion()).findViewById<View>(R.id.clipboard_suggestion_close).performClick()

        assertFalse(context.prefs().all.values.any { "hunter2" in it.toString() })
        manager.onStartInputView()
        assertNull(textSuggestion())

        copy("other")
        assertNotNull(textSuggestion())
    }

    @Test fun `text stored by an older version is removed`() {
        context.prefs().edit { putString("last_dismissed_clipboard_text", "hunter2") }
        manager.onCreate()
        assertFalse(context.prefs().contains("last_dismissed_clipboard_text"))
    }

    // -------- screenshots --------

    private class Image(val id: Long, val name: String, val folder: String, val secondsAgo: Long)

    class FakeMediaStore : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<String>?, s: String?, a: Array<String>?, o: String?) =
            MatrixCursor(projection!!).apply {
                images.sortedBy { it.secondsAgo }.forEach { image ->
                    addRow(projection.map {
                        when (it) {
                            MediaStore.Images.Media._ID -> image.id
                            MediaStore.Images.Media.DISPLAY_NAME -> image.name
                            MediaStore.Images.Media.DATA -> "/storage/emulated/0/" + image.folder + image.name
                            else -> System.currentTimeMillis() / 1000 - image.secondsAgo
                        }
                    })
                }
            }
        override fun getType(uri: Uri) = "image/png"
        override fun insert(uri: Uri, values: ContentValues?) = null
        override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<String>?) = 0
    }

    private fun openKeyboardWith(vararg newImages: Image) {
        images = newImages.toList()
        Robolectric.setupContentProvider(FakeMediaStore::class.java, "media")
        ShadowEnvironment.setExternalStorageState(Environment.MEDIA_MOUNTED)
        shadowOf(ime.application).grantPermissions(Manifest.permission.READ_EXTERNAL_STORAGE)
        context.prefs().edit {
            putBoolean(Settings.PREF_SUGGEST_SCREENSHOTS, true)
            putBoolean(Settings.PREF_COMPRESS_SCREENSHOTS, false)
        }
        reloadSettings()
        newImages.forEach {
            val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, it.id)
            shadowOf(ime.contentResolver).registerInputStreamSupplier(uri) { "image".byteInputStream() }
        }
        manager.onCreate()
        openKeyboard()
    }

    private fun openKeyboard() {
        manager.onStartInputView()
        executor.submit {}.get()
    }

    private fun clips() = dao.getClips().map { it.text }

    @Test fun `only screenshots are taken over, not other pictures`() {
        openKeyboardWith(
            Image(1, "IMG_1.jpg", "DCIM/Camera/", 1), Image(2, "screen_door.jpg", "Pictures/", 2),
        )
        assertEquals(emptyList(), clips())
        openKeyboardWith(Image(3, "a.png", "DCIM/Screenshots/", 1))
        assertEquals(listOf("[Screenshot]"), clips())
    }

    @Test fun `opening the keyboard does not move a screenshot above newer text`() {
        openKeyboardWith(Image(1, "Screenshot_1.png", "Pictures/", 60))
        dao.addClip(System.currentTimeMillis() - 10_000, false, "newer")
        openKeyboard()
        assertEquals(listOf("newer", "[Screenshot]"), clips())
    }

    @Test fun `cleared screenshots do not come back, pinned and new ones stay`() {
        val old = Image(1, "Screenshot_1.png", "Pictures/", 60)
        val recent = Image(2, "Screenshot_2.png", "Pictures/", 30)
        openKeyboardWith(old)
        openKeyboardWith(old, recent)
        assertEquals(2, clips().size)
        manager.clearHistory()
        openKeyboard()
        assertEquals(emptyList(), clips())

        val new = Image(3, "Screenshot_3.png", "Pictures/", 5)
        openKeyboardWith(old, recent, new)
        assertEquals(1, clips().size)
        dao.togglePinned(dao.getClips().single().id)
        manager.clearHistory()
        openKeyboard()
        assertEquals(1, clips().size)
        assertTrue(context.prefs().getStringSet("deleted_screenshot_uris", null)!!.none { it.endsWith("/3") })
    }

    // -------- GIF recents --------

    @Test fun `incognito mode adds no recent GIFs and keeps the others`() {
        fun gif(id: String) = GifItem(id, "p", 0, "content://x/$id", 1, 1, false)
        fun incognito(on: Boolean) {
            context.prefs().edit { putBoolean(Settings.PREF_ALWAYS_INCOGNITO_MODE, on) }
            reloadSettings()
        }
        incognito(false)
        GifRecentManager.addRecent(context, gif("a"))
        incognito(true)
        GifRecentManager.addRecent(context, gif("b"))
        incognito(false)
        assertEquals(listOf("a"), GifRecentManager.getRecents(context).map { it.id })
    }

    companion object {
        private var images = emptyList<Image>()
    }
}
