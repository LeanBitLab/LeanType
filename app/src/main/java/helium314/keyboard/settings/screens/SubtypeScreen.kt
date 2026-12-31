package helium314.keyboard.settings.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import helium314.keyboard.settings.preferences.PreferenceCategory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.POPUP_KEYS_ALL
import helium314.keyboard.keyboard.internal.keyboard_parser.POPUP_KEYS_MAIN
import helium314.keyboard.keyboard.internal.keyboard_parser.POPUP_KEYS_MORE
import helium314.keyboard.keyboard.internal.keyboard_parser.POPUP_KEYS_NORMAL
import helium314.keyboard.keyboard.internal.keyboard_parser.hasLocalizedNumberRow
import helium314.keyboard.keyboard.internal.keyboard_parser.morePopupKeysResId
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.gesture.SwipeDecoder
import helium314.keyboard.keyboard.internal.keyboard_parser.LayoutParser
import helium314.keyboard.settings.preferences.LoadGestureLibPreference
import helium314.keyboard.settings.preferences.isGestureLibInstalled
import helium314.keyboard.latin.handwriting.HandwritingModelImporter
import helium314.keyboard.latin.common.Constants.Separators
import helium314.keyboard.latin.common.Constants.Subtype.ExtraValue
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.common.LocaleUtils.localizedDisplayName
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsSubtype
import helium314.keyboard.latin.settings.SettingsSubtype.Companion.toSettingsSubtype
import helium314.keyboard.latin.utils.LayoutType
import helium314.keyboard.latin.utils.LayoutType.Companion.displayNameId
import helium314.keyboard.latin.utils.LayoutUtils
import helium314.keyboard.latin.utils.LayoutUtilsCustom
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.ScriptUtils
import helium314.keyboard.latin.utils.ScriptUtils.script
import helium314.keyboard.latin.utils.SubtypeLocaleUtils
import helium314.keyboard.latin.utils.SubtypeLocaleUtils.displayName
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.SubtypeUtilsAdditional
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.getDictionaryLocales
import helium314.keyboard.latin.utils.getSecondaryLocales
import helium314.keyboard.latin.utils.getStringResourceOrName
import helium314.keyboard.latin.utils.htmlToAnnotated
import helium314.keyboard.latin.utils.mainLayoutName
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.withHtmlLink
import helium314.keyboard.latin.utils.withMoreSymbols
import helium314.keyboard.settings.ActionRow
import helium314.keyboard.settings.DefaultButton
import helium314.keyboard.settings.DeleteButton
import helium314.keyboard.settings.DropDownField
import helium314.keyboard.settings.SearchScreen
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.Theme
import helium314.keyboard.settings.WithSmallTitle
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.dialogs.LayoutEditDialog
import helium314.keyboard.settings.dialogs.ListPickerDialog
import helium314.keyboard.settings.dialogs.MultiListPickerDialog
import helium314.keyboard.settings.dialogs.ReorderDialog
import helium314.keyboard.settings.initPreview
import helium314.keyboard.settings.layoutFilePicker
import helium314.keyboard.settings.layoutIntent
import helium314.keyboard.settings.previewDark
import helium314.keyboard.latin.handwriting.HandwritingLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun SubtypeScreen(
    initialSubtype: SettingsSubtype,
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val b = (LocalContext.current.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0)
        Log.v("irrelevant", "stupid way to trigger recomposition on preference change")
    var currentSubtypeString by rememberSaveable { mutableStateOf(initialSubtype.toPref()) }
    val currentSubtype = currentSubtypeString.toSettingsSubtype()
    fun setCurrentSubtype(subtype: SettingsSubtype) {
        SubtypeUtilsAdditional.changeAdditionalSubtype(currentSubtype, subtype, ctx)
        currentSubtypeString = subtype.toPref()
    }
    LaunchedEffect(currentSubtypeString) {
        if (ScriptUtils.scriptSupportsUppercase(currentSubtype.locale)) return@LaunchedEffect
        // update the noShiftKey extra value
        val mainLayout = currentSubtype.mainLayoutName()
        val noShiftKey = if (mainLayout != null && LayoutUtilsCustom.isCustomLayout(mainLayout)) {
            // determine from layout
            val content = LayoutUtilsCustom.getLayoutFile(mainLayout, LayoutType.MAIN, ctx).readText()
            !content.contains("\"shift_state_selector\"")
        } else {
            // determine from subtype with same layout
            SubtypeSettings.getResourceSubtypesForLocale(currentSubtype.locale)
                .firstOrNull { it.mainLayoutName() == mainLayout }
                ?.containsExtraValueKey(ExtraValue.NO_SHIFT_KEY) ?: false
        }
        if (!noShiftKey && currentSubtype.hasExtraValueOf(ExtraValue.NO_SHIFT_KEY))
            setCurrentSubtype(currentSubtype.without(ExtraValue.NO_SHIFT_KEY))
        else if (noShiftKey && !currentSubtype.hasExtraValueOf(ExtraValue.NO_SHIFT_KEY))
            setCurrentSubtype(currentSubtype.with(ExtraValue.NO_SHIFT_KEY))
    }

    val availableLocalesForScript = getAvailableSecondaryLocales(ctx, currentSubtype.locale).sortedBy { it.toLanguageTag() }
    var showSecondaryLocaleDialog by remember { mutableStateOf(false) }
    var showKeyOrderDialog by remember { mutableStateOf(false) }
    var showHintOrderDialog by remember { mutableStateOf(false) }
    var showMorePopupsDialog by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val customMainLayouts = LayoutUtilsCustom.getLayoutFiles(LayoutType.MAIN, ctx, currentSubtype.locale).map { it.name }

    val recognizer = remember { HandwritingLoader.getRecognizer(ctx) }
    val languageTag = HandwritingLoader.getEffectiveLanguage(ctx, currentSubtype.locale.toLanguageTag())
    var isHandwritingDownloaded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(languageTag) {
        withContext(Dispatchers.IO) {
            val ready = try {
                recognizer?.isLanguageReady(languageTag) == true
            } catch (t: Throwable) {
                false
            }
            withContext(Dispatchers.Main) {
                isHandwritingDownloaded = ready
            }
        }
    }
    SearchScreen(
        onClickBack = onClickBack,
        icon = { if (currentSubtype.isAdditionalSubtype(prefs)) DeleteButton {
            SubtypeUtilsAdditional.removeAdditionalSubtype(ctx, currentSubtype.toAdditionalSubtype())
            SubtypeSettings.removeEnabledSubtype(ctx, currentSubtype.toAdditionalSubtype())
            onClickBack()
        } },
        title = { Text(currentSubtype.toAdditionalSubtype().displayName()) },
        itemContent = { },
        filteredItems = { emptyList<String>() }
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(scrollState)
                .padding(vertical = 8.dp),
        ) {
                // Card 1: Layout & Locale Configuration
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                ) {
                    Column(Modifier.padding(vertical = 4.dp, horizontal = 8.dp)) {
                        PreferenceCategory(stringResource(R.string.settings_category_configuration))
                        MainLayoutRow(currentSubtype, customMainLayouts) { setCurrentSubtype(it) }
                        if (BuildConfig.FLICK && !LayoutParser.isKanaGridLayout(currentSubtype.mainLayoutName() ?: SubtypeLocaleUtils.QWERTY, ctx)) {
                            val glide = currentSubtype.getExtraValueOf(ExtraValue.GLIDE_TYPING).toBoolean()
                            WithSmallTitle(stringResource(R.string.fine_tune_gesture_title)) {
                                ActionRow {
                                    Text(stringResource(R.string.gesture_input),
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(start = 10.dp)
                                    )
                                    Switch(
                                        checked = glide,
                                        onCheckedChange = {
                                            setCurrentSubtype(
                                                if (it) currentSubtype.with(ExtraValue.GLIDE_TYPING, "true")
                                                else currentSubtype.without(ExtraValue.GLIDE_TYPING)
                                            )
                                        }
                                    )
                                }
                                if (glide && !isGestureLibInstalled(ctx) && !SwipeDecoder.isInstalled(ctx)
                                    && (BuildConfig.BUILD_TYPE != "nouserlib" || SwipeDecoder.available))
                                    LoadGestureLibPreference(stringResource(R.string.load_gesture_library))
                            }
                        }
                        if (availableLocalesForScript.isNotEmpty()) {
                            WithSmallTitle(stringResource(R.string.secondary_locale)) {
                                ActionRow(onClick = { showSecondaryLocaleDialog = true }) {
                                    val text = getSecondaryLocales(currentSubtype.extraValues).joinToString(", ") {
                                        it.localizedDisplayName(ctx.resources)
                                    }.ifEmpty { stringResource(R.string.action_none) }
                                    Text(text, modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 10.dp)
                                    )
                                }
                            }
                        }
                        if (hasLocalizedNumberRow(currentSubtype.locale, ctx)) {
                            val checked = currentSubtype.getExtraValueOf(ExtraValue.LOCALIZED_NUMBER_ROW)?.toBoolean()
                            val checkedPopups = currentSubtype.getExtraValueOf(ExtraValue.LOCALIZED_NUMBERS_IN_POPUPS)?.toBoolean()
                            WithSmallTitle(stringResource(R.string.number_row)) {
                                ActionRow {
                                    Text(stringResource(R.string.localized_number_row),
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(start = 10.dp)
                                    )
                                    Switch(
                                        checked = checked ?: prefs.getBoolean(
                                            Settings.PREF_LOCALIZED_NUMBER_ROW,
                                            Defaults.PREF_LOCALIZED_NUMBER_ROW
                                        ),
                                        onCheckedChange = {
                                            setCurrentSubtype(currentSubtype.with(ExtraValue.LOCALIZED_NUMBER_ROW, it.toString()))
                                        }
                                    )
                                    DefaultButton(checked == null) {
                                        setCurrentSubtype(currentSubtype.without(ExtraValue.LOCALIZED_NUMBER_ROW))
                                    }
                                }
                                ActionRow {
                                    Text(stringResource(R.string.localized_numbers_in_popups),
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(start = 10.dp)
                                    )
                                    Switch(
                                        checked = checkedPopups ?: prefs.getBoolean(
                                            Settings.PREF_LOCALIZED_NUMBERS_IN_POPUPS,
                                            Defaults.PREF_LOCALIZED_NUMBERS_IN_POPUPS
                                        ),
                                        onCheckedChange = {
                                            setCurrentSubtype(currentSubtype.with(ExtraValue.LOCALIZED_NUMBERS_IN_POPUPS, it.toString()))
                                        }
                                    )
                                    DefaultButton(checkedPopups == null) {
                                        setCurrentSubtype(currentSubtype.without(ExtraValue.LOCALIZED_NUMBERS_IN_POPUPS))
                                    }
                                }
                            }
                        }
                        if (isHandwritingDownloaded) {
                            WithSmallTitle(stringResource(R.string.handwriting)) {
                                ActionRow {
                                    Text(
                                        text = stringResource(R.string.delete_handwriting_model),
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(start = 10.dp)
                                    )
                                    DeleteButton {
                                        scope.launch(Dispatchers.IO) {
                                            val deletedByImporter = HandwritingModelImporter.deleteModelForLanguage(ctx, languageTag)
                                            val deletedByRecognizer = recognizer?.removeModel(languageTag) == true
                                            val deleted = deletedByImporter || deletedByRecognizer
                                            withContext(Dispatchers.Main) {
                                                if (deleted) {
                                                    isHandwritingDownloaded = false
                                                    android.widget.Toast.makeText(ctx, ctx.getString(R.string.handwriting_model_deleted), android.widget.Toast.LENGTH_SHORT).show()
                                                } else {
                                                    android.widget.Toast.makeText(ctx, "Failed to delete handwriting model", android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Card 2: Popup Keys & Hints
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                ) {
                    Column(Modifier.padding(vertical = 4.dp, horizontal = 8.dp)) {
                        PreferenceCategory(stringResource(R.string.popup_order_and_hint_source))
                        ActionRow(onClick = { showKeyOrderDialog = true }) {
                            Text(stringResource(R.string.popup_order),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 10.dp)
                            )
                            DefaultButton(currentSubtype.getExtraValueOf(ExtraValue.POPUP_ORDER) == null) {
                                setCurrentSubtype(currentSubtype.without(ExtraValue.POPUP_ORDER))
                            }
                        }
                        ActionRow(onClick = { showHintOrderDialog = true }) {
                            Text(stringResource(R.string.hint_source),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 10.dp)
                            )
                            DefaultButton(currentSubtype.getExtraValueOf(ExtraValue.HINT_ORDER) == null) {
                                setCurrentSubtype(currentSubtype.without(ExtraValue.HINT_ORDER))
                            }
                        }
                        if (currentSubtype.locale.script() == ScriptUtils.SCRIPT_LATIN) {
                            val explicitValue = currentSubtype.getExtraValueOf(ExtraValue.MORE_POPUPS)
                            val value = explicitValue ?: prefs.getString(
                                Settings.PREF_MORE_POPUP_KEYS,
                                Defaults.PREF_MORE_POPUP_KEYS
                            ) ?: Defaults.PREF_MORE_POPUP_KEYS
                            ActionRow(onClick = { showMorePopupsDialog = true }) {
                                Text(stringResource(morePopupKeysResId(value)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 10.dp)
                                )
                                DefaultButton(explicitValue == null) {
                                    setCurrentSubtype(currentSubtype.without(ExtraValue.MORE_POPUPS))
                                }
                            }
                        }
                    }
                }

                // Card 3: Secondary Layouts
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                ) {
                    Column(Modifier.padding(vertical = 4.dp, horizontal = 8.dp)) {
                        PreferenceCategory(stringResource(R.string.settings_screen_secondary_layouts))
                        val customCount = prefs.getInt("custom_layouts_count", 0)
                        LayoutType.entries.forEach { type ->
                            if (type == LayoutType.MAIN) return@forEach
                            if (type.name.startsWith("CUSTOM")) {
                                val index = type.name.removePrefix("CUSTOM").toIntOrNull() ?: 0
                                if (index > customCount && currentSubtype.layoutName(type) == null) return@forEach
                            }
                            WithSmallTitle(stringResource(type.displayNameId)) {
                                val explicitLayout = currentSubtype.layoutName(type)
                                val isArabicSymbols = type == LayoutType.SYMBOLS && (currentSubtype.locale.script() == ScriptUtils.SCRIPT_ARABIC || explicitLayout == "symbols_arabic")
                                val isCjkSymbols = type == LayoutType.SYMBOLS && (currentSubtype.locale.language == "zh" || explicitLayout == "symbols_cjk")
                                val defaultLayout = if (isArabicSymbols) {
                                    prefs.getString(Settings.PREF_LAYOUT_PREFIX + "SYMBOLS_ARABIC", "symbols_arabic") ?: "symbols_arabic"
                                } else if (isCjkSymbols) {
                                    prefs.getString(Settings.PREF_LAYOUT_PREFIX + "SYMBOLS_CJK", "symbols_cjk") ?: "symbols_cjk"
                                } else {
                                    Settings.readDefaultLayoutName(type, prefs)
                                }
                                val layout = if (isArabicSymbols && explicitLayout == "symbols_arabic") defaultLayout
                                    else if (isCjkSymbols && explicitLayout == "symbols_cjk") defaultLayout
                                    else (explicitLayout ?: defaultLayout)
                                val defaultLayouts = if (isArabicSymbols) {
                                    listOf("symbols_arabic")
                                } else if (isCjkSymbols) {
                                    listOf("symbols_cjk")
                                } else if (type == LayoutType.SYMBOLS) {
                                    listOf("symbols")
                                } else {
                                    LayoutUtils.getAvailableLayouts(type, ctx)
                                }
                                val customLayouts = LayoutUtilsCustom.getLayoutFiles(type, ctx).map { it.name }
                                DropDownField(
                                    items = defaultLayouts + customLayouts,
                                    selectedItem = layout,
                                    onSelected = {
                                        setCurrentSubtype(currentSubtype.withLayout(type, it))
                                    },
                                    extraButton = {
                                        DefaultButton(explicitLayout == null || (isArabicSymbols && explicitLayout == "symbols_arabic") || (isCjkSymbols && explicitLayout == "symbols_cjk")) {
                                            setCurrentSubtype(currentSubtype.withoutLayout(type))
                                        }
                                    },
                                ) {
                                    val displayName =
                                        if (LayoutUtilsCustom.isCustomLayout(it)) LayoutUtilsCustom.getDisplayName(it)
                                        else it.getStringResourceOrName("layout_", ctx)
                                    var showLayoutEditDialog by remember { mutableStateOf(false) }
                                    Row(
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(displayName)
                                        if (LayoutUtilsCustom.isCustomLayout(it))
                                            IconButton({
                                                showLayoutEditDialog = true
                                            }) {
                                                Icon(
                                                    painterResource(R.drawable.ic_edit),
                                                    stringResource(R.string.edit_layout)
                                                )
                                            }
                                    }
                                    if (showLayoutEditDialog)
                                        LayoutEditDialog(
                                            onDismissRequest = { showLayoutEditDialog = false },
                                            layoutType = type,
                                            initialLayoutName = it,
                                            isNameValid = null
                                        )
                                }
                            }
                        }
                    }
                }
            }
        if (showSecondaryLocaleDialog)
            MultiListPickerDialog(
                onDismissRequest = { showSecondaryLocaleDialog = false },
                onConfirmed = { locales ->
                    val newValue = locales.joinToString(Separators.KV) { it.toLanguageTag() }
                    setCurrentSubtype(
                        if (newValue.isEmpty()) currentSubtype.without(ExtraValue.SECONDARY_LOCALES)
                        else currentSubtype.with(ExtraValue.SECONDARY_LOCALES, newValue)
                    )
                },
                title = { Text(stringResource(R.string.locales_with_dict)) },
                items = availableLocalesForScript,
                initialSelection = currentSubtype.getExtraValueOf(ExtraValue.SECONDARY_LOCALES)
                    ?.split(Separators.KV)?.map { it.constructLocale() }.orEmpty(),
                getItemName = { it.localizedDisplayName(ctx.resources) }
            )
        if (showKeyOrderDialog) {
            val setting = currentSubtype.getExtraValueOf(ExtraValue.POPUP_ORDER)
            PopupOrderDialog(
                onDismissRequest = { showKeyOrderDialog = false },
                initialValue = setting ?: prefs.getString(
                    Settings.PREF_POPUP_KEYS_ORDER,
                    Defaults.PREF_POPUP_KEYS_ORDER
                ) ?: Defaults.PREF_POPUP_KEYS_ORDER,
                title = stringResource(R.string.popup_order),
                showDefault = setting != null,
                onConfirmed = {
                    setCurrentSubtype(
                        if (it == null) currentSubtype.without(ExtraValue.POPUP_ORDER)
                        else currentSubtype.with(ExtraValue.POPUP_ORDER, it)
                    )
                }
            )
        }
        if (showHintOrderDialog) {
            val setting = currentSubtype.getExtraValueOf(ExtraValue.HINT_ORDER)
            PopupOrderDialog(
                onDismissRequest = { showHintOrderDialog = false },
                initialValue = setting ?: prefs.getString(
                    Settings.PREF_POPUP_KEYS_LABELS_ORDER,
                    Defaults.PREF_POPUP_KEYS_LABELS_ORDER
                ) ?: Defaults.PREF_POPUP_KEYS_LABELS_ORDER,
                title = stringResource(R.string.hint_source),
                showDefault = setting != null,
                onConfirmed = {
                    setCurrentSubtype(
                        if (it == null) currentSubtype.without(ExtraValue.HINT_ORDER)
                        else currentSubtype.with(ExtraValue.HINT_ORDER, it)
                    )
                }
            )
        }
        if (showMorePopupsDialog) {
            val items = listOf(POPUP_KEYS_NORMAL, POPUP_KEYS_MAIN, POPUP_KEYS_MORE, POPUP_KEYS_ALL)
            val explicitValue = currentSubtype.getExtraValueOf(ExtraValue.MORE_POPUPS)
            val value = explicitValue ?: prefs.getString(Settings.PREF_MORE_POPUP_KEYS, Defaults.PREF_MORE_POPUP_KEYS)
            ListPickerDialog(
                onDismissRequest = { showMorePopupsDialog = false },
                items = items,
                getItemName = { stringResource(morePopupKeysResId(it)) },
                selectedItem = value,
                onItemSelected = { setCurrentSubtype(currentSubtype.with(ExtraValue.MORE_POPUPS, it)) }
            )
        }
    }
}


// from ReorderSwitchPreference
@Composable
private fun PopupOrderDialog(
    onDismissRequest: () -> Unit,
    initialValue: String,
    onConfirmed: (String?) -> Unit,
    title: String,
    showDefault: Boolean
) {
    class KeyAndState(var name: String, initialState: Boolean) {
        var state by mutableStateOf(initialState)
    }
    val items = remember(initialValue) {
        withMoreSymbols(initialValue).split(Separators.ENTRY).map {
            KeyAndState(it.substringBefore(Separators.KV), it.substringAfter(Separators.KV).toBoolean())
        }
    }
    val ctx = LocalContext.current
    ReorderDialog(
        onConfirmed = { reorderedItems ->
            val value = reorderedItems.joinToString(Separators.ENTRY) { it.name + Separators.KV + it.state }
            onConfirmed(value)
        },
        onDismissRequest = onDismissRequest,
        onNeutral = { onDismissRequest(); onConfirmed(null) },
        neutralButtonText = if (showDefault) stringResource(R.string.button_default) else null,
        items = items,
        title = { Text(title) },
        displayItem = { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                KeyboardIconsSet.instance.GetIcon(item.name)
                val text = item.name.lowercase().getStringResourceOrName("popup_keys_", ctx)
                Text(text, Modifier.weight(1f))
                key(item.name) {
                    Switch(
                        checked = item.state,
                        onCheckedChange = { item.state = it }
                    )
                }
            }
        },
        getKey = { it.name }
    )
}

@Composable
private fun MainLayoutRow(
    currentSubtype: SettingsSubtype,
    customLayouts: List<String>,
    setCurrentSubtype: (SettingsSubtype) -> Unit,
) {
    val ctx = LocalContext.current
    WithSmallTitle(stringResource(R.string.keyboard_layout_set)) {
        val appLayouts = LayoutUtils.getAvailableLayouts(LayoutType.MAIN, ctx, currentSubtype.locale)
        var showAddLayoutDialog by remember { mutableStateOf(false) }
        var showLayoutEditDialog: Pair<String, String?>? by remember { mutableStateOf(null) }
        val layoutPicker = layoutFilePicker { content, name ->
            showLayoutEditDialog = (name ?: "new layout") to content
        }
        DropDownField(
            items = appLayouts + customLayouts,
            selectedItem = currentSubtype.mainLayoutName() ?: SubtypeLocaleUtils.QWERTY,
            onSelected = { layout ->
                // if the locale defaults to qwerty, use it as implicit default to avoid creating unnecessary additional subtypes
                if (layout == SubtypeLocaleUtils.QWERTY
                    && SubtypeSettings.getResourceSubtypesForLocale(currentSubtype.locale).any { it.mainLayoutName() == null })
                    setCurrentSubtype(currentSubtype.withoutLayout(LayoutType.MAIN))
                else setCurrentSubtype(currentSubtype.withLayout(LayoutType.MAIN, layout))
            },
            extraButton = {
                IconButton({ showAddLayoutDialog = true })
                { Icon(painterResource(R.drawable.ic_plus), stringResource(R.string.button_title_add_custom_layout)) }
            }
        ) {
            var showLayoutDeleteDialog by remember { mutableStateOf(false) }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.widthIn(min = 200.dp).fillMaxWidth()
            ) {
                Text(SubtypeLocaleUtils.getLayoutDisplayNameInSystemLocale(it, currentSubtype.locale))
                Row (verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ showLayoutEditDialog = it to null }) { Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.edit_layout)) }
                    if (it in customLayouts)
                        IconButton({ showLayoutDeleteDialog = true }) { Icon(painterResource(R.drawable.ic_bin), stringResource(R.string.delete)) }
                }
            }
            if (showLayoutDeleteDialog) {
                val others = SubtypeSettings.getAdditionalSubtypes().filter { st -> st.mainLayoutName() == it }
                    .any { st -> st.toSettingsSubtype() != currentSubtype }
                ConfirmationDialog(
                    onDismissRequest = { showLayoutDeleteDialog = false },
                    confirmButtonText = stringResource(R.string.delete),
                    title = { Text(stringResource(R.string.delete_layout, LayoutUtilsCustom.getDisplayName(it))) },
                    content = { if (others) Text(stringResource(R.string.layout_in_use)) },
                    onConfirmed = {
                        if (it == currentSubtype.mainLayoutName()) {
                            // similar to what is done in SubtypeSettings.onRenameLayout
                            val defaultLayout = SubtypeSettings.getResourceSubtypesForLocale(currentSubtype.locale).firstOrNull()?.mainLayoutName()
                            val newSubtype = if (defaultLayout == null) currentSubtype.withoutLayout(LayoutType.MAIN)
                                else currentSubtype.withLayout(LayoutType.MAIN, defaultLayout)
                            setCurrentSubtype(newSubtype)
                        }
                        LayoutUtilsCustom.deleteLayout(it, LayoutType.MAIN, ctx)
                        (ctx.getActivity() as? SettingsActivity)?.prefChanged()
                    }
                )
            }
        }
        val layoutEditDialog = showLayoutEditDialog
        if (layoutEditDialog != null) {
            val layoutName = layoutEditDialog.first
            val startContent = layoutEditDialog.second
                ?: if (layoutName in appLayouts) LayoutUtils.getContentWithPlus(layoutName, currentSubtype.locale, ctx)
                else null
            LayoutEditDialog(
                onDismissRequest = { showLayoutEditDialog = null },
                layoutType = LayoutType.MAIN,
                initialLayoutName = layoutName,
                startContent = startContent,
                locale = currentSubtype.locale,
                isNameValid = { it !in customLayouts },
                onEdited = {
                    if (layoutName !in customLayouts // edited a built-in layout, set new one as current
                        || layoutName != it && layoutName == currentSubtype.mainLayoutName() // layout name for current subtype changed
                        )
                        setCurrentSubtype(currentSubtype.withLayout(LayoutType.MAIN, it))
                }
            )
        }
        if (showAddLayoutDialog) {
            val wikiLink = stringResource(R.string.dictionary_link_text).withHtmlLink(Links.LAYOUT_WIKI_URL)
            val layoutText = stringResource(R.string.message_add_custom_layout, wikiLink).htmlToAnnotated()
            val discussionLink = stringResource(R.string.discussion_section_link).withHtmlLink(Links.CUSTOM_LAYOUTS)
            val discussionSectionText = stringResource(R.string.get_layouts_message, discussionLink).htmlToAnnotated()
            val keycodesLink = stringResource(R.string.keycodes_link_text).withHtmlLink(Links.KEYCODES_URL)
            val keycodesSectionText = stringResource(R.string.message_keycodes_reference, keycodesLink).htmlToAnnotated()
            val annotated = layoutText + AnnotatedString("\n") + discussionSectionText + AnnotatedString("\n") + keycodesSectionText

            ConfirmationDialog(
                onDismissRequest = { showAddLayoutDialog = false },
                title = { Text(stringResource(R.string.button_title_add_custom_layout)) },
                content = { Text(annotated) },
                onConfirmed = { showLayoutEditDialog = "new layout" to "" },
                neutralButtonText = stringResource(R.string.button_import),
                onNeutral = {
                    showAddLayoutDialog = false
                    layoutPicker.launch(layoutIntent)
                }
            )
        }
    }
}

private fun getAvailableSecondaryLocales(context: Context, mainLocale: Locale): List<Locale> =
    getDictionaryLocales(context).filter { it != mainLocale && it.script() == mainLocale.script() }

@Preview
@Composable
private fun Preview() {
    initPreview(LocalContext.current)
    Theme(previewDark) {
        Surface {
            SubtypeScreen(SettingsSubtype(Locale.ENGLISH, "")) { }
        }
    }
}
