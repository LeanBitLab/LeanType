// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.UserDictionary
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.PersonalDictionaryExclusions
import helium314.keyboard.latin.R
import helium314.keyboard.settings.screens.PersonalDictionaryScreen
import helium314.keyboard.settings.screens.deleteDictionaryRows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.Locale
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class PersonalDictionaryDeleteTest {
    @OptIn(ExperimentalTestApi::class)
    @Config(sdk = [34])
    @Test fun `long press selects and confirmation only deletes checked rows`() = withDictionary { context ->
        val delete = context.getString(R.string.delete)
        onNodeWithText("alpha").performTouchInput { longClick() }
        onNodeWithText("alpha").assertIsSelected()
        onNodeWithText("beta").performClick().assertIsSelected()
        onNodeWithText("gamma").performClick().performClick().assertIsNotSelected()
        onNodeWithContentDescription(delete).performClick()
        assertEquals(4, size())
        onNodeWithText(delete).performClick()
        waitUntil(timeoutMillis = 5000) { size() == 1 }
        waitUntilDoesNotExist(hasText("alpha"), timeoutMillis = 5000)
        waitUntilExactlyOneExists(hasText("gamma"), timeoutMillis = 5000)
        assertEquals(emptySet(), PersonalDictionaryExclusions.words(context, Locale.US))
    }

    @OptIn(ExperimentalTestApi::class)
    @Config(sdk = [34])
    @Test fun `never auto-add removes selected words and can be reversed`() = withDictionary { context ->
        val never = context.getString(R.string.user_dict_never_add)
        onNodeWithText("alpha").performTouchInput { longClick() }
        onNodeWithText("gamma").performClick()
        onNodeWithContentDescription("menu").performClick()
        onNodeWithText(never).performClick()
        onNodeWithText(never).performClick()
        waitUntil(timeoutMillis = 5000) { size() == 1 }
        waitUntilDoesNotExist(hasText("alpha"), timeoutMillis = 5000)
        waitUntilExactlyOneExists(hasText("beta"), timeoutMillis = 5000)
        assertEquals(setOf("alpha", "gamma"), PersonalDictionaryExclusions.words(context, Locale.US))
        onNodeWithContentDescription("menu").performClick()
        onNodeWithText(context.getString(R.string.user_dict_auto_add_exceptions)).performClick()
        onNodeWithText("alpha").performClick()
        waitUntil(timeoutMillis = 5000) { PersonalDictionaryExclusions.words(context, Locale.US) == setOf("gamma") }
        assertEquals(1, size())
    }

    @OptIn(ExperimentalTestApi::class)
    private fun withDictionary(test: ComposeUiTest.(Context) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        prepareScreen(context)
        for (word in listOf("alpha", "beta", "gamma", "alpha")) add(word, null, 100, Locale.US)
        runComposeUiTest {
            setContent { PersonalDictionaryScreen({}, Locale.US) }
            waitUntilExactlyOneExists(hasText("alpha"), timeoutMillis = 5000)
            test(context)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Config(sdk = [34])
    @Test fun `the list stays where it is after a delete`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        prepareScreen(context)
        repeat(90) { add("word${it + 10}", null, 100, Locale.US) }
        val delete = context.getString(R.string.delete)
        runComposeUiTest {
            setContent { PersonalDictionaryScreen({}, Locale.US) }
            waitUntilExactlyOneExists(hasText("word10"), timeoutMillis = 5000)
            onNode(hasScrollToNodeAction()).performScrollToNode(hasText("word80"))
            onNodeWithText("word80").performTouchInput { longClick() }
            onNodeWithContentDescription(delete).performClick()
            onNodeWithText(delete).performClick()
            waitUntil(timeoutMillis = 5000) { size() == 89 }
            waitUntilDoesNotExist(hasText("word80"), timeoutMillis = 5000)
            waitForIdle()
            onNodeWithText("word79").assertIsDisplayed()
            onNodeWithText("word10").assertDoesNotExist()
        }
    }

    private fun prepareScreen(context: Context) {
        val pm = Shadows.shadowOf(context.packageManager)
        val activity = ActivityInfo().apply {
            name = "androidx.activity.ComponentActivity"
            packageName = context.packageName
            exported = true
        }
        pm.addOrUpdateActivity(activity)
        pm.addIntentFilterForActivity(ComponentName(context.packageName, activity.name),
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        Robolectric.buildContentProvider(Words::class.java).create(UserDictionary.AUTHORITY)
        db.delete("words", null, null)
    }

    @Test fun `bulk delete is bounded and scoped to the selected rows and language`() {
        Robolectric.buildContentProvider(Words::class.java).create(UserDictionary.AUTHORITY)
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        for (locale in listOf(null, Locale.US)) {
            db.delete("words", null, null)
            repeat(1001) { add("word$it", null, 100, locale) }
            add("word0", "keep", 100, locale)
            add("word1", null, 100, Locale.FRANCE)
            deleteDictionaryRows(resolver, locale, emptyList())
            assertEquals(1003, size())
            deleteDictionaryRows(resolver, locale, (1L..1001L).toList() + 1003L)
            assertEquals(2, size())
            val left = db.rawQuery("SELECT _id FROM words ORDER BY _id", null).use {
                buildList { while (it.moveToNext()) add(it.getLong(0)) }
            }
            assertEquals(listOf(1002L, 1003L), left)
        }
    }

    private fun size() = db.rawQuery("SELECT COUNT(*) FROM words", null).use {
        it.moveToFirst()
        it.getInt(0)
    }

    @Test fun `deletes exactly the chosen word`() {
        Robolectric.buildContentProvider(Words::class.java).create(UserDictionary.AUTHORITY)
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        for (locale in listOf(null, Locale.US)) for (shortcut in listOf(null, "", " ", "sc")) {
            db.delete("words", null, null)
            add("this", shortcut, 100, locale)
            add("other", shortcut, 100, locale)
            add("this", shortcut, 50, locale)
            add("this", shortcut, 100, Locale.FRANCE)
            add("this", "else", 100, locale)
            delete(resolver, "this", shortcut, locale)
            val left = db.rawQuery("SELECT word || frequency || ifnull(shortcut, '') FROM words", null).use {
                buildList { while (it.moveToNext()) add(it.getString(0)) }
            }
            val s = shortcut ?: ""
            assertEquals(listOf("other100$s", "this50$s", "this100$s", "this100else"), left, "shortcut '$shortcut', $locale")
        }
    }

    private fun add(word: String, shortcut: String?, frequency: Int, locale: Locale?) =
        db.execSQL("INSERT INTO words VALUES (NULL, ?, ?, ?, ?)", arrayOf<Any?>(word, shortcut, frequency, locale?.toString()))

    private fun delete(resolver: ContentResolver, word: String, shortcut: String?, locale: Locale?) {
        val screen = Class.forName("helium314.keyboard.settings.screens.PersonalDictionaryScreenKt")
        val method = screen.declaredMethods.single { it.name == "deleteWord" }.apply { isAccessible = true }
        val details = method.parameterTypes[0].declaredConstructors.first { it.parameterCount == 4 }
            .apply { isAccessible = true }.newInstance(word, shortcut, 100, emptyList<Long>())
        method.invoke(null, details, locale, resolver)
    }

    class Words : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?) =
            db.query("words", projection, selection, args, null, null, sort)
        override fun getType(uri: Uri) = null
        override fun insert(uri: Uri, values: ContentValues?) = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = db.delete("words", selection, args)
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    companion object {
        private val db by lazy {
            SQLiteDatabase.create(null).apply { execSQL("CREATE TABLE words (_id INTEGER PRIMARY KEY, word TEXT, shortcut TEXT, frequency INTEGER, locale TEXT)") }
        }
    }
}
