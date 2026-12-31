// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import helium314.keyboard.settings.dictionaryPickerIntent
import helium314.keyboard.latin.dictionary.MainDictChoice
import helium314.keyboard.settings.dialogs.LeanTypeDictionarySection
import helium314.keyboard.settings.dialogs.DictionarySourceName
import helium314.keyboard.latin.utils.getActivity
import androidx.activity.compose.BackHandler
import helium314.keyboard.latin.common.LocaleUtils.localizedDisplayName
import java.io.File
import android.view.inputmethod.InputMethodSubtype
import androidx.compose.runtime.key
import helium314.keyboard.latin.common.LocaleUtils
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import helium314.keyboard.latin.utils.DownloadableDictionaryRow
import helium314.keyboard.latin.utils.getKnownDictionariesForLocale
import android.content.Context
import android.content.Intent
import android.provider.Settings as AndroidSettings
import helium314.keyboard.latin.settings.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.settings.dialogs.MultiListPickerDialog
import helium314.keyboard.settings.WithSmallTitle
import helium314.keyboard.latin.utils.SubtypeLocaleUtils.displayName
import helium314.keyboard.latin.utils.locale
import helium314.keyboard.latin.utils.UncachedInputMethodManagerUtils
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.dialogs.hasNightColors
import helium314.keyboard.settings.preferences.ListPreference
import helium314.keyboard.settings.preferences.LoadEmojiLibPreference
import helium314.keyboard.settings.preferences.LoadGestureLibPreference
import helium314.keyboard.settings.preferences.isGestureLibInstalled
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.TextInputPreference
import kotlinx.coroutines.delay

@Composable
fun WelcomeWizard(
    close: () -> Unit,
    finish: () -> Unit
) {
    val ctx = LocalContext.current
    val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    fun determineStep(): Int = when {
        !UncachedInputMethodManagerUtils.isThisImeEnabled(ctx, imm) -> 0
        !UncachedInputMethodManagerUtils.isThisImeCurrent(ctx, imm) -> 2
        else -> 3
    }
    var step by rememberSaveable { mutableIntStateOf(determineStep()) }
    var requiresRestart by rememberSaveable { mutableStateOf(false) }
    // a loaded library or plugin only works after a restart, so every way out of the wizard restarts
    fun restartIfNeeded() {
        if (!requiresRestart) return
        ctx.prefs().edit(commit = true) {} // flush pending writes before the process ends
        Runtime.getRuntime().exit(0)
    }
    BackHandler(enabled = requiresRestart) {
        ctx.getActivity()?.finish()
        restartIfNeeded()
    }
    val skip = {
        close()
        restartIfNeeded()
    }
    var refreshTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(step) {
        if (step == 2) {
            while (!UncachedInputMethodManagerUtils.isThisImeCurrent(ctx, imm)) {
                delay(50)
            }
            step = 3
        }
    }
    val useWideLayout = isWideScreen()
    val appName = stringResource(ctx.applicationInfo.labelRes)
    
    @Composable fun bigText() {
        val resource = if (step == 0) R.string.setup_welcome_title else R.string.setup_steps_title
        Column(Modifier.fillMaxWidth().padding(bottom = if (step == 0) 36.dp else 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(resource, appName),
                style = if (step == 0) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (step == 0) {
                Text(
                    stringResource(R.string.welcome_tagline),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
            }
        }
    }

    @Composable
    fun Step(
        currentStep: Int,
        title: String,
        instruction: String,
        actionText: String,
        icon: Painter,
        action: () -> Unit,
        onBack: (() -> Unit)? = null,
        content: @Composable () -> Unit = {}
    ) {
        Column(Modifier.fillMaxSize()) {
            // Progress indicator
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                for (i in 1..7) {
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .weight(1f)
                            .padding(horizontal = 4.dp)
                            .background(
                                if (i <= currentStep) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant,
                                androidx.compose.foundation.shape.CircleShape
                            )
                    )
                }
            }

            androidx.compose.material3.ElevatedCard(
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                Column(Modifier.padding(16.dp)) {
                    // keyed so that each page starts at its top
                    key(currentStep) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            Text(title, style = MaterialTheme.typography.titleLarge)
                            if (instruction.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Text(instruction, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.height(16.dp))
                            content()
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Action Buttons
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (onBack != null) {
                            androidx.compose.material3.FilledTonalButton(onClick = onBack) {
                                Text(stringResource(R.string.setup_step_previous))
                            }
                        } else {
                            androidx.compose.material3.TextButton(onClick = skip) {
                                Text(stringResource(R.string.setup_skip_action))
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        androidx.compose.material3.FilledTonalButton(onClick = action) {
                            Icon(icon, null, Modifier.padding(end = 8.dp).size(20.dp))
                            Text(actionText)
                        }
                    }
                }
            }
        }
    }

    @Composable fun steps() {
        if (step == 0)
            Step0(onClick = { step = 1 }, onSkip = skip)
        else
            Column(Modifier.fillMaxSize()) {
                val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                    step = determineStep()
                }
                if (step == 1) {
                    Step(
                        1,
                        stringResource(R.string.setup_step1_title, appName),
                        stringResource(R.string.setup_step1_instruction, appName),
                        stringResource(R.string.setup_step1_action),
                        painterResource(R.drawable.ic_setup_key),
                        {
                            val intent = Intent()
                            intent.action = AndroidSettings.ACTION_INPUT_METHOD_SETTINGS
                            intent.addCategory(Intent.CATEGORY_DEFAULT)
                            launcher.launch(intent)
                        },
                        null
                    )
                } else if (step == 2) {
                    Step(
                        2,
                        stringResource(R.string.setup_step2_title, appName),
                        stringResource(R.string.setup_step2_instruction, appName),
                        stringResource(R.string.setup_step2_action),
                        painterResource(R.drawable.ic_setup_select),
                        { imm.showInputMethodPicker() },
                        null
                    )
                } else if (step == 3) {
                    var showDialog by rememberSaveable { mutableStateOf(false) }
                    val allSubtypes = remember { SubtypeSettings.getAllAvailableSubtypes() }
                    var enabledSubtypes by remember { mutableStateOf(SubtypeSettings.getEnabledSubtypes(true)) }

                    LaunchedEffect(Unit) {
                        if (SubtypeSettings.getEnabledSubtypes(false).isEmpty()) {
                            enabledSubtypes.forEach { subtype ->
                                SubtypeSettings.addEnabledSubtype(ctx.prefs(), subtype)
                            }
                            enabledSubtypes = SubtypeSettings.getEnabledSubtypes(true)
                        }
                    }

                    Step(
                        3,
                        stringResource(R.string.setup_step3_title_languages),
                        stringResource(R.string.setup_step3_instruction_languages),
                        stringResource(R.string.next_step),
                        painterResource(R.drawable.ic_arrow_right),
                        { step++ }
                    ) {
                        WithSmallTitle(stringResource(R.string.setup_typing_languages_title)) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)
                                    .padding(16.dp)
                            ) {
                                Text(
                                    stringResource(R.string.setup_enabled_languages_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(8.dp))
                                enabledSubtypes.forEach { subtype ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_setup_check),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp).padding(end = 8.dp)
                                        )
                                        Text(
                                            text = subtype.displayName(),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                androidx.compose.material3.Button(
                                    onClick = { showDialog = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(stringResource(R.string.setup_choose_languages_button))
                                }
                            }
                        }

                        SetupMainDictionaries(enabledSubtypes)

                        if (showDialog) {
                            MultiListPickerDialog(
                                onDismissRequest = { showDialog = false },
                                items = allSubtypes,
                                initialSelection = enabledSubtypes,
                                onConfirmed = { selected ->
                                    selected.forEach { subtype ->
                                        if (subtype !in enabledSubtypes) {
                                            SubtypeSettings.addEnabledSubtype(ctx.prefs(), subtype)
                                        }
                                    }
                                    enabledSubtypes.toList().forEach { subtype ->
                                        if (subtype !in selected && selected.isNotEmpty()) {
                                            SubtypeSettings.removeEnabledSubtype(ctx, subtype)
                                        }
                                    }
                                    enabledSubtypes = SubtypeSettings.getEnabledSubtypes(true)
                                    showDialog = false
                                },
                                getItemName = { it.displayName() }
                            )
                        }
                    }
                } else if (step == 4) {
                    Step(
                        4,
                        stringResource(R.string.setup_step4_title_libraries),
                        if (helium314.keyboard.latin.BuildConfig.FLICK) "" else stringResource(R.string.setup_step4_instruction_libraries),
                        stringResource(R.string.next_step),
                        painterResource(R.drawable.ic_arrow_right),
                        { step++ },
                        { step-- }
                    ) {
                        val trigger = refreshTrigger // Force recomposition
                        val locale = helium314.keyboard.latin.RichInputMethodManager.getInstance().currentSubtype.locale
                        val emojiLibInstalled = java.io.File(helium314.keyboard.latin.utils.DictionaryInfoUtils.getCacheDirectoryForLocale(locale, ctx), "emoji_${locale.language}.dict").exists()
                        val gestureLibInstalled = isGestureLibInstalled(ctx)

                        Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)) {
                            LoadEmojiLibPreference(
                                title = stringResource(R.string.libraries_hub_emoji_title),
                                onSuccess = { refreshTrigger++ }
                            )
                            if (emojiLibInstalled) {
                                Icon(painterResource(R.drawable.ic_setup_check), null, Modifier.align(Alignment.CenterEnd).padding(end = 16.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (!helium314.keyboard.latin.BuildConfig.FLICK) {
                            Spacer(Modifier.height(8.dp))
                            Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)) {
                                LoadGestureLibPreference(
                                    title = stringResource(R.string.load_gesture_library),
                                    restartOnSuccess = false,
                                    onSuccess = { 
                                        requiresRestart = true
                                        refreshTrigger++ 
                                    }
                                )
                                if (gestureLibInstalled) {
                                    Icon(painterResource(R.drawable.ic_setup_check), null, Modifier.align(Alignment.CenterEnd).padding(end = 16.dp), tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            var gestureEnabled by remember {
                                mutableStateOf(ctx.prefs().getBoolean(Settings.PREF_GESTURE_INPUT, helium314.keyboard.latin.settings.Defaults.PREF_GESTURE_INPUT))
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.setup_enable_gesture_typing),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = stringResource(R.string.setup_gesture_typing_summary),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    )
                                }
                                androidx.compose.material3.Switch(
                                    checked = gestureEnabled,
                                    onCheckedChange = { checked ->
                                        gestureEnabled = checked
                                        ctx.prefs().edit().putBoolean(Settings.PREF_GESTURE_INPUT, checked).apply()
                                    }
                                )
                            }
                        }
                    }
                } else if (step == 5) {
                    Step(
                        5,
                        stringResource(R.string.settings_screen_appearance),
                        "",
                        stringResource(R.string.next_step),
                        painterResource(R.drawable.ic_arrow_right),
                        { step++ },
                        { step-- }
                    ) {
                        SetupSettings(
                            Settings.PREF_THEME_STYLE,
                            Settings.PREF_THEME_COLORS,
                            if (hasNightColors(LocalContext.current.prefs())) Settings.PREF_THEME_COLORS_NIGHT else null,
                            Settings.PREF_THEME_KEY_BORDERS,
                            Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX,
                            Settings.PREF_SHOW_NUMBER_ROW,
                            Settings.PREF_POPUP_ON,
                            Settings.PREF_VIBRATE_ON,
                            Settings.PREF_SOUND_ON,
                        )
                    }
                } else if (step == 6) {
                    Step(
                        6,
                        stringResource(R.string.settings_screen_correction),
                        "",
                        stringResource(R.string.next_step),
                        painterResource(R.drawable.ic_arrow_right),
                        { step++ },
                        { step-- }
                    ) {
                        SetupSettings(
                            Settings.PREF_AUTO_CORRECTION,
                            Settings.PREF_BACKSPACE_REVERTS_AUTOCORRECT,
                            Settings.PREF_SHOW_SUGGESTIONS,
                            Settings.PREF_AUTO_CAP,
                            Settings.PREF_KEY_USE_DOUBLE_SPACE_PERIOD,
                            Settings.PREF_SUGGEST_SCREENSHOTS,
                        )
                    }
                } else { // last page
                    val stepTitle = when (BuildConfig.FLAVOR) {
                        "offline" -> stringResource(R.string.setup_step5_title_offline_ai)
                        else -> stringResource(R.string.setup_step5_title_cloud_ai)
                    }
                    val stepInstruction = when (BuildConfig.FLAVOR) {
                        "offline" -> stringResource(R.string.setup_step5_instruction_offline_ai)
                        else -> stringResource(R.string.setup_step5_instruction_cloud_ai)
                    }

                    Step(
                        7,
                        stepTitle,
                        stepInstruction,
                        stringResource(R.string.setup_finish_action),
                        painterResource(R.drawable.ic_setup_check),
                        {
                            if (SubtypeSettings.getEnabledSubtypes(false).isEmpty()) {
                                SubtypeSettings.getEnabledSubtypes(true).forEach { subtype ->
                                    SubtypeSettings.addEnabledSubtype(ctx.prefs(), subtype)
                                }
                            }
                            finish()
                            restartIfNeeded()
                        },
                        { step-- }
                    ) {
                        if (BuildConfig.FLAVOR == "standard" || BuildConfig.FLAVOR == "standardfull") {
                            val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
                            var currentProvider by remember { mutableStateOf(service.getProvider()) }
                            val aiConfigured = when (currentProvider) {
                                helium314.keyboard.latin.utils.ProofreadService.AIProvider.GEMINI -> service.hasApiKey()
                                helium314.keyboard.latin.utils.ProofreadService.AIProvider.GROQ -> service.getGroqToken() != null
                                helium314.keyboard.latin.utils.ProofreadService.AIProvider.OPENAI -> service.getHuggingFaceToken() != null
                            }

                            Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)) {
                                Column {
                                    helium314.keyboard.settings.Setting(ctx, helium314.keyboard.settings.SettingsWithoutKey.AI_PROVIDER, R.string.ai_provider_title, R.string.ai_provider_summary) { setting ->
                                        ListPreference(setting, listOf(
                                            ctx.getString(R.string.ai_provider_huggingface) to helium314.keyboard.latin.utils.ProofreadService.AIProvider.GROQ.name,
                                            ctx.getString(R.string.ai_provider_gemini) to helium314.keyboard.latin.utils.ProofreadService.AIProvider.GEMINI.name,
                                            ctx.getString(R.string.ai_provider_openai) to helium314.keyboard.latin.utils.ProofreadService.AIProvider.OPENAI.name
                                        ), currentProvider.name, onChanged = {
                                            val newProvider = helium314.keyboard.latin.utils.ProofreadService.AIProvider.valueOf(it)
                                            service.setProvider(newProvider)
                                            currentProvider = newProvider
                                            refreshTrigger++
                                        })
                                    }.Preference()
                                    
                                    when (currentProvider) {
                                        helium314.keyboard.latin.utils.ProofreadService.AIProvider.GEMINI -> {
                                            helium314.keyboard.settings.Setting(ctx, helium314.keyboard.settings.SettingsWithoutKey.GEMINI_API_KEY, R.string.gemini_api_key_title, R.string.gemini_api_key_summary) { setting ->
                                                TextInputPreference(setting, service.getApiKey() ?: "", onConfirmed = {
                                                    service.setApiKey(it)
                                                    refreshTrigger++
                                                })
                                            }.Preference()
                                        }
                                        helium314.keyboard.latin.utils.ProofreadService.AIProvider.GROQ -> {
                                            helium314.keyboard.settings.Setting(ctx, helium314.keyboard.settings.SettingsWithoutKey.GROQ_TOKEN, R.string.groq_token_title, R.string.groq_token_summary) { setting ->
                                                TextInputPreference(setting, service.getGroqToken() ?: "", onConfirmed = {
                                                    service.setGroqToken(it)
                                                    refreshTrigger++
                                                })
                                            }.Preference()
                                        }
                                        helium314.keyboard.latin.utils.ProofreadService.AIProvider.OPENAI -> {
                                            helium314.keyboard.settings.Setting(ctx, helium314.keyboard.settings.SettingsWithoutKey.HUGGINGFACE_TOKEN, R.string.huggingface_token_title, R.string.huggingface_token_summary) { setting ->
                                                TextInputPreference(setting, service.getHuggingFaceToken() ?: "", onConfirmed = {
                                                    service.setHuggingFaceToken(it)
                                                    refreshTrigger++
                                                })
                                            }.Preference()
                                        }
                                    }
                                }
                                if (aiConfigured) {
                                    Icon(painterResource(R.drawable.ic_setup_check), null, Modifier.align(Alignment.CenterEnd).padding(end = 16.dp), tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        } else if (BuildConfig.FLAVOR == "offline") {
                            val service = remember { helium314.keyboard.latin.utils.ProofreadService(ctx) }
                            var modelPath by remember { mutableStateOf(service.getModelPath()) }
                            val trigger = refreshTrigger // redraw after the plugin is loaded or deleted
                            val hasPlugin = helium314.keyboard.latin.ai.OfflineAiLoader.hasPlugin(ctx)
                            val pluginVersion = helium314.keyboard.latin.ai.OfflineAiLoader.getPluginVersion(ctx)

                            val modelLauncher = rememberLauncherForActivityResult(
                                contract = ActivityResultContracts.OpenDocument()
                            ) { uri ->
                                uri?.let {
                                    try {
                                        ctx.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    } catch (e: Exception) {
                                        android.util.Log.e("WelcomeWizard", "Failed to take persistable permission", e)
                                    }
                                    service.setModelPath(it.toString())
                                    modelPath = it.toString()
                                    refreshTrigger++
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)) {
                                    helium314.keyboard.settings.preferences.LoadOfflineAiPluginPreference(
                                        title = stringResource(R.string.load_offline_ai_plugin),
                                        summary = if (hasPlugin) stringResource(R.string.setup_offline_ai_plugin_active, pluginVersion ?: "1.0") else stringResource(R.string.setup_offline_ai_plugin_needed),
                                        icon = R.drawable.ic_proofread,
                                        // restarting now would drop the user out of the wizard
                                        restartOnSuccess = false,
                                        onSuccess = {
                                            requiresRestart = true
                                            refreshTrigger++
                                        }
                                    )
                                    if (hasPlugin) {
                                        Icon(painterResource(R.drawable.ic_setup_check), null, Modifier.align(Alignment.CenterEnd).padding(end = 16.dp), tint = MaterialTheme.colorScheme.primary)
                                    }
                                }

                                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)) {
                                    Column {
                                        Preference(
                                            name = stringResource(R.string.setup_gguf_model_title),
                                            description = if (modelPath != null) service.getModelName() else stringResource(R.string.setup_gguf_model_summary),
                                            onClick = { modelLauncher.launch(arrayOf("application/octet-stream", "*/*")) },
                                            icon = R.drawable.ic_settings_advanced
                                        )
                                        if (modelPath != null) {
                                            Preference(
                                                name = stringResource(R.string.setup_remove_model),
                                                description = stringResource(R.string.setup_remove_model_summary),
                                                onClick = {
                                                    service.unloadModel()
                                                    service.setModelPath(null)
                                                    modelPath = null
                                                    refreshTrigger++
                                                }
                                            )
                                        }
                                    }
                                    if (modelPath != null) {
                                        Icon(painterResource(R.drawable.ic_setup_check), null, Modifier.align(Alignment.CenterEnd).padding(end = 16.dp), tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)
                                    .padding(16.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_setup_check),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(end = 12.dp)
                                    )
                                    Text(
                                        stringResource(R.string.setup_offline_lite_active),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        // leaving the wizard here would skip the restart that loads the gesture library
                        if (!requiresRestart) {
                            Spacer(Modifier.height(8.dp))
                            Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)) {
                                Preference(
                                    name = stringResource(R.string.libraries_hub_title),
                                    onClick = {
                                        close()
                                        SettingsDestination.navigateTo(SettingsDestination.Libraries)
                                    },
                                    icon = R.drawable.ic_emoji_objects
                                )
                            }
                        }
                    }
                }
            }
    }
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            if (useWideLayout)
                Row {
                    Box(Modifier.weight(0.4f).padding(end = 16.dp)) {
                        bigText()
                    }
                    Box(Modifier.weight(0.6f)) {
                        steps()
                    }
                }
            else
                Column {
                    bigText()
                    steps()
                }
        }
    }
}

/** download rows for the chosen languages that have no bundled main dictionary */
@Composable
private fun SetupMainDictionaries(subtypes: List<InputMethodSubtype>) {
    val ctx = LocalContext.current
    var refreshTrigger by remember { mutableIntStateOf(0) }
    val picker = dictionaryFilePicker(null) { refreshTrigger++ }
    val dictionaries = remember(subtypes) {
        val bundled = DictionaryInfoUtils.getAssetsDictionaryList(ctx).orEmpty()
            .filter { it.startsWith(DictionaryInfoUtils.MAIN_DICT_PREFIX) }
        subtypes.map { it.locale() }.distinct()
            .filter { locale ->
                LocaleUtils.getBestMatch(locale, bundled) { DictionaryInfoUtils.extractLocaleFromAssetsDictionaryFile(it) } == null
            }
            .flatMap { locale ->
                val known = getKnownDictionariesForLocale(locale, ctx)
                    .filter { it.second.substringAfterLast("/").startsWith(DictionaryInfoUtils.MAIN_DICT_PREFIX) }
                // only the closest region: English (US) should not be offered the UK dictionary
                fun level(link: String) = LocaleUtils.getMatchLevel(
                    locale,
                    link.substringAfterLast("/").substringAfter("_").substringBefore(".dict").substringBefore("__").constructLocale()
                )
                val closest = known.maxOfOrNull { level(it.second) }
                known.filter { level(it.second) == closest }.map { Triple(locale, it.first, it.second) }
            }
            .distinctBy { it.third }
    }
    Spacer(Modifier.height(12.dp))
    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)
            .padding(horizontal = 12.dp)
    ) {
        subtypes.map { it.locale() }.distinct().forEach { locale ->
            key(locale) {
                val hasLeanType = LeanTypeDictionarySection(locale, refreshTrigger) { refreshTrigger++ }
                val rows = dictionaries.filter { it.first == locale }
                if (hasLeanType && rows.isNotEmpty()) DictionarySourceName("HeliBoard")
                rows.forEach { (_, description, link) ->
                    DownloadableDictionaryRow(locale, description, link, refreshTrigger) { refreshTrigger++ }
                }
            }
        }
        // imported files are separate from the repository ones the rows above track
        subtypes.map { it.locale() }.distinct().forEach { locale ->
            val imported = DictionaryInfoUtils.getCacheDirectoryForLocale(locale, ctx)?.let {
                File(it, MainDictChoice.IMPORTED).exists()
            } == true
            if (imported) {
                Column(Modifier.padding(vertical = 6.dp, horizontal = 4.dp)) {
                    Text(
                        "${stringResource(R.string.main_dictionary)}: ${locale.localizedDisplayName(ctx.resources)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        stringResource(R.string.installed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        // offline downloads in the browser, so the file has to be imported from here
        if (BuildConfig.FLAVOR == "offline") {
            androidx.compose.material3.OutlinedButton(
                onClick = {
                    picker.launch(dictionaryPickerIntent)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.button_import))
            }
        }
    }
}

/** the same preferences as on the settings screens, grouped on one background */
@Composable
private fun SetupSettings(vararg keys: String?) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)) {
        keys.filterNotNull().forEach { SettingsActivity.settingsContainer[it]?.Preference() }
    }
}

@Composable
fun Step0(onClick: () -> Unit, onSkip: () -> Unit = {}) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        androidx.compose.material3.ElevatedCard(
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.setup_step0_headline),
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = stringResource(R.string.setup_step0_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                androidx.compose.material3.HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )

                WelcomeFeatureItem(
                    title = stringResource(R.string.setup_step0_feature1_title),
                    description = stringResource(R.string.setup_step0_feature1_desc)
                )

                WelcomeFeatureItem(
                    title = stringResource(R.string.setup_step0_feature2_title),
                    description = stringResource(R.string.setup_step0_feature2_desc)
                )

                WelcomeFeatureItem(
                    title = stringResource(R.string.setup_step0_feature3_title),
                    description = stringResource(R.string.setup_step0_feature3_desc)
                )

                Spacer(Modifier.height(8.dp))

                androidx.compose.material3.Button(
                    onClick = onClick,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        stringResource(R.string.setup_start_action),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }

                androidx.compose.material3.TextButton(
                    onClick = onSkip,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                ) {
                    Text(
                        stringResource(R.string.setup_skip_action),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeFeatureItem(
    title: String,
    description: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Preview
@Composable
private fun Preview() {
    Theme(previewDark) {
        Surface {
            WelcomeWizard({}) {  }
        }
    }
}

@Preview(
    device = "spec:orientation=landscape,width=400dp,height=780dp"
)
@Composable
private fun WidePreview() {
    Theme(previewDark) {
        Surface {
            WelcomeWizard({}) {  }
        }
    }
}
