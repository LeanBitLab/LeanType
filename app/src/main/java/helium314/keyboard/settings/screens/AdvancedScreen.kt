/*
 * Copyright (C) 2026 LeanBitLab
 * SPDX-License-Identifier: GPL-3.0-only
 */
package helium314.keyboard.settings.screens

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.emoji.SupportedEmojis
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.DebugSettings
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.fineTuneExpanded
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.NextScreenIcon
import helium314.keyboard.settings.SettingsContainer
import helium314.keyboard.settings.preferences.ListPreference
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsDestination
import helium314.keyboard.settings.dialogs.TextInputDialog
import helium314.keyboard.settings.dialogs.ListPickerDialog
import helium314.keyboard.settings.preferences.SliderPreference
import helium314.keyboard.settings.preferences.SwitchPreference
import helium314.keyboard.settings.Theme

import helium314.keyboard.settings.preferences.BackupRestorePreference
import helium314.keyboard.settings.preferences.ExpandablePreference
import helium314.keyboard.settings.preferences.LoadGestureLibPreference
import helium314.keyboard.settings.previewDark
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import helium314.keyboard.settings.FeedbackManager
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.getActivity
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import java.util.Locale


@Composable
fun AdvancedSettingsScreen(
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val activity = ctx.getActivity() as? SettingsActivity
    val prefChanged = (activity?.prefChanged ?: MutableStateFlow(0)).collectAsState()

    val fineTuneAdvancedExpanded = fineTuneExpanded(prefs, Settings.PREF_EXPAND_FINE_TUNE_ADVANCED, Defaults.PREF_EXPAND_FINE_TUNE_ADVANCED)

    val items = remember(fineTuneAdvancedExpanded, prefChanged.value) {
        listOfNotNull(
            // Primary
            Settings.PREF_ALWAYS_INCOGNITO_MODE,
            Settings.PREF_DISABLE_NETWORK,
            SettingsWithoutKey.APP_QUIRKS,
            SettingsWithoutKey.BACKGROUND_SERVICES,
            SettingsWithoutKey.BACKUP_RESTORE,
            if (BuildConfig.DEBUG || prefs.getBoolean(DebugSettings.PREF_SHOW_DEBUG_SETTINGS, Defaults.PREF_SHOW_DEBUG_SETTINGS))
                SettingsWithoutKey.DEBUG_SETTINGS else null,
            Settings.PREF_EXPAND_FINE_TUNE_ADVANCED,

            // Fine-tune physical keyboards & experimental
            if (fineTuneAdvancedExpanded) Settings.PREF_PHYSICAL_KEYBOARD_LAYOUT else null,
            if (fineTuneAdvancedExpanded) Settings.PREF_PHYSICAL_KEY_LONG_PRESS_POPUP else null,
            if (fineTuneAdvancedExpanded) Settings.PREF_ENABLE_EMOJI_ALT_PHYSICAL_KEY else null,
            if (fineTuneAdvancedExpanded) Settings.PREF_PHYSICAL_KEYBOARD_SUGGESTION_SHORTCUTS else null,
            if (fineTuneAdvancedExpanded) R.string.settings_category_experimental else null,
            if (fineTuneAdvancedExpanded) Settings.PREF_EMOJI_MAX_SDK else null,
            if (fineTuneAdvancedExpanded) Settings.PREF_URL_DETECTION else null,
        )
    }
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_advanced),
        settings = items
    )
}

// Settings defined below but shown on other screens: each list is registered with the screen
// that shows it, so a long press in the search opens that screen and not the advanced one.
private val translationSettingKeys = setOf(
    SettingsWithoutKey.TRANSLATION_ENGINE,
    SettingsWithoutKey.TRANSLATION_SOURCE_LANGUAGE,
    SettingsWithoutKey.GEMINI_TARGET_LANGUAGE,
)
private val aiIntegrationSettingKeys = setOf(
    SettingsWithoutKey.GEMINI_API_KEY, SettingsWithoutKey.GEMINI_MODEL, SettingsWithoutKey.AI_PROVIDER,
    SettingsWithoutKey.GROQ_TOKEN, SettingsWithoutKey.GROQ_MODEL,
    SettingsWithoutKey.HUGGINGFACE_TOKEN, SettingsWithoutKey.HUGGINGFACE_MODEL, SettingsWithoutKey.HUGGINGFACE_ENDPOINT,
    SettingsWithoutKey.OPENAI_USE_MAX_COMPLETION_TOKENS, SettingsWithoutKey.OPENAI_OMIT_TEMPERATURE,
    SettingsWithoutKey.AI_ALLOW_INSECURE_CONNECTIONS, SettingsWithoutKey.CLOUD_AI_MAX_TOKENS,
    SettingsWithoutKey.TRANSLATE_GEMINI_MODEL, SettingsWithoutKey.TRANSLATE_GROQ_MODEL, SettingsWithoutKey.TRANSLATE_HUGGINGFACE_MODEL,
    SettingsWithoutKey.VOICE_GEMINI_MODEL, SettingsWithoutKey.VOICE_GROQ_MODEL, SettingsWithoutKey.VOICE_HUGGINGFACE_MODEL,
    SettingsWithoutKey.CUSTOM_AI_KEYS, SettingsWithoutKey.LOAD_OFFLINE_AI_PLUGIN,
    SettingsWithoutKey.OFFLINE_KEEP_MODEL_LOADED, SettingsWithoutKey.OFFLINE_MODEL_PATH,
)

fun createAdvancedScreenSettings(context: Context) =
    createAdvancedSettings(context).filter { it.key !in aiIntegrationSettingKeys && it.key !in translationSettingKeys }

fun createAIIntegrationSettings(context: Context) = createAdvancedSettings(context).filter { it.key in aiIntegrationSettingKeys }

fun createTranslationSettings(context: Context) = createAdvancedSettings(context).filter { it.key in translationSettingKeys }

/** Keeps the saved model in a fetched model list, so the setting still shows it if the provider no longer lists it */
private fun withSavedModel(items: List<Pair<String, String>>, savedModel: String) =
    if (savedModel.isBlank() || items.any { it.second == savedModel }) items else items + (savedModel to savedModel)

@SuppressLint("ApplySharedPref")
private fun createAdvancedSettings(context: Context) = listOfNotNull(
    Setting(context, Settings.PREF_ALWAYS_INCOGNITO_MODE,
        R.string.incognito, R.string.prefs_force_incognito_mode_summary)
    {
        SwitchPreference(it, Defaults.PREF_ALWAYS_INCOGNITO_MODE) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_PHYSICAL_KEYBOARD_LAYOUT, R.string.prefs_physical_keyboard_layout,
        R.string.prefs_physical_keyboard_layout_summary) { setting ->
        val items = listOf(
            stringResource(R.string.physical_keyboard_layout_match_soft) to Defaults.PREF_PHYSICAL_KEYBOARD_LAYOUT,
            stringResource(R.string.physical_keyboard_layout_system_default) to "system_default",
            "AZERTY (French)" to "azerty",
            "QWERTZ (German)" to "qwertz",
            "QWERTY" to "qwerty",
            "Dvorak" to "dvorak",
            "Colemak" to "colemak",
            "Colemak Mod-DH" to "colemak_dh",
            "Workman" to "workman",
            "Bépo (French)" to "bepo",
            "PC QWERTY" to "pcqwerty",
        )
        ListPreference(setting, items, Defaults.PREF_PHYSICAL_KEYBOARD_LAYOUT)
    },
    Setting(context, Settings.PREF_PHYSICAL_KEY_LONG_PRESS_POPUP, R.string.prefs_physical_key_long_press_popup,
        R.string.prefs_physical_key_long_press_popup_summary)
    {
        SwitchPreference(it, Defaults.PREF_PHYSICAL_KEY_LONG_PRESS_POPUP)
    },
    Setting(context, Settings.PREF_ENABLE_EMOJI_ALT_PHYSICAL_KEY, R.string.prefs_enable_emoji_alt_physical_key,
        R.string.prefs_enable_emoji_alt_physical_key_summary)
    {
        SwitchPreference(it, Defaults.PREF_ENABLE_EMOJI_ALT_PHYSICAL_KEY)
    },
    Setting(context, Settings.PREF_PHYSICAL_KEYBOARD_SUGGESTION_SHORTCUTS, R.string.prefs_physical_keyboard_suggestion_shortcuts,
        R.string.prefs_physical_keyboard_suggestion_shortcuts_summary) { setting ->
        val items = listOf(
            stringResource(R.string.physical_keyboard_shortcut_disabled) to "disabled",
            stringResource(R.string.physical_keyboard_shortcut_alt) to "alt",
            stringResource(R.string.physical_keyboard_shortcut_ctrl) to "ctrl",
            stringResource(R.string.physical_keyboard_shortcut_number) to "number",
        )
        ListPreference(setting, items, Defaults.PREF_PHYSICAL_KEYBOARD_SUGGESTION_SHORTCUTS)
    },
    Setting(context, SettingsWithoutKey.BACKUP_RESTORE, R.string.backup_restore_title) {
        BackupRestorePreference(it)
    },
    Setting(context, SettingsWithoutKey.APP_QUIRKS, R.string.app_quirks_title) {
        Preference(
            name = it.title,
            description = stringResource(R.string.app_quirks_summary),
            onClick = { SettingsDestination.navigateTo(SettingsDestination.AppQuirks) }
        ) { NextScreenIcon() }
    },
    Setting(context, SettingsWithoutKey.BACKGROUND_SERVICES, R.string.background_services_title) {
        Preference(
            name = it.title,
            description = stringResource(R.string.background_services_summary),
            onClick = { SettingsDestination.navigateTo(SettingsDestination.BackgroundServices) }
        ) { NextScreenIcon() }
    },
    Setting(context, SettingsWithoutKey.DEBUG_SETTINGS, R.string.debug_settings_title) {
        Preference(
            name = it.title,
            onClick = { SettingsDestination.navigateTo(SettingsDestination.Debug) }
        ) { NextScreenIcon() }
    },
    Setting(context, Settings.PREF_EMOJI_MAX_SDK, R.string.prefs_key_emoji_max_sdk) { setting ->
        val ctx = LocalContext.current
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = 0,
            range = 21f..35f,
            description = {
                "Android " + when(it) {
                    21 -> "5.0"
                    22 -> "5.1"
                    23 -> "6"
                    24 -> "7.0"
                    25 -> "7.1"
                    26 -> "8.0"
                    27 -> "8.1"
                    28 -> "9"
                    29 -> "10"
                    30 -> "11"
                    31 -> "12"
                    32 -> "12L"
                    33 -> "13"
                    34 -> "14"
                    35 -> "15"
                    else -> "version unknown"
                }
            },
            onConfirmed = {
                SupportedEmojis.load(ctx)
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
            }
        )
    },
    Setting(context, Settings.PREF_URL_DETECTION, R.string.url_detection_title, R.string.url_detection_summary) {
        SwitchPreference(it, Defaults.PREF_URL_DETECTION)
    },
    Setting(context, Settings.PREF_EXPAND_FINE_TUNE_ADVANCED,
        R.string.fine_tune_advanced_title, R.string.fine_tune_advanced_summary
    ) {
        ExpandablePreference(it, Defaults.PREF_EXPAND_FINE_TUNE_ADVANCED)
    },

    Setting(context, SettingsWithoutKey.GEMINI_API_KEY, R.string.gemini_api_key_title, R.string.gemini_api_key_summary) { setting ->
        var showDialog by rememberSaveable { mutableStateOf(false) }
        val ctx = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
        Preference(
            name = setting.title,
            description = if (service.hasApiKey()) stringResource(R.string.key_set) else stringResource(R.string.gemini_api_key_summary),
            onClick = { showDialog = true }
        )
        if (showDialog) {
            TextInputDialog(
                onDismissRequest = { showDialog = false },
                textInputLabel = { Text(stringResource(R.string.gemini_api_key_hint)) },
                initialText = service.getApiKey() ?: "",
                onConfirmed = { service.setApiKey(it) },
                title = { Text(stringResource(R.string.gemini_api_key_title)) },
                neutralButtonText = if (service.hasApiKey()) stringResource(R.string.delete) else null,
                onNeutral = { service.setApiKey(null) },
                extraContent = {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        androidx.compose.material3.Button(
                            onClick = {
                                val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://aistudio.google.com/app/apikey"))
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                ctx.startActivity(intent)
                            }
                        ) {
                            Text(stringResource(R.string.get_api_key))
                        }
                    }
                }
            )
        }
    },
    Setting(context, SettingsWithoutKey.GEMINI_MODEL, R.string.gemini_model_title, R.string.gemini_model_summary) { setting ->
        val ctx = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
        var items by remember { mutableStateOf(helium314.keyboard.latin.utils.ProofreadService.AVAILABLE_MODELS.map { it to it }) }
        var selectedModel by remember { mutableStateOf(service.getModelName()) }

        var isLoading by remember { mutableStateOf(true) }

        LaunchedEffect(Unit) {
            val models = service.fetchAvailableModels(helium314.keyboard.latin.utils.ProofreadService.AIProvider.GEMINI)
            items = withSavedModel(models.map { it to it }, selectedModel)
            isLoading = false
        }

        ListPreference(
            setting = setting,
            items = items,
            isLoading = isLoading,
            default = selectedModel,
            onChanged = { newModel ->
                service.setModelName(newModel)
                selectedModel = newModel
            }
        )
    },
    Setting(context, SettingsWithoutKey.AI_PROVIDER, R.string.ai_provider_title, R.string.ai_provider_summary) { setting ->
        val ctx = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
        val items = listOf(
            ctx.getString(R.string.ai_provider_huggingface) to helium314.keyboard.latin.utils.ProofreadService.AIProvider.GROQ.name,
            ctx.getString(R.string.ai_provider_gemini) to helium314.keyboard.latin.utils.ProofreadService.AIProvider.GEMINI.name,
            ctx.getString(R.string.ai_provider_openai) to helium314.keyboard.latin.utils.ProofreadService.AIProvider.OPENAI.name
        )
        var selectedProvider by remember { mutableStateOf(service.getProvider().name) }
        ListPreference(
            setting = setting,
            items = items,
            default = selectedProvider,
            onChanged = { newProvider ->
                service.setProvider(helium314.keyboard.latin.utils.ProofreadService.AIProvider.valueOf(newProvider))
                selectedProvider = newProvider
                // Provider change is reflected on the AI Integration screen the next
                // time the user navigates there; the screen reads provider on
                // each composition.
            }
        )
    },
    Setting(context, SettingsWithoutKey.GROQ_TOKEN, R.string.groq_token_title, R.string.groq_token_summary) { setting ->
        var showDialog by rememberSaveable { mutableStateOf(false) }
        val ctx = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
        var hasToken by remember { mutableStateOf(service.getGroqToken() != null) }
        
        Preference(
            name = setting.title,
            description = if (hasToken) stringResource(R.string.key_set) else stringResource(R.string.key_not_set),
            onClick = { showDialog = true }
        )
        if (showDialog) {
            TextInputDialog(
                onDismissRequest = { showDialog = false },
                textInputLabel = { Text(stringResource(R.string.groq_token_hint)) },
                initialText = service.getGroqToken() ?: "",
                onConfirmed = { 
                    service.setGroqToken(it)
                    hasToken = true
                },
                title = { Text(stringResource(R.string.groq_token_title)) },
                neutralButtonText = if (hasToken) stringResource(R.string.delete) else null,
                onNeutral = { 
                    service.setGroqToken(null)
                    hasToken = false
                },
                extraContent = {
                    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                    TextButton(
                        onClick = { uriHandler.openUri("https://console.groq.com/keys") }
                    ) {
                        Text(stringResource(R.string.get_groq_key))
                    }
                }
            )
        }
    },
    Setting(context, SettingsWithoutKey.HUGGINGFACE_TOKEN, R.string.huggingface_token_title, R.string.huggingface_token_summary) { setting ->
        var showDialog by rememberSaveable { mutableStateOf(false) }
        val ctx = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
        Preference(
            name = setting.title,
            description = if (service.getHuggingFaceToken() != null) stringResource(R.string.key_set) else stringResource(R.string.key_not_set),
            onClick = { showDialog = true }
        )
        if (showDialog) {
            TextInputDialog(
                onDismissRequest = { showDialog = false },
                textInputLabel = { Text(stringResource(R.string.huggingface_token_hint)) },
                initialText = service.getHuggingFaceToken() ?: "",
                onConfirmed = { service.setHuggingFaceToken(it) },
                title = { Text(stringResource(R.string.huggingface_token_title)) },
                neutralButtonText = if (service.getHuggingFaceToken() != null) stringResource(R.string.delete) else null,
                onNeutral = { service.setHuggingFaceToken(null) },
                extraContent = {
                    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                    TextButton(
                        onClick = { uriHandler.openUri("https://huggingface.co/settings/tokens") }
                    ) {
                        Text(stringResource(R.string.get_huggingface_key))
                    }
                }
            )
        }
    },
    Setting(context, SettingsWithoutKey.HUGGINGFACE_MODEL, R.string.huggingface_model_title, R.string.huggingface_model_summary) { setting ->
        var showDialog by rememberSaveable { mutableStateOf(false) }
        val ctx = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
        Preference(
            name = setting.title,
            description = service.getHuggingFaceModel(),
            onClick = { showDialog = true }
        )
        if (showDialog) {
            TextInputDialog(
                onDismissRequest = { showDialog = false },
                textInputLabel = { Text(stringResource(R.string.huggingface_model_hint)) },
                initialText = service.getHuggingFaceModel(),
                onConfirmed = { service.setHuggingFaceModel(it) },
                title = { Text(stringResource(R.string.huggingface_model_title)) }
            )
        }
    },
    Setting(context, SettingsWithoutKey.GROQ_MODEL, R.string.huggingface_model_title, R.string.huggingface_model_summary) { setting ->
        val ctx = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
        var items by remember { mutableStateOf(helium314.keyboard.latin.utils.GroqModels.AVAILABLE_MODELS.map { it to it }) }
        var selectedModel by remember { mutableStateOf(service.getGroqModel()) }

        var isLoading by remember { mutableStateOf(true) }

        LaunchedEffect(Unit) {
            val models = service.fetchAvailableModels(helium314.keyboard.latin.utils.ProofreadService.AIProvider.GROQ)
            items = withSavedModel(models.map { it to it }, selectedModel)
            isLoading = false
        }
        
        ListPreference(
            setting = setting,
            items = items,
            isLoading = isLoading,
            default = selectedModel,
            onChanged = { newModel ->
                service.setGroqModel(newModel)
                selectedModel = newModel
            }
        )
    },
    Setting(context, SettingsWithoutKey.HUGGINGFACE_ENDPOINT, R.string.huggingface_endpoint_title, R.string.huggingface_endpoint_summary) { setting ->
        var showDialog by rememberSaveable { mutableStateOf(false) }
        val ctx = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
        Preference(
            name = setting.title,
            description = service.getHuggingFaceEndpoint(),
            onClick = { showDialog = true }
        )
        if (showDialog) {
            TextInputDialog(
                onDismissRequest = { showDialog = false },
                textInputLabel = { Text(stringResource(R.string.huggingface_endpoint_hint)) },
                initialText = service.getHuggingFaceEndpoint(),
                onConfirmed = { service.setHuggingFaceEndpoint(it) },
                title = { Text(stringResource(R.string.huggingface_endpoint_title)) }
            )
        }
    },
    Setting(context, SettingsWithoutKey.OPENAI_USE_MAX_COMPLETION_TOKENS, R.string.openai_use_max_completion_tokens_title, R.string.openai_use_max_completion_tokens_summary) { setting ->
        SwitchPreference(setting, Defaults.PREF_OPENAI_USE_MAX_COMPLETION_TOKENS)
    },
    Setting(context, SettingsWithoutKey.OPENAI_OMIT_TEMPERATURE, R.string.openai_omit_temperature_title, R.string.openai_omit_temperature_summary) { setting ->
        SwitchPreference(setting, Defaults.PREF_OPENAI_OMIT_TEMPERATURE)
    },
    Setting(context, SettingsWithoutKey.AI_ALLOW_INSECURE_CONNECTIONS, R.string.ai_allow_insecure_connections_title, R.string.ai_allow_insecure_connections_summary) { setting ->
        SwitchPreference(setting, Defaults.PREF_AI_ALLOW_INSECURE_CONNECTIONS)
    },
    Setting(context, SettingsWithoutKey.CLOUD_AI_MAX_TOKENS, R.string.cloud_ai_max_tokens_title, R.string.cloud_ai_max_tokens_summary) {
        val prefs = context.prefs()
        var maxTokens by remember { mutableStateOf(prefs.getInt(Settings.PREF_CLOUD_AI_MAX_TOKENS, Defaults.PREF_CLOUD_AI_MAX_TOKENS)) }
        var showListDialog by rememberSaveable { mutableStateOf(false) }
        var showCustomDialog by rememberSaveable { mutableStateOf(false) }

        val tokenEntries = context.resources.getStringArray(R.array.cloud_ai_max_tokens_entries)
        val tokenValues = context.resources.getStringArray(R.array.cloud_ai_max_tokens_values).map { it.toInt() }
        val tokenItems = tokenEntries.zip(tokenValues)

        val currentItem = tokenItems.firstOrNull { it.second == maxTokens }
        val description = currentItem?.first ?: context.getString(R.string.cloud_ai_max_tokens_custom_desc, maxTokens)

        Preference(
            name = context.getString(R.string.cloud_ai_max_tokens_title),
            description = description,
            onClick = { showListDialog = true }
        )

        val dialogItems = tokenItems + (context.getString(R.string.cloud_ai_max_tokens_custom_option) to -1)

        if (showListDialog) {
            ListPickerDialog(
                onDismissRequest = { showListDialog = false },
                items = dialogItems,
                onItemSelected = {
                    showListDialog = false
                    if (it.second == -1) {
                        showCustomDialog = true
                    } else {
                        maxTokens = it.second
                        prefs.edit().putInt(Settings.PREF_CLOUD_AI_MAX_TOKENS, it.second).apply()
                    }
                },
                selectedItem = currentItem ?: dialogItems.last(),
                title = { Text(context.getString(R.string.cloud_ai_max_tokens_title)) },
                getItemName = { it.first }
            )
        }

        if (showCustomDialog) {
            TextInputDialog(
                onDismissRequest = { showCustomDialog = false },
                onConfirmed = { text ->
                    showCustomDialog = false
                    val value = text.toIntOrNull()
                    if (value != null && value > 0) {
                        maxTokens = value
                        prefs.edit().putInt(Settings.PREF_CLOUD_AI_MAX_TOKENS, value).apply()
                    }
                },
                title = { Text(context.getString(R.string.cloud_ai_max_tokens_title)) },
                initialText = if (maxTokens !in tokenValues) maxTokens.toString() else "",
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                checkTextValid = { text ->
                    val value = text.toIntOrNull()
                    value != null && value > 0
                }
            )
        }
    },
    if (BuildConfig.FLAVOR != "offline" || android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
        Setting(context, SettingsWithoutKey.TRANSLATION_ENGINE, R.string.translation_engine_title, R.string.translation_engine_summary) { setting ->
            val isOfflineFlavor = BuildConfig.FLAVOR == "offline"
            val items = if (isOfflineFlavor) {
                listOf(
                    "Auto (Plugin if loaded, else Local AI)" to "auto",
                    "Translation Plugin" to "plugin",
                    "Built-in AI (Local GGUF)" to "ai"
                )
            } else {
                listOf(
                    "Auto (Plugin if loaded, else AI)" to "auto",
                    "Translation Plugin" to "plugin",
                    "Built-in AI (Gemini/Groq/OpenAI)" to "ai"
                )
            }
            ListPreference(
                setting = setting,
                items = items,
                default = "auto"
            )
        }
    } else null,
    Setting(context, SettingsWithoutKey.TRANSLATION_SOURCE_LANGUAGE, R.string.translate_source_language_title, R.string.translate_source_language_summary) { setting ->
        val ctx = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
        val languageNames = ctx.resources.getStringArray(helium314.keyboard.latin.R.array.translate_language_names)
        val languageCodes = ctx.resources.getStringArray(helium314.keyboard.latin.R.array.translate_language_codes)
        var selectedLanguage by remember { mutableStateOf(service.getSourceLanguage()) }
        var showPickerDialog by remember { mutableStateOf(false) }
        var showCustomDialog by remember { mutableStateOf(false) }
        var listVersion by remember { mutableStateOf(0) }

        val items = remember(selectedLanguage, listVersion) {
            val zipped = languageNames.zip(languageCodes).toMutableList()
            val history = helium314.keyboard.latin.utils.TranslationUtils.getLanguageHistory(ctx.prefs())
            val removed = helium314.keyboard.latin.utils.TranslationUtils.getRemovedLanguages(ctx.prefs())
            val filteredZipped = zipped.filter { it.first.lowercase() !in removed && it.second.lowercase() !in removed }.toMutableList()
            for (h in history.reversed()) {
                if (h.first.lowercase() !in removed && h.second.lowercase() !in removed && filteredZipped.none { helium314.keyboard.latin.utils.TranslationUtils.isSameLanguage(it, h) }) {
                    filteredZipped.add(0, h.first to h.second)
                }
            }
            if (selectedLanguage.isNotEmpty() && !selectedLanguage.equals("auto", ignoreCase = true) && filteredZipped.none { it.second.equals(selectedLanguage, ignoreCase = true) }) {
                filteredZipped.add(0, selectedLanguage to selectedLanguage)
            }
            filteredZipped.add(0, ctx.getString(R.string.translate_language_auto) to "auto")
            filteredZipped
        }

        val displayLabel = remember(selectedLanguage, items) {
            if (selectedLanguage.equals("auto", ignoreCase = true)) {
                ctx.getString(R.string.translate_language_auto)
            } else {
                val found = items.find { it.second.equals(selectedLanguage, ignoreCase = true) }
                if (found != null) {
                    "${found.first} (${found.second})"
                } else {
                    selectedLanguage
                }
            }
        }

        helium314.keyboard.settings.preferences.Preference(
            name = stringResource(R.string.translate_source_language_title),
            description = displayLabel,
            onClick = { showPickerDialog = true }
        )

        if (showPickerDialog) {
            ConfirmationDialog(
                onDismissRequest = { showPickerDialog = false },
                onConfirmed = { showPickerDialog = false },
                confirmButtonText = null,
                cancelButtonText = null,
                neutralButtonText = stringResource(R.string.translation_custom_language_button),
                onNeutral = {
                    showPickerDialog = false
                    showCustomDialog = true
                },
                title = { Text(stringResource(R.string.translate_source_language_title)) },
                content = {
                    androidx.compose.foundation.lazy.LazyColumn(
                        modifier = androidx.compose.ui.Modifier
                            .fillMaxWidth()
                            .heightIn(max = 350.dp)
                    ) {
                        items(items.size) { index ->
                            val (name, code) = items[index]
                            val isSelected = code.equals(selectedLanguage, ignoreCase = true)
                            val isDefault = languageCodes.contains(code) || code.equals("auto", ignoreCase = true)
                            androidx.compose.foundation.layout.Row(
                                modifier = androidx.compose.ui.Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        service.setSourceLanguage(code)
                                        ctx.prefs().edit().apply {
                                            putString(setting.key, code)
                                            putString(Settings.PREF_TRANSLATION_SOURCE_LANGUAGE, code)
                                        }.apply()
                                        if (!code.equals("auto", ignoreCase = true)) {
                                            helium314.keyboard.latin.utils.TranslationUtils.saveLanguageHistory(ctx.prefs(), name, code)
                                        }
                                        selectedLanguage = code
                                        showPickerDialog = false
                                    }
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                            ) {
                                androidx.compose.material3.RadioButton(
                                    selected = isSelected,
                                    onClick = {
                                        service.setSourceLanguage(code)
                                        ctx.prefs().edit().apply {
                                            putString(setting.key, code)
                                            putString(Settings.PREF_TRANSLATION_SOURCE_LANGUAGE, code)
                                        }.apply()
                                        if (!code.equals("auto", ignoreCase = true)) {
                                            helium314.keyboard.latin.utils.TranslationUtils.saveLanguageHistory(ctx.prefs(), name, code)
                                        }
                                        selectedLanguage = code
                                        showPickerDialog = false
                                    }
                                )
                                val itemText = if (code == "auto") name else "$name ($code)"
                                Text(
                                    text = itemText,
                                    modifier = androidx.compose.ui.Modifier
                                        .weight(1f)
                                        .padding(start = 8.dp)
                                )
                                if (!isDefault) {
                                    androidx.compose.material3.IconButton(
                                        onClick = {
                                            helium314.keyboard.latin.utils.TranslationUtils.removeLanguageHistory(ctx.prefs(), code)
                                            if (isSelected) {
                                                val fallback = "auto"
                                                service.setSourceLanguage(fallback)
                                                selectedLanguage = fallback
                                            }
                                            listVersion++
                                        }
                                    ) {
                                        androidx.compose.material3.Icon(
                                            painter = androidx.compose.ui.res.painterResource(R.drawable.ic_close),
                                            contentDescription = "Delete language"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            )
        }

        if (showCustomDialog) {
            TextInputDialog(
                onDismissRequest = { showCustomDialog = false },
                textInputLabel = { Text(stringResource(R.string.translation_custom_language_label)) },
                initialText = "",
                onConfirmed = { customLang ->
                    val trimmed = customLang.trim()
                    if (trimmed.isNotEmpty()) {
                        service.setSourceLanguage(trimmed)
                        ctx.prefs().edit().apply {
                            putString(setting.key, trimmed)
                            putString(Settings.PREF_TRANSLATION_SOURCE_LANGUAGE, trimmed)
                        }.apply()
                        helium314.keyboard.latin.utils.TranslationUtils.saveLanguageHistory(ctx.prefs(), trimmed, trimmed)
                        selectedLanguage = trimmed
                    }
                    showCustomDialog = false
                },
                title = { Text(stringResource(R.string.translation_add_custom_language_title)) }
            )
        }
    },
    Setting(context, SettingsWithoutKey.GEMINI_TARGET_LANGUAGE, R.string.translate_target_language_title, R.string.translate_target_language_summary) { setting ->
        val ctx = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
        val languageNames = ctx.resources.getStringArray(helium314.keyboard.latin.R.array.translate_language_names)
        val languageCodes = ctx.resources.getStringArray(helium314.keyboard.latin.R.array.translate_language_codes)
        var selectedLanguage by remember { mutableStateOf(service.getTargetLanguage()) }
        var showPickerDialog by remember { mutableStateOf(false) }
        var showCustomDialog by remember { mutableStateOf(false) }
        var listVersion by remember { mutableStateOf(0) }

        val items = remember(selectedLanguage, listVersion) {
            val zipped = languageNames.zip(languageCodes).toMutableList()
            val history = helium314.keyboard.latin.utils.TranslationUtils.getLanguageHistory(ctx.prefs())
            val removed = helium314.keyboard.latin.utils.TranslationUtils.getRemovedLanguages(ctx.prefs())
            val filteredZipped = zipped.filter { it.first.lowercase() !in removed && it.second.lowercase() !in removed }.toMutableList()
            for (h in history.reversed()) {
                if (h.first.lowercase() !in removed && h.second.lowercase() !in removed && filteredZipped.none { helium314.keyboard.latin.utils.TranslationUtils.isSameLanguage(it, h) }) {
                    filteredZipped.add(0, h.first to h.second)
                }
            }
            if (selectedLanguage.isNotEmpty() && !selectedLanguage.equals("keyboard", ignoreCase = true) && filteredZipped.none { it.second.equals(selectedLanguage, ignoreCase = true) }) {
                filteredZipped.add(0, selectedLanguage to selectedLanguage)
            }
            filteredZipped.add(0, ctx.getString(R.string.translate_language_keyboard) to "keyboard")
            filteredZipped
        }

        val displayLabel = remember(selectedLanguage, items) {
            if (selectedLanguage.equals("keyboard", ignoreCase = true) || selectedLanguage.equals("default", ignoreCase = true)) {
                ctx.getString(R.string.translate_language_keyboard)
            } else {
                val found = items.find { it.second.equals(selectedLanguage, ignoreCase = true) }
                if (found != null) {
                    "${found.first} (${found.second})"
                } else {
                    selectedLanguage
                }
            }
        }

        helium314.keyboard.settings.preferences.Preference(
            name = stringResource(R.string.translate_target_language_title),
            description = displayLabel,
            onClick = { showPickerDialog = true }
        )

        if (showPickerDialog) {
            ConfirmationDialog(
                onDismissRequest = { showPickerDialog = false },
                onConfirmed = { showPickerDialog = false },
                confirmButtonText = null,
                cancelButtonText = null,
                neutralButtonText = stringResource(R.string.translation_custom_language_button),
                onNeutral = {
                    showPickerDialog = false
                    showCustomDialog = true
                },
                title = { Text(stringResource(R.string.translate_target_language_title)) },
                content = {
                    androidx.compose.foundation.lazy.LazyColumn(
                        modifier = androidx.compose.ui.Modifier
                            .fillMaxWidth()
                            .heightIn(max = 350.dp)
                    ) {
                        items(items.size) { index ->
                            val (name, code) = items[index]
                            val isSelected = code.equals(selectedLanguage, ignoreCase = true)
                            val isDefault = languageCodes.contains(code) || code.equals("keyboard", ignoreCase = true)
                            androidx.compose.foundation.layout.Row(
                                modifier = androidx.compose.ui.Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        service.setTargetLanguage(code)
                                        ctx.prefs().edit().apply {
                                            putString(setting.key, code)
                                            putString(Settings.PREF_OFFLINE_TRANSLATE_TARGET_LANGUAGE, name)
                                        }.apply()
                                        if (!code.equals("keyboard", ignoreCase = true)) {
                                            helium314.keyboard.latin.utils.TranslationUtils.saveLanguageHistory(ctx.prefs(), name, code)
                                        }
                                        selectedLanguage = code
                                        showPickerDialog = false
                                    }
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                            ) {
                                androidx.compose.material3.RadioButton(
                                    selected = isSelected,
                                    onClick = {
                                        service.setTargetLanguage(code)
                                        ctx.prefs().edit().apply {
                                            putString(setting.key, code)
                                            putString(Settings.PREF_OFFLINE_TRANSLATE_TARGET_LANGUAGE, name)
                                        }.apply()
                                        if (!code.equals("keyboard", ignoreCase = true)) {
                                            helium314.keyboard.latin.utils.TranslationUtils.saveLanguageHistory(ctx.prefs(), name, code)
                                        }
                                        selectedLanguage = code
                                        showPickerDialog = false
                                    }
                                )
                                val itemText = if (code.equals("keyboard", ignoreCase = true) || code.equals("default", ignoreCase = true)) name else "$name ($code)"
                                Text(
                                    text = itemText,
                                    modifier = androidx.compose.ui.Modifier
                                        .weight(1f)
                                        .padding(start = 8.dp)
                                )
                                if (!isDefault) {
                                    androidx.compose.material3.IconButton(
                                        onClick = {
                                            helium314.keyboard.latin.utils.TranslationUtils.removeLanguageHistory(ctx.prefs(), code)
                                            if (isSelected) {
                                                val fallback = "keyboard"
                                                service.setTargetLanguage(fallback)
                                                selectedLanguage = fallback
                                            }
                                            listVersion++
                                        }
                                    ) {
                                        androidx.compose.material3.Icon(
                                            painter = androidx.compose.ui.res.painterResource(R.drawable.ic_close),
                                            contentDescription = "Delete language"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            )
        }

        if (showCustomDialog) {
            TextInputDialog(
                onDismissRequest = { showCustomDialog = false },
                textInputLabel = { Text(stringResource(R.string.translation_custom_language_label)) },
                initialText = "",
                onConfirmed = { customLang ->
                    val trimmed = customLang.trim()
                    if (trimmed.isNotEmpty()) {
                        service.setTargetLanguage(trimmed)
                        ctx.prefs().edit().apply {
                            putString(setting.key, trimmed)
                            putString(Settings.PREF_OFFLINE_TRANSLATE_TARGET_LANGUAGE, trimmed)
                        }.apply()
                        helium314.keyboard.latin.utils.TranslationUtils.saveLanguageHistory(ctx.prefs(), trimmed, trimmed)
                        selectedLanguage = trimmed
                    }
                    showCustomDialog = false
                },
                title = { Text(stringResource(R.string.translation_custom_target_language_title)) }
            )
        }
    },
    Setting(context, SettingsWithoutKey.TRANSLATE_GEMINI_MODEL, R.string.translate_model_title, R.string.translate_model_summary) { setting ->
        val ctx = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
        var items by remember { mutableStateOf(listOf(ctx.getString(R.string.default_proofreading) to "") + helium314.keyboard.latin.utils.ProofreadService.AVAILABLE_MODELS.map { it to it }) }
        var selectedModel by remember { mutableStateOf(service.getTranslateModelName()) }

        var isLoading by remember { mutableStateOf(true) }

        LaunchedEffect(Unit) {
            val models = service.fetchAvailableModels(helium314.keyboard.latin.utils.ProofreadService.AIProvider.GEMINI)
            items = withSavedModel(listOf(ctx.getString(R.string.default_proofreading) to "") + models.map { it to it }, selectedModel)
            isLoading = false
        }

        ListPreference(
            setting = setting,
            items = items,
            isLoading = isLoading,
            default = selectedModel,
            onChanged = { newModel ->
                service.setTranslateModelName(newModel)
                selectedModel = newModel
            }
        )
    },
    Setting(context, SettingsWithoutKey.TRANSLATE_GROQ_MODEL, R.string.translate_model_title, R.string.translate_model_summary) { setting ->
        val ctx = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
        var items by remember { mutableStateOf(listOf(ctx.getString(R.string.default_proofreading) to "") + helium314.keyboard.latin.utils.GroqModels.AVAILABLE_MODELS.map { it to it }) }
        var selectedModel by remember { mutableStateOf(service.getTranslateGroqModel()) }

        var isLoading by remember { mutableStateOf(true) }

        LaunchedEffect(Unit) {
            val models = service.fetchAvailableModels(helium314.keyboard.latin.utils.ProofreadService.AIProvider.GROQ)
            items = withSavedModel(listOf(ctx.getString(R.string.default_proofreading) to "") + models.map { it to it }, selectedModel)
            isLoading = false
        }
        
        ListPreference(
            setting = setting,
            items = items,
            isLoading = isLoading,
            default = selectedModel,
            onChanged = { newModel ->
                service.setTranslateGroqModel(newModel)
                selectedModel = newModel
            }
        )
    },
    Setting(context, SettingsWithoutKey.TRANSLATE_HUGGINGFACE_MODEL, R.string.translate_model_title, R.string.translate_model_summary) { setting ->
        var showDialog by rememberSaveable { mutableStateOf(false) }
        val ctx = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
        val currentModel = service.getTranslateHuggingFaceModel().ifBlank { ctx.getString(R.string.default_proofreading) }
        Preference(
            name = setting.title,
            description = currentModel,
            onClick = { showDialog = true }
        )
        if (showDialog) {
            TextInputDialog(
                onDismissRequest = { showDialog = false },
                textInputLabel = { Text(stringResource(R.string.huggingface_model_hint)) },
                initialText = service.getTranslateHuggingFaceModel(),
                onConfirmed = { service.setTranslateHuggingFaceModel(it) },
                title = { Text(stringResource(R.string.translate_model_title)) }
            )
        }
    },
    Setting(context, SettingsWithoutKey.VOICE_GEMINI_MODEL, R.string.voice_model_title, R.string.voice_model_summary) { setting ->
        val ctx = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
        val defaultGeminiLabel = remember(ctx) { "${ctx.getString(R.string.button_default)} (${helium314.keyboard.latin.utils.ProofreadService.DEFAULT_VOICE_GEMINI_MODEL})" }
        var items by remember { mutableStateOf(listOf(defaultGeminiLabel to "") + listOf("gemini-flash-latest", "gemini-2.5-flash", "gemini-flash-lite-latest").map { it to it }) }
        var selectedModel by remember { mutableStateOf(service.getVoiceGeminiModel()) }

        var isLoading by remember { mutableStateOf(true) }

        LaunchedEffect(Unit) {
            val models = service.fetchAvailableVoiceModels(helium314.keyboard.latin.utils.ProofreadService.AIProvider.GEMINI)
            items = withSavedModel(listOf(defaultGeminiLabel to "") + models.map { it to it }, selectedModel)
            isLoading = false
        }

        ListPreference(
            setting = setting,
            items = items,
            isLoading = isLoading,
            default = selectedModel,
            onChanged = { newModel ->
                service.setVoiceGeminiModel(newModel)
                selectedModel = newModel
            }
        )
    },
    Setting(context, SettingsWithoutKey.VOICE_GROQ_MODEL, R.string.voice_model_title, R.string.voice_model_summary) { setting ->
        val ctx = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
        val defaultGroqVoiceLabel = remember(ctx) { "${ctx.getString(R.string.button_default)} (whisper-large-v3-turbo)" }
        var items by remember { mutableStateOf(listOf(defaultGroqVoiceLabel to "") + helium314.keyboard.latin.utils.GroqModels.VOICE_MODELS.map { it to it }) }
        var selectedModel by remember { mutableStateOf(service.getVoiceGroqModel()) }

        var isLoading by remember { mutableStateOf(true) }

        LaunchedEffect(Unit) {
            val models = service.fetchAvailableVoiceModels(helium314.keyboard.latin.utils.ProofreadService.AIProvider.GROQ)
            items = withSavedModel(listOf(defaultGroqVoiceLabel to "") + models.map { it to it }, selectedModel)
            isLoading = false
        }

        ListPreference(
            setting = setting,
            items = items,
            isLoading = isLoading,
            default = selectedModel,
            onChanged = { newModel ->
                service.setVoiceGroqModel(newModel)
                selectedModel = newModel
            }
        )
    },
    Setting(context, SettingsWithoutKey.VOICE_HUGGINGFACE_MODEL, R.string.voice_model_title, R.string.voice_model_summary) { setting ->
        var showDialog by rememberSaveable { mutableStateOf(false) }
        val ctx = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
        val currentModel = service.getVoiceHuggingFaceModel().ifBlank { "Default (whisper-1)" }
        Preference(
            name = setting.title,
            description = currentModel,
            onClick = { showDialog = true }
        )
        if (showDialog) {
            TextInputDialog(
                onDismissRequest = { showDialog = false },
                textInputLabel = { Text(stringResource(R.string.huggingface_model_hint)) },
                initialText = service.getVoiceHuggingFaceModel(),
                onConfirmed = { service.setVoiceHuggingFaceModel(it) },
                title = { Text(stringResource(R.string.voice_model_title)) }
            )
        }
    },
    if (BuildConfig.FLAVOR == "standard" || BuildConfig.FLAVOR == "standardfull" || BuildConfig.FLAVOR == "offline") Setting(context, SettingsWithoutKey.CUSTOM_AI_KEYS, R.string.custom_ai_keys_title, R.string.custom_ai_keys_summary) {
        Preference(
            name = it.title,
            description = it.description,
            onClick = { SettingsDestination.navigateTo(SettingsDestination.CustomAIKeys) }
        ) { NextScreenIcon() }
    } else null,
    if (BuildConfig.FLAVOR == "offline") Setting(context, SettingsWithoutKey.LOAD_OFFLINE_AI_PLUGIN, R.string.load_offline_ai_plugin, R.string.load_offline_ai_plugin_summary) {
        val pluginVersion = helium314.keyboard.latin.ai.OfflineAiLoader.getPluginVersion(LocalContext.current) ?: "1.0"
        helium314.keyboard.settings.preferences.LoadOfflineAiPluginPreference(
            title = stringResource(R.string.load_offline_ai_plugin),
            summary = if (helium314.keyboard.latin.ai.OfflineAiLoader.hasPlugin(LocalContext.current)) stringResource(R.string.plugin_active_version_format, pluginVersion) else stringResource(R.string.load_offline_ai_plugin_summary),
            icon = R.drawable.ic_proofread
        )
    } else null,
    if (BuildConfig.FLAVOR == "offline") Setting(context, SettingsWithoutKey.OFFLINE_KEEP_MODEL_LOADED, R.string.offline_keep_model_loaded_title, R.string.offline_keep_model_loaded_summary) {
        SwitchPreference(it, Defaults.PREF_OFFLINE_KEEP_MODEL_LOADED)
    } else null,
    if (BuildConfig.FLAVOR == "offline") Setting(context, SettingsWithoutKey.OFFLINE_MODEL_PATH, R.string.offline_model_title, R.string.offline_model_summary) { setting ->
        val context = LocalContext.current
        val service = remember { helium314.keyboard.latin.utils.ProofreadService(context) }
        var modelPath by remember { mutableStateOf(service.getModelPath()) }
        
        // GGUF Model file picker
        val modelLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
            contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
        ) { uri ->
            uri?.let {
                try {
                     context.contentResolver.takePersistableUriPermission(it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (e: Exception) {
                     Log.e("AdvancedScreen", "Failed to take persistable permission", e)
                }
                service.setModelPath(it.toString())
                modelPath = it.toString()
                FeedbackManager.message(context, "Model selected")
            }
        }

        androidx.compose.foundation.layout.Column {
            Preference(
                name = "GGUF Model (.gguf)", 
                description = if (modelPath != null) service.getModelName() else "Required - select local GGUF model file",
                onClick = { modelLauncher.launch(arrayOf("application/octet-stream", "*/*")) }
            )

            if (modelPath != null) {
                Preference(
                    name = "Remove Model",
                    description = "Unload model and free memory",
                    onClick = { 
                        service.unloadModel()
                        service.setModelPath(null)
                        modelPath = null
                    }
                )
            }

            var showSystemPromptDialog by remember { mutableStateOf(false) }
            if (showSystemPromptDialog) {
                TextInputDialog(
                    title = { Text(stringResource(R.string.offline_system_instruction_title)) },
                    initialText = service.getSystemPrompt(),
                    checkTextValid = { true },
                    onConfirmed = { 
                        service.setSystemPrompt(it)
                        showSystemPromptDialog = false 
                    },
                    onDismissRequest = { showSystemPromptDialog = false }
                )
            }

            Preference(
                name = stringResource(R.string.offline_system_instruction_title),
                description = service.getSystemPrompt().takeIf { it.isNotBlank() } ?: stringResource(R.string.button_default),
                onClick = { showSystemPromptDialog = true }
            )

            var showTranslateSystemPromptDialog by remember { mutableStateOf(false) }
            if (showTranslateSystemPromptDialog) {
                TextInputDialog(
                    title = { Text(stringResource(R.string.offline_translate_system_instruction_title)) },
                    initialText = service.getTranslateSystemPrompt(),
                    checkTextValid = { true },
                    onConfirmed = { 
                        service.setTranslateSystemPrompt(it)
                        showTranslateSystemPromptDialog = false 
                    },
                    onDismissRequest = { showTranslateSystemPromptDialog = false }
                )
            }

            Preference(
                name = stringResource(R.string.offline_translate_system_instruction_title),
                description = service.getTranslateSystemPrompt().takeIf { it.isNotBlank() } ?: stringResource(R.string.button_default),
                onClick = { showTranslateSystemPromptDialog = true }
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            androidx.compose.material3.HorizontalDivider()
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Sampling Settings",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp)
            )

            // Temperature
            SliderPreference(
                name = stringResource(R.string.offline_temp_title),
                key = Settings.PREF_OFFLINE_TEMP,
                default = Defaults.PREF_OFFLINE_TEMP,
                range = 0.0f..2.0f,
                description = { String.format(Locale.getDefault(), "%.2f", it) }
            )

            // Top-P
            SliderPreference(
                name = stringResource(R.string.offline_top_p_title),
                key = Settings.PREF_OFFLINE_TOP_P,
                default = Defaults.PREF_OFFLINE_TOP_P,
                range = 0.0f..1.0f,
                description = { String.format(Locale.getDefault(), "%.2f", it) }
            )

            // Top-K
            SliderPreference(
                name = stringResource(R.string.offline_top_k_title),
                key = Settings.PREF_OFFLINE_TOP_K,
                default = Defaults.PREF_OFFLINE_TOP_K,
                range = 1.0f..100.0f,
                description = { it.toString() }
            )

            // Min-P
            SliderPreference(
                name = stringResource(R.string.offline_min_p_title),
                key = Settings.PREF_OFFLINE_MIN_P,
                default = Defaults.PREF_OFFLINE_MIN_P,
                range = 0.0f..1.0f,
                description = { String.format(Locale.getDefault(), "%.2f", it) }
            )

            // Thinking mode: models that can think do it before answering
            val thinkingSetting = Setting(context, Settings.PREF_OFFLINE_THINKING, R.string.offline_thinking_title, R.string.offline_thinking_summary) { }
            SwitchPreference(setting = thinkingSetting, default = Defaults.PREF_OFFLINE_THINKING)

            // Show Thinking
            val showThinkingSetting = Setting(context, Settings.PREF_OFFLINE_SHOW_THINKING, R.string.offline_show_thinking_title, R.string.offline_show_thinking_summary) { }
            SwitchPreference(
                setting = showThinkingSetting,
                default = Defaults.PREF_OFFLINE_SHOW_THINKING
            )

            // ponytail: custom max tokens option
            val prefs = context.prefs()
            var maxTokens by remember { mutableStateOf(prefs.getInt(Settings.PREF_OFFLINE_MAX_TOKENS, Defaults.PREF_OFFLINE_MAX_TOKENS)) }
            var showListDialog by rememberSaveable { mutableStateOf(false) }
            var showCustomDialog by rememberSaveable { mutableStateOf(false) }

            val tokenEntries = context.resources.getStringArray(R.array.offline_max_tokens_entries)
            val tokenValues = context.resources.getStringArray(R.array.offline_max_tokens_values).map { it.toInt() }
            val tokenItems = tokenEntries.zip(tokenValues)

            val currentItem = tokenItems.firstOrNull { it.second == maxTokens }
            val description = currentItem?.first ?: context.getString(R.string.offline_max_tokens_custom_desc, maxTokens)

            Preference(
                name = context.getString(R.string.offline_max_tokens_title),
                description = description,
                onClick = { showListDialog = true }
            )

            val dialogItems = tokenItems + (context.getString(R.string.offline_max_tokens_custom_option) to -1)

            if (showListDialog) {
                ListPickerDialog(
                    onDismissRequest = { showListDialog = false },
                    items = dialogItems,
                    onItemSelected = {
                        showListDialog = false
                        if (it.second == -1) {
                            showCustomDialog = true
                        } else {
                            maxTokens = it.second
                            prefs.edit().putInt(Settings.PREF_OFFLINE_MAX_TOKENS, it.second).apply()
                        }
                    },
                    selectedItem = currentItem ?: dialogItems.last(),
                    title = { Text(context.getString(R.string.offline_max_tokens_title)) },
                    getItemName = { it.first }
                )
            }

            if (showCustomDialog) {
                TextInputDialog(
                    onDismissRequest = { showCustomDialog = false },
                    onConfirmed = { text ->
                        showCustomDialog = false
                        val value = text.toIntOrNull()
                        if (value != null && value > 0) {
                            maxTokens = value
                            prefs.edit().putInt(Settings.PREF_OFFLINE_MAX_TOKENS, value).apply()
                        }
                    },
                    title = { Text(context.getString(R.string.offline_max_tokens_title)) },
                    initialText = if (maxTokens !in tokenValues) maxTokens.toString() else "",
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                    checkTextValid = { text ->
                        val value = text.toIntOrNull()
                        value != null && value > 0
                    }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            androidx.compose.material3.HorizontalDivider()
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.offline_performance_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp)
            )

            // the model is loaded again with changed threads or context when the next request comes
            // as ProofreadService.ModelHolder.threadsFor(0) (only in the offline flavor)
            val autoThreads = Runtime.getRuntime().availableProcessors().coerceAtMost(4)
            ListPreference(
                Setting(context, Settings.PREF_OFFLINE_THREADS, R.string.offline_threads_title) { },
                listOf(stringResource(R.string.offline_threads_auto, autoThreads) to 0, stringResource(R.string.offline_threads_two) to 2),
                Defaults.PREF_OFFLINE_THREADS
            )
            ListPreference(
                Setting(context, Settings.PREF_OFFLINE_CONTEXT_SIZE, R.string.offline_context_title) { },
                listOf(
                    stringResource(R.string.offline_context_4096) to 4096,
                    stringResource(R.string.offline_context_2048) to 2048,
                    stringResource(R.string.offline_context_1024) to 1024,
                ),
                Defaults.PREF_OFFLINE_CONTEXT_SIZE
            )
            SwitchPreference(
                setting = Setting(context, Settings.PREF_OFFLINE_SHOW_STATS, R.string.offline_show_stats_title, R.string.offline_show_stats_summary) { },
                default = Defaults.PREF_OFFLINE_SHOW_STATS
            )
        }
    } else null
) // Close listOfNotNull
@Composable
private fun Preview() {
    SettingsActivity.settingsContainer = SettingsContainer(LocalContext.current)
    Theme(previewDark) {
        Surface {
            AdvancedSettingsScreen { }
        }
    }
}
