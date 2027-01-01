// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import helium314.keyboard.settings.keyCornerShape
import androidx.compose.material3.OutlinedTextField
import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.provider.UserDictionary
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.utils.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.PersonalDictionaryExclusions
import helium314.keyboard.latin.common.LocaleUtils.localizedDisplayName
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.DropDownField
import helium314.keyboard.settings.SearchScreen
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.dialogs.ListPickerDialog
import helium314.keyboard.settings.dialogs.ThreeButtonAlertDialog
import java.util.Locale

private enum class Removal { DELETE, NEVER_ADD }

@Composable
fun PersonalDictionaryScreen(
    onClickBack: () -> Unit,
    locale: Locale?
) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.prefs() }
    var sortOrder by remember {
        val saved = prefs.getString(Settings.PREF_USER_DICT_SORT_ORDER, null)
        mutableStateOf(UserDictSortOrder.entries.firstOrNull { it.name == saved } ?: UserDictSortOrder.ALPHABETICAL)
    }
    var refreshTrigger by remember { mutableStateOf(0) }
    // keeps the shown words while they are loaded again, an empty list would lose the scroll position
    var loaded by remember(locale) { mutableStateOf<List<Word>?>(null) }
    var exclusions by remember(locale) { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(locale, refreshTrigger, sortOrder) {
        val (entries, rules) = withContext(Dispatchers.IO) {
            getAll(locale, ctx, sortOrder) to PersonalDictionaryExclusions.words(ctx, locale)
        }
        exclusions = rules
        loaded = entries
    }
    val words = loaded.orEmpty()
    var selectedWord: Word? by remember(locale) { mutableStateOf(null) }
    val selection = remember(locale) { mutableStateSetOf<Word>() }
    var removal by remember(locale) { mutableStateOf<Removal?>(null) }
    var showExclusions by remember(locale) { mutableStateOf(false) }
    var deleting by remember(locale) { mutableStateOf(false) }
    val selecting = selection.isNotEmpty()
    fun toggle(word: Word) {
        if (!selection.add(word)) selection.remove(word)
    }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var showSortDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    val localeTag = locale?.toLanguageTag() ?: ""
                    val count = exportWords(ctx, uri, words, localeTag)
                    withContext(Dispatchers.Main) {
                        KeyboardSwitcher.getInstance().showToast(ctx.getString(R.string.personal_dict_exported_count, count), true)
                    }
                } catch (e: Exception) {
                    Log.e("ExportDict", "Failed to export", e)
                    withContext(Dispatchers.Main) {
                        KeyboardSwitcher.getInstance().showToast(ctx.getString(R.string.personal_dict_export_failed, e.message ?: ""), true)
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        SearchScreen(
            onClickBack = { if (selecting) selection.clear() else onClickBack() },
            title = {
                Column {
                    Text(if (selecting) stringResource(R.string.clipboard_selected_count, selection.size)
                        else stringResource(R.string.edit_personal_dictionary))
                    Text(
                        locale.getLocaleDisplayNameForUserDictSettings(LocalContext.current),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            actions = {
                if (selecting) IconButton(onClick = { removal = Removal.DELETE }, enabled = !deleting) {
                    Icon(painterResource(R.drawable.ic_bin), stringResource(R.string.delete))
                }
            },
            menu = if (deleting || loaded == null) null else if (selecting) listOf(
                stringResource(R.string.user_dict_never_add) to { removal = Removal.NEVER_ADD }
            ) else listOfNotNull(
                stringResource(R.string.personal_dict_export) to {
                    val tag = locale?.toLanguageTag() ?: "all"
                    exportLauncher.launch("dictionary_$tag.txt")
                },
                stringResource(R.string.user_dict_sort_title) to { showSortDialog = true },
                if (exclusions.isEmpty()) null else stringResource(R.string.user_dict_auto_add_exceptions) to {
                    showExclusions = true
                },
                stringResource(R.string.clear_all) to { showClearAllDialog = true }
            ),
            headerContent = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clickable { showSortDialog = true }
                            .padding(vertical = 4.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${stringResource(R.string.user_dict_sort_title)}: ${sortOrder.displayName()}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_left),
                            contentDescription = stringResource(R.string.user_dict_sort_title),
                            modifier = Modifier
                                .size(14.dp)
                                .rotate(-90f),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            filteredItems = { term ->
                if (term.isEmpty()) words
                else words.filter { it.word.startsWith(term, true) || it.shortcut?.startsWith(term, true) == true }
            },
            itemContent = { word ->
                val checked = word in selection
                androidx.compose.material3.Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    colors = androidx.compose.material3.CardDefaults.cardColors(
                        containerColor = if (checked) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                enabled = !deleting,
                                onLongClickLabel = stringResource(R.string.select_word),
                                onLongClick = { toggle(word) },
                                onClick = { if (selecting) toggle(word) else selectedWord = word }
                            )
                            .semantics { if (selecting) selected = checked }
                            .padding(vertical = 10.dp, horizontal = 16.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(word.word, style = MaterialTheme.typography.bodyLarge)
                            val details = if (word.shortcut == null) word.weight.toString() else "${word.weight}  |  ${word.shortcut}"
                            Text(details, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (selecting) Checkbox(checked = checked, onCheckedChange = null)
                        else Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.user_dict_settings_edit_dialog_title))
                    }
                }
            }
        )
        if (loaded == null) androidx.compose.material3.CircularProgressIndicator(Modifier.align(Alignment.Center))
        BackHandler(enabled = selecting) { selection.clear() }
        if (!selecting && !deleting) FloatingActionButton(
            onClick = { selectedWord = Word("", null, null) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(all = 16.dp)
                .then(Modifier.safeDrawingPadding())
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_plus),
                contentDescription = stringResource(R.string.add)
            )
        }
    }
    if (showExclusions) {
        ListPickerDialog(
            onDismissRequest = { showExclusions = false },
            title = { Text(stringResource(R.string.user_dict_allow_again)) },
            items = remember(exclusions) { exclusions.sorted() },
            showRadioButtons = false,
            onItemSelected = { word ->
                scope.launch {
                    exclusions = withContext(Dispatchers.IO) { PersonalDictionaryExclusions.allow(ctx, locale, word) }
                }
            }
        )
    }
    if (removal != null) {
        val exclude = removal == Removal.NEVER_ADD
        ConfirmationDialog(
            onDismissRequest = { removal = null },
            title = { Text(stringResource(R.string.user_dict_delete_selected, selection.size)) },
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(selection.joinToString(limit = 6) { it.word })
                    if (exclude) Text(stringResource(if (locale == null) R.string.user_dict_never_add_all
                        else R.string.user_dict_never_add_summary))
                }
            },
            confirmButtonText = stringResource(if (exclude) R.string.user_dict_never_add else R.string.delete),
            onConfirmed = {
                val chosen = selection.toSet()
                deleting = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            if (exclude) PersonalDictionaryExclusions.exclude(ctx, locale, chosen.map { it.word })
                            deleteDictionaryRows(ctx.contentResolver, locale, chosen.flatMap { it.rowIds })
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: RuntimeException) {
                        KeyboardSwitcher.getInstance().showToast(ctx.getString(R.string.user_dict_delete_failed), true)
                    } finally {
                        selection.clear()
                        deleting = false
                        refreshTrigger++
                    }
                }
            }
        )
    }
    if (showSortDialog) {
        ListPickerDialog(
            onDismissRequest = { showSortDialog = false },
            items = UserDictSortOrder.entries,
            selectedItem = sortOrder,
            onItemSelected = {
                sortOrder = it
                prefs.edit().putString(Settings.PREF_USER_DICT_SORT_ORDER, it.name).apply()
            },
            title = { Text(stringResource(R.string.user_dict_sort_title)) },
            getItemName = { it.displayName() }
        )
    }
    val currentSelectedWord = selectedWord
    if (currentSelectedWord != null) {
        EditWordDialog(currentSelectedWord, locale) {
            selectedWord = null
            refreshTrigger++
        }
    }
    if (showClearAllDialog) {
        ConfirmationDialog(
            title = { Text(stringResource(R.string.storage_delete_confirm_title)) },
            onDismissRequest = { showClearAllDialog = false },
            onConfirmed = {
                showClearAllDialog = false
                val resolver = ctx.contentResolver
                if (locale == null) {
                    resolver.delete(UserDictionary.Words.CONTENT_URI, "${UserDictionary.Words.LOCALE} is null", null)
                } else {
                    resolver.delete(UserDictionary.Words.CONTENT_URI, "${UserDictionary.Words.LOCALE}=?", arrayOf(locale.toString()))
                }
                refreshTrigger++
            },
            content = { Text(stringResource(R.string.user_dict_clear_all_confirmation)) }
        )
    }
}


@Composable
private fun EditWordDialog(word: Word, locale: Locale?, onDismissRequest: () -> Unit) {
    val ctx = LocalContext.current
    val focusRequester = remember { FocusRequester() }
    var newWord by remember { mutableStateOf(word) }
    var newLocale by remember { mutableStateOf(locale) }
    val identityUnchanged = newWord.word == word.word
        && (newWord.shortcut.isNullOrEmpty() && word.shortcut.isNullOrEmpty() || newWord.shortcut == word.shortcut)
        && locale == newLocale
    val wordValid = identityUnchanged || !doesWordExist(newWord.word, newWord.shortcut, newLocale, ctx)
    fun save() {
        if (newWord != word || locale != newLocale) {
            deleteWord(word, locale, ctx.contentResolver)
            val saveWeight = newWord.weight ?: WEIGHT_FOR_USER_DICTIONARY_ADDS
            UserDictionary.Words.addWord(ctx, newWord.word, saveWeight, newWord.shortcut, newLocale)
        }
    }
    ThreeButtonAlertDialog(
        onDismissRequest = onDismissRequest,
        onConfirmed = { save() },
        checkOk = { newWord.word.isNotBlank() && wordValid },
        confirmButtonText = stringResource(R.string.save),
        neutralButtonText = stringResource(R.string.delete),
        onNeutral = {
            deleteWord(word, locale, ctx.contentResolver) // delete the originally selected word
            onDismissRequest()
        },
        title = {
            Column {
                Text(stringResource(R.string.user_dict_settings_edit_dialog_title))
                Text(
                    locale.getLocaleDisplayNameForUserDictSettings(ctx),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        scrollContent = true,
        content = {
            LaunchedEffect(word) {
                if (word.word == "" && word.weight == null && word.shortcut == null)
                    focusRequester.requestFocus() // user clicked add word
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    shape = keyCornerShape(),
                    value = newWord.word,
                    onValueChange = { newWord = newWord.copy(word = it) },
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    singleLine = true,
                    label = { Text(stringResource(R.string.user_dict_settings_add_word_hint))},
                    keyboardActions = KeyboardActions {
                        if (newWord.word.isNotBlank() && wordValid) {
                            save()
                            onDismissRequest()
                        }
                    }
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.user_dict_settings_add_shortcut_option_name), Modifier.fillMaxWidth(0.3f))
                    OutlinedTextField(
                        shape = keyCornerShape(),
                        value = newWord.shortcut ?: "",
                        onValueChange = { newWord = newWord.copy(shortcut = it.ifBlank { null }) },
                        label = { Text(stringResource(R.string.user_dict_settings_add_shortcut_hint))},
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.user_dict_settings_add_weight_value), Modifier.fillMaxWidth(0.3f))
                    OutlinedTextField(
                        newWord.weight?.toString() ?: "",
                        {
                            if (it.isBlank())
                                newWord = newWord.copy(weight = null)
                            else if ((it.toIntOrNull() ?: -1) in 0..255)
                                newWord = newWord.copy(weight = it.toInt())
                        },
                        shape = keyCornerShape(),
                        label = { Text(WEIGHT_FOR_USER_DICTIONARY_ADDS.toString()) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.user_dict_settings_add_locale_option_name), Modifier.fillMaxWidth(0.3f))
                    DropDownField(
                        items = getSpecificallySortedLocales(locale),
                        selectedItem = newLocale,
                        onSelected = { newLocale = it },
                    ) {
                        Text(it.getLocaleDisplayNameForUserDictSettings(ctx))
                    }
                }
                if (!wordValid)
                    Text(
                        stringResource(R.string.user_dict_word_already_present, newLocale.getLocaleDisplayNameForUserDictSettings(ctx)),
                        color = MaterialTheme.colorScheme.error
                    )
            }
        }
    )
}

private fun deleteWord(wordDetails: Word, locale: Locale?, resolver: ContentResolver) {
    val (word, shortcut, weightInt) = wordDetails
    val weight = weightInt.toString()
    if (shortcut.isNullOrEmpty()) {
        if (locale == null) {
            resolver.delete(
                UserDictionary.Words.CONTENT_URI, DELETE_SELECTION_WITHOUT_SHORTCUT_AND_WITH_ALL_LOCALES,
                arrayOf(word, weight)
            )
        } else {
            resolver.delete( // requires use of locale string for interaction with Android system
                UserDictionary.Words.CONTENT_URI, DELETE_SELECTION_WITHOUT_SHORTCUT_AND_WITH_LOCALE,
                arrayOf(word, weight, locale.toString())
            )
        }
    } else {
        if (locale == null) {
            resolver.delete(
                UserDictionary.Words.CONTENT_URI, DELETE_SELECTION_WITH_SHORTCUT_AND_WITH_ALL_LOCALES,
                arrayOf(word, shortcut, weight)
            )
        } else {
            resolver.delete( // requires use of locale string for interaction with Android system
                UserDictionary.Words.CONTENT_URI, DELETE_SELECTION_WITH_SHORTCUT_AND_WITH_LOCALE,
                arrayOf(word, shortcut, weight, locale.toString())
            )
        }
    }
}

private fun doesWordExist(word: String, shortcut: String?, locale: Locale?, context: Context): Boolean {
    val hasWordProjection = arrayOf(UserDictionary.Words.WORD, UserDictionary.Words.LOCALE)

    val select: String
    val selectArgs: Array<String>
    if (locale == null) {
        if (shortcut.isNullOrEmpty()) {
            select = "${UserDictionary.Words.WORD}=? AND ${UserDictionary.Words.LOCALE} is null AND (${UserDictionary.Words.SHORTCUT} is null OR ${UserDictionary.Words.SHORTCUT}='')"
            selectArgs = arrayOf(word)
        } else {
            select = "${UserDictionary.Words.WORD}=? AND ${UserDictionary.Words.LOCALE} is null AND ${UserDictionary.Words.SHORTCUT}=?"
            selectArgs = arrayOf(word, shortcut)
        }
    } else {
        if (shortcut.isNullOrEmpty()) {
            select = "${UserDictionary.Words.WORD}=? AND ${UserDictionary.Words.LOCALE}=? AND (${UserDictionary.Words.SHORTCUT} is null OR ${UserDictionary.Words.SHORTCUT}='')"
            selectArgs = arrayOf(word, locale.toString())
        } else {
            select = "${UserDictionary.Words.WORD}=? AND ${UserDictionary.Words.LOCALE}=? AND ${UserDictionary.Words.SHORTCUT}=?"
            selectArgs = arrayOf(word, locale.toString(), shortcut)
        }
    }
    val cursor = context.contentResolver.query(UserDictionary.Words.CONTENT_URI, hasWordProjection, select, selectArgs, null)
    cursor.use {
        if (null == it) return false
        return it.count > 0
    }
}

private fun getSpecificallySortedLocales(firstLocale: Locale?): List<Locale?> {
    val list: MutableList<Locale?> = getSortedDictionaryLocales().toMutableList()
    list.remove(firstLocale)
    list.remove(null)
    list.add(0, firstLocale)
    if (firstLocale != null)
        list.add(null)
    return list
}

fun Locale?.getLocaleDisplayNameForUserDictSettings(context: Context) =
    this?.localizedDisplayName(context.resources) ?: context.resources.getString(R.string.user_dict_settings_all_languages)

enum class UserDictSortOrder {
    ALPHABETICAL,
    LAST_ADDED,
    OLDEST;

    fun getSortOrderSql(): String = when (this) {
        ALPHABETICAL -> "UPPER(" + UserDictionary.Words.WORD + ") ASC"
        LAST_ADDED -> "${UserDictionary.Words._ID} DESC"
        OLDEST -> "${UserDictionary.Words._ID} ASC"
    }

    @Composable
    fun displayName(): String = when (this) {
        ALPHABETICAL -> stringResource(R.string.user_dict_sort_alphabetical)
        LAST_ADDED -> stringResource(R.string.user_dict_sort_last_added)
        OLDEST -> stringResource(R.string.user_dict_sort_oldest)
    }
}

// weight is frequency but different name towards user
private data class Word(val word: String, val shortcut: String?, val weight: Int?, val rowIds: List<Long> = emptyList())

// Keep the locale guard even with row IDs. Bound the number of parameters for large selections.
internal fun deleteDictionaryRows(resolver: ContentResolver, locale: Locale?, ids: List<Long>) {
    val where = if (locale == null) QUERY_SELECTION_ALL_LOCALES else QUERY_SELECTION
    val language = locale?.toString()
    for (batch in ids.asSequence().chunked(400)) {
        val args = Array(batch.size + if (language == null) 0 else 1) { i ->
            if (i < batch.size) batch[i].toString() else checkNotNull(language)
        }
        val placeholders = batch.joinToString(",") { "?" }
        resolver.delete(UserDictionary.Words.CONTENT_URI,
            "${UserDictionary.Words._ID} IN ($placeholders) AND $where", args)
    }
}

// getting all words instead of reading directly cursor, because filteredItems expects a list
private fun getAll(locale: Locale?, context: Context, sortOrder: UserDictSortOrder): List<Word> {
    val cursor = createCursor(locale, context, sortOrder.getSortOrderSql()) ?: return emptyList()

    // The screen shows identical entries once. Keep all their IDs for a bulk delete.
    val result = linkedMapOf<Word, MutableList<Long>>()
    cursor.use {
        val idIndex = it.getColumnIndexOrThrow(UserDictionary.Words._ID)
        val wordIndex = it.getColumnIndexOrThrow(UserDictionary.Words.WORD)
        val shortcutIndex = it.getColumnIndexOrThrow(UserDictionary.Words.SHORTCUT)
        val frequencyIndex = it.getColumnIndexOrThrow(UserDictionary.Words.FREQUENCY)
        while (it.moveToNext()) {
            val word = Word(it.getString(wordIndex), it.getString(shortcutIndex), it.getInt(frequencyIndex))
            result.getOrPut(word) { ArrayList(1) }.add(it.getLong(idIndex))
        }
    }
    return result.map { (word, ids) ->
        // Identical entries remain selected when the user reverses the sort order.
        if (ids.size > 1) ids.sort()
        word.copy(rowIds = ids)
    }
}

private fun createCursor(locale: Locale?, context: Context, sortOrderSql: String): Cursor? {
    // locale can be any of:
    // - An actual locale, for use of Locale#toString()
    // - The emptyLocale. This means we want a cursor returning words valid for all locales.

    // Note that this contrasts with the data inside the database, where NULL means "all
    // locales" and there should never be an empty string.
    // The confusion is called by the historical use of null for "all locales".

    val select: String
    val selectArgs: Array<String>?
    if (locale == null) {
        select = QUERY_SELECTION_ALL_LOCALES
        selectArgs = null
    } else {
        select = QUERY_SELECTION
        // requires use of locale string (as opposed to more useful language tag) for interaction with Android system
        selectArgs = arrayOf(locale.toString())
    }

    return context.contentResolver.query(
        UserDictionary.Words.CONTENT_URI, QUERY_PROJECTION, select, selectArgs, sortOrderSql
    )
}

private val QUERY_PROJECTION =
    arrayOf(UserDictionary.Words._ID, UserDictionary.Words.WORD, UserDictionary.Words.SHORTCUT, UserDictionary.Words.FREQUENCY)

// Either the locale is empty (means the word is applicable to all locales)
// or the word equals our current locale
private const val QUERY_SELECTION = UserDictionary.Words.LOCALE + "=?"
private const val QUERY_SELECTION_ALL_LOCALES = UserDictionary.Words.LOCALE + " is null"

private const val DELETE_SELECTION_WITH_SHORTCUT_AND_WITH_LOCALE = (UserDictionary.Words.WORD + "=? AND "
        + UserDictionary.Words.SHORTCUT + "=? AND "
        + UserDictionary.Words.FREQUENCY + "=? AND "
        + UserDictionary.Words.LOCALE + "=?")

private const val DELETE_SELECTION_WITH_SHORTCUT_AND_WITH_ALL_LOCALES = (UserDictionary.Words.WORD + "=? AND "
        + UserDictionary.Words.SHORTCUT + "=? AND "
        + UserDictionary.Words.FREQUENCY + "=? AND "
        + UserDictionary.Words.LOCALE + " is null")

private const val DELETE_SELECTION_WITHOUT_SHORTCUT_AND_WITH_LOCALE = (UserDictionary.Words.WORD + "=? AND "
        + "(" + UserDictionary.Words.SHORTCUT + " is null OR " + UserDictionary.Words.SHORTCUT + "='') AND "
        + UserDictionary.Words.FREQUENCY + "=? AND "
        + UserDictionary.Words.LOCALE + "=?")

private const val DELETE_SELECTION_WITHOUT_SHORTCUT_AND_WITH_ALL_LOCALES = (UserDictionary.Words.WORD + "=? AND "
        + "(" + UserDictionary.Words.SHORTCUT + " is null OR " + UserDictionary.Words.SHORTCUT + "='') AND "
        + UserDictionary.Words.FREQUENCY + "=? AND "
        + UserDictionary.Words.LOCALE + " is null")

private suspend fun exportWords(
    context: Context,
    uri: android.net.Uri,
    words: List<Word>,
    localeTag: String
): Int = withContext(Dispatchers.IO) {
    var count = 0
    context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { writer ->
        writer.write("# Gboard Dictionary format: word\tshortcut\tlocale\n")
        for (w in words) {
            writer.write("${w.word}\t${w.shortcut.orEmpty()}\t$localeTag\n")
            count++
        }
    }
    count
}

private const val WEIGHT_FOR_USER_DICTIONARY_ADDS = 250
