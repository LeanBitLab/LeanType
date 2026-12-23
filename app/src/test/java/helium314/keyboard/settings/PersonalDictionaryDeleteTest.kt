// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.UserDictionary
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class PersonalDictionaryDeleteTest {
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
        db.execSQL("INSERT INTO words VALUES (?, ?, ?, ?)", arrayOf(word, shortcut, frequency, locale?.toString()))

    private fun delete(resolver: ContentResolver, word: String, shortcut: String?, locale: Locale?) {
        val screen = Class.forName("helium314.keyboard.settings.screens.PersonalDictionaryScreenKt")
        val method = screen.declaredMethods.single { it.name == "deleteWord" }.apply { isAccessible = true }
        val details = method.parameterTypes[0].declaredConstructors.first { it.parameterCount == 3 }
            .apply { isAccessible = true }.newInstance(word, shortcut, 100)
        method.invoke(null, details, locale, resolver)
    }

    class Words : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?) = null
        override fun getType(uri: Uri) = null
        override fun insert(uri: Uri, values: ContentValues?) = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = db.delete("words", selection, args)
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    companion object {
        private val db by lazy {
            SQLiteDatabase.create(null).apply { execSQL("CREATE TABLE words (word TEXT, shortcut TEXT, frequency INTEGER, locale TEXT)") }
        }
    }
}
