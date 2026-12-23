/*
 * Copyright (C) 2026 LeanBitLab
 * SPDX-License-Identifier: GPL-3.0-only
 */
package helium314.keyboard.latin.utils

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.translation.TranslationLoader
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Helper class to handle offline proofreading async operations.
 */
object ProofreadHelper {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    
    // Track current operation for cancellation
    private var currentJob: Job? = null
    
    // Check if an operation is in progress
    val isOperationInProgress: Boolean
        get() = currentJob?.isActive == true
    
    // Store original text for potential undo
    var lastOriginalText: String? = null
        private set
    
    private val isPreloaded = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * Preload the model in the background to avoid initial latency.
     */
    fun preloadModel(context: Context) {
        if (isPreloaded.get()) return
        val service = ProofreadService(context)
        val modelPath = service.getModelPath()
        if (modelPath.isNullOrBlank()) return
        // the last load never finished, e.g. the model doesn't fit in memory: only load it when asked to
        if (context.prefs().getBoolean(ProofreadService.KEY_LOAD_UNFINISHED, false)) return
        if (isPreloaded.compareAndSet(false, true)) {
            scope.launch {
                ProofreadService.ModelHolder.loadModel(context, modelPath)
            }
        }
    }

    /**
     * Cancel the current proofreading/translation operation if one is in progress.
     */
    fun cancelCurrentOperation() {
        if (currentJob?.isActive == true) {
            currentJob?.cancel() // the result is dropped
            helium314.keyboard.latin.ai.OfflineAiLoader.cancelGeneration() // and the model stops computing it
            currentJob = null
            mainHandler.post {
                KeyboardSwitcher.getInstance().hideLoadingAnimation()
                // Toast removed as visual feedback (stopping animation) is sufficient
            }
        }
    }

    fun cancelCurrentJob() {
        cancelCurrentOperation()
    }
    
    private fun performAsyncOperation(
        context: Context,
        text: String,
        noTextErrorResId: Int,
        errorResId: Int,
        /** the toolbar key that started the request, it shows an X while the request runs */
        loadingKey: ToolbarKey = ToolbarKey.PROOFREAD,
        skipModelCheck: Boolean = false,
        apiCall: suspend (ProofreadService) -> Result<String>,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit,
        allowEmptyInput: Boolean = false
    ) {
        val service = ProofreadService(context)

        // Check if Model is configured
        if (!skipModelCheck && service.getModelPath().isNullOrBlank()) {
            mainHandler.post {
                KeyboardSwitcher.getInstance().showToast(
                    "No local model selected. Please select a GGUF model in Settings.",
                    true
                )
            }
            return
        }

        if (!allowEmptyInput && text.isBlank()) {
            mainHandler.post {
                KeyboardSwitcher.getInstance().showToast(
                    context.getString(noTextErrorResId),
                    true
                )
            }
            return
        }

        // Store original text for undo
        lastOriginalText = text

        // Show loading animation on suggestion strip
        mainHandler.post {
            KeyboardSwitcher.getInstance().showLoadingAnimation(loadingKey)
        }

        // Launch coroutine for inference and track it for cancellation
        currentJob = scope.launch {
            val result = apiCall(service)
            val job = coroutineContext[Job]

            mainHandler.post {
                // cancelled, or another request was started: a plugin can't be stopped and still returns its result
                if (currentJob !== job) return@post
                currentJob = null
                // Hide loading animation
                KeyboardSwitcher.getInstance().hideLoadingAnimation()

                result.fold(
                    onSuccess = { resultText ->
                        onSuccess(resultText)
                    },
                    onFailure = { error ->
                        onError(error.message ?: "Unknown error")
                        KeyboardSwitcher.getInstance().showToast(
                            context.getString(errorResId, error.message ?: "Unknown error"),
                            false
                        )
                    }
                )
            }
        }
    }

    private fun getKeyboardLanguage(): String {
        try {
            val currentSubtype = RichInputMethodManager.getInstance().currentSubtype
            val lang = currentSubtype.locale.language
            if (lang.isNotBlank() && lang != "zz") {
                return lang.lowercase()
            }
        } catch (_: Throwable) {}
        return "en"
    }

    private fun getLangCode(targetLang: String): String {
        val trimmed = targetLang.trim()
        if (trimmed.isEmpty()) return "en"
        if (trimmed.equals("keyboard", ignoreCase = true) || trimmed.equals("default", ignoreCase = true)) {
            return getKeyboardLanguage()
        }
        if (trimmed.length in 2..3 && trimmed.all { it.isLetter() }) return trimmed.lowercase()
        if (trimmed.contains("-") || trimmed.contains("_")) {
            val prefix = trimmed.split('-', '_')[0].trim().lowercase()
            if (prefix.length in 2..3 && prefix.all { it.isLetter() }) return prefix
        }
        val lower = trimmed.lowercase()
        return when (lower) {
            "english", "anglais", "englisch", "inglés", "inglese", "inglês", "английский", "انگریزی", "الإنجليزية", "ഇംഗ്ലീഷ്", "αγγλικά", "İngilizce" -> "en"
            "spanish", "espagnol", "spanisch", "español", "spagnolo", "espanhol", "испанский", "ہسپانوی", "الإسبانية", "സ്പാനിഷ്", "ισπανικά", "İspanyolca" -> "es"
            "french", "français", "französisch", "francés", "francese", "francês", "французский", "فرانسیسی", "الفرنسية", "ഫ്രഞ്ച്", "γαλλικά", "Fransızca" -> "fr"
            "german", "allemand", "deutsch", "alemán", "tedesco", "alemão", "немецкий", "جرمن", "الألمانية", "ജർമ്മൻ", "γερμανικά", "Almanca" -> "de"
            "italian", "italien", "italienisch", "italiano", "итальянский", "اطالوی", "الإيطالية", "ഇറ്റാലിയൻ", "ιταλικά", "İtalyanca" -> "it"
            "portuguese", "portugais", "portugiesisch", "portugués", "portoghese", "português", "португальский", "پرتگالی", "البرتغالية", "പോർച്ചുഗീസ്", "πορτογαλικά", "Portekizce" -> "pt"
            "chinese", "chinese (simplified)", "chinese (traditional)", "chinois", "chinois (simplifié)", "chinois (traditionnel)", "chinesisch", "chino", "cinese", "chinês", "китайский", "چینی", "الصينية", "ചൈനീസ്", "κινεζικά", "Çince" -> "zh"
            "japanese", "japonais", "japanisch", "japonés", "giapponese", "japonês", "японский", "جاپانی", "اليابانية", "ജാപ്പനീസ്", "ιαπωνικά", "Japonca" -> "ja"
            "korean", "coréen", "koreanisch", "coreano", "корейский", "کوریائی", "الكورية", "കൊറിയൻ", "κορεατικά", "Korece" -> "ko"
            "arabic", "arabe", "arabisch", "árabe", "arabo", "арабский", "عربی", "العربية", "അറബിക്", "αραβικά", "Arapça" -> "ar"
            "russian", "russe", "russisch", "ruso", "russo", "русский", "روسی", "الروسية", "റഷ്യൻ", "ρωσικά", "Rusça" -> "ru"
            "hindi", "indien", "индийский", "хинди", "ہندی", "الهندية", "ഹിന്ദി", "χίντι", "Hintçe" -> "hi"
            "bengali", "bengalí", "бенгальский", "بنگالی", "البنغالية", "ബംഗാളി", "μπενγκάλι", "Bengalce" -> "bn"
            "indonesian", "indonésien", "indonesisch", "indonesio", "indonesiano", "индонезийский", "انڈونیشیائی", "الإندونيسية", "ഇന്തോനേഷ്യൻ", "ινδονησιακά", "Endonezce" -> "id"
            "dutch", "néerlandais", "niederländisch", "holandés", "olandese", "holandês", "нидерландский", "голландский", "ولندیزی", "الهولندية", "ഡച്ച്", "ολλανδικά", "Felemenkçe" -> "nl"
            "turkish", "turc", "türkisch", "turco", "турецкий", "ترکی", "التركية", "ടർക്കിഷ്", "τουρκικά", "Türkçe" -> "tr"
            "polish", "polonais", "polnisch", "polaco", "polacco", "польский", "پولش", "البولندية", "പോളിഷ്", "πολωνικά", "Lehçe" -> "pl"
            "ukrainian", "ukrainien", "ukrainisch", "ucraniano", "ucraino", "украинский", "یوکرائنی", "الأوكرانية", "ഉക്രേനിയൻ", "ουκρανικά", "Ukraynaca" -> "uk"
            "swedish", "suédois", "schwedisch", "sueco", "svedese", "шведский", "سویڈش", "السويدية", "സ്വീഡിഷ്", "σουηδικά", "İsveççe" -> "sv"
            "danish", "danois", "dänisch", "danés", "danese", "dinamarquês", "датский", "ڈینش", "الدنماركية", "ഡാനിഷ്", "δανικά", "Danca" -> "da"
            "norwegian", "norvégien", "norwegisch", "noruego", "norvegese", "norueguês", "норвежский", "نارویجن", "النرويجية", "നോർവീജിയൻ", "νορβηγικά", "Norveççe" -> "no"
            "finnish", "finnois", "finnisch", "finlandés", "finlandese", "finlandês", "финский", "فنش", "الفنلندية", "ഫിന്നിഷ്", "φινλανδικά", "Fince" -> "fi"
            "greek", "grec", "griechisch", "griego", "greco", "grego", "греческий", "یونانی", "اليونانية", "ഗ്രീക്ക്", "ελληνικά", "Yunanca" -> "el"
            "hebrew", "hébreu", "hebräisch", "hebreo", "ebraico", "hebraico", "иврит", "عبرانی", "العبرية", "ഹീബ്രു", "εβραϊκά", "İbranice" -> "he"
            "thai", "thaï", "thailändisch", "tailandés", "thailandese", "tailandês", "тайский", "تھائی", "التايلاندية", "തായ്", "ταϊλανδικά", "Tayca" -> "th"
            "vietnamese", "vietnamien", "vietnamesisch", "vietnamita", "вьетнамский", "ویتنامی", "الفيتنامية", "വിയറ്റ്നാമീസ്", "βιετναμέζικα", "Vietnamca" -> "vi"
            "tamil", "tamoul", "тамильский", "تامل", "التاميلية", "തമിഴ്", "ταμίλ", "Tamilce" -> "ta"
            "telugu", "télougou", "телугу", "تیلگو", "التيلوغوية", "തെലുങ്ക്", "τελούγκου", "Teluguca" -> "te"
            "marathi", "marathe", "маратхи", "مراٹھی", "الماراثية", "മറാത്തി", "μαράθι", "Marathice" -> "mr"
            "gujarati", "goudjarati", "гуджарати", "گجراتی", "الغوجاراتية", "ഗുജറാത്തി", "γκουτζαράτι", "Guceratça" -> "gu"
            "kannada", "каннада", "کنڑ", "الكانادية", "കന്നഡ", "κανάντα", "Kannadaca" -> "kn"
            "malayalam", "малаялам", "ملیالم", "المالايالامية", "മലയാളം", "μαλαγιαλάμ", "Malayalamca" -> "ml"
            "urdu", "ourdou", "урду", "اردو", "الأردية", "ഉർദു", "ούρντου", "Urduca" -> "ur"
            "persian (farsi)", "persian", "farsi", "persan (farsi)", "persan", "персидский", "فارسی", "الفارسية", "പേർഷ്യൻ", "περσικά", "Farsça" -> "fa"
            "swahili", "souahéli", "суахили", "سواحلی", "السواحيلية", "സ്വാഹിലി", "σουαχίλι", "Svahilice" -> "sw"
            "romanian", "roumain", "rumänisch", "rumano", "rumeno", "romeno", "румынский", "رومانیہ", "الرومانية", "റൊമാനിയൻ", "ρουμανικά", "Romence" -> "ro"
            "czech", "tchèque", "tschechisch", "checo", "ceco", "чешский", "چیک", "التشيكية", "ചെക്ക്", "τσέχικα", "Çekçe" -> "cs"
            "hungarian", "hongrois", "ungarisch", "húngaro", "ungherese", "венгерский", "ہنگری", "المجرية", "ഹംഗേറിയൻ", "ουγγρικά", "Macarca" -> "hu"
            "filipino (tagalog)", "tagalog", "filipino", "philippin (tagalog)", "тагальский", "فلپائنی", "الفلبينية", "ഫിലിപ്പിനോ", "φιλιππινέζικα", "Filipince" -> "tl"
            "malay", "malais", "malaiisch", "malayo", "malese", "малайский", "ملائی", "الملايوية", "മലായ്", "μαλαισιανά", "Malayca" -> "ms"
            "serbian", "serbe", "serbisch", "serbio", "сербский", "سربین", "الصربية", "സെർബിയൻ", "σερβικά", "Sırpça" -> "sr"
            "croatian", "croate", "kroatisch", "croata", "хорватский", "کروشین", "الكرواتية", "ക്രൊയേഷ്യൻ", "κροατικά", "Hırvatça" -> "hr"
            "bulgarian", "bulgare", "bulgarisch", "búlgaro", "болгарский", "بلغاریائی", "البلغارية", "ബൾഗേറിയൻ", "βουλγαρικά", "Bulgarca" -> "bg"
            "slovak", "slovaque", "slowakisch", "eslovaco", "словацкий", "سلوواک", "السلوفاكية", "സ്ലോവാക്", "σλοβακικά", "Slovakça" -> "sk"
            "slovenian", "slovène", "slowenisch", "esloveno", "словенский", "سلووین", "السلوفينية", "സ്ലൊവേനിയൻ", "σλοβενικά", "Slovence" -> "sl"
            "lithuanian", "lituanien", "litauisch", "lituano", "литовский", "لتھواینین", "الليتوانية", "ലിത്വാനിയൻ", "λιθουανικά", "Litvanca" -> "lt"
            "latvian", "letton", "lettisch", "letón", "латышский", "لاطویائی", "اللاتفية", "ലാത്വിയൻ", "λετονικά", "Letonca" -> "lv"
            "estonian", "estonien", "estnisch", "estonio", "эстонский", "اسٹونین", "الإستونية", "എസ്റ്റോണിയൻ", "εσθονικά", "Estonca" -> "et"
            "catalan", "catalán", "katalanisch", "каталанский", "کیٹالان", "الكتالانية", "കറ്റാലൻ", "καταλανικά", "Katalanca" -> "ca"
            "basque", "baskisch", "vasco", "euskera", "баскский", "باسکی", "الباسكية", "ബാസ്ക്", "βασκικά", "Baskça" -> "eu"
            "afrikaans" -> "af"
            "albanian", "albanais", "albanisch", "albanés", "албанский" -> "sq"
            "belarusian", "biélorusse", "belarussisch", "bielorruso", "белорусский" -> "be"
            "esperanto" -> "eo"
            "galician", "galicien", "galizisch", "gallego", "галисийский" -> "gl"
            "georgian", "géorgien", "georgisch", "georgiano", "грузинский" -> "ka"
            "haitian creole", "haitian", "haïtien" -> "ht"
            "icelandic", "islandais", "isländisch", "islandés", "исландский" -> "is"
            "irish", "irlandais", "irisch", "irlandés", "ирландский" -> "ga"
            "macedonian", "macédonien", "mazedonisch", "macedonio", "македонский" -> "mk"
            "maltese", "maltais", "maltesisch", "maltés", "мальтийский" -> "mt"
            "welsh", "gallois", "walisisch", "galés", "валлийский" -> "cy"
            else -> {
                try {
                    val matched = java.util.Locale.getAvailableLocales().firstOrNull {
                        it.getDisplayLanguage(it).equals(lower, ignoreCase = true) ||
                        it.getDisplayLanguage(java.util.Locale.ENGLISH).equals(lower, ignoreCase = true) ||
                        it.getDisplayLanguage(java.util.Locale.getDefault()).equals(lower, ignoreCase = true)
                    }
                    if (matched != null && matched.language.isNotBlank()) {
                        matched.language.lowercase()
                    } else {
                        val parsed = java.util.Locale.forLanguageTag(lower).language
                        if (parsed.isNotBlank() && parsed.length in 2..3) parsed.lowercase() else "en"
                    }
                } catch (_: Throwable) {
                    "en"
                }
            }
        }
    }

    private fun detectSourceLanguage(context: Context, text: String, targetLangCode: String? = null): String {
        return LanguageDetector.detect(context, text, targetLangCode)
    }

    private fun getLanguageDisplayName(context: Context, code: String): String {
        if (code.equals("keyboard", ignoreCase = true) || code.equals("default", ignoreCase = true)) {
            return context.getString(R.string.translate_language_keyboard)
        }
        val names = context.resources.getStringArray(R.array.translate_language_names)
        val codes = context.resources.getStringArray(R.array.translate_language_codes)
        val index = codes.indexOfFirst { it.equals(code, ignoreCase = true) }
        if (index != -1 && index < names.size) {
            return names[index]
        }
        val localeName = java.util.Locale(code).getDisplayLanguage(java.util.Locale.ENGLISH)
        return if (localeName.isNotBlank()) localeName else code.uppercase()
    }

    /**
     * Proofread text asynchronously and call the callback with the result.
     */
    fun proofreadAsync(
        context: Context,
        text: String,
        hasSelection: Boolean,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        performAsyncOperation(
            context = context,
            text = text,
            noTextErrorResId = R.string.proofread_no_text,
            errorResId = R.string.proofread_error,
            apiCall = { service -> service.proofread(text) },
            onSuccess = onSuccess,
            onError = onError
        )
    }
    
    interface ProofreadCallback {
        fun onSuccess(proofreadText: String)
        fun onError(errorMessage: String)
    }
    
    fun proofreadAsync(
        context: Context,
        text: String,
        hasSelection: Boolean,
        callback: ProofreadCallback
    ) {
        proofreadAsync(
            context = context,
            text = text,
            hasSelection = hasSelection,
            onSuccess = { callback.onSuccess(it) },
            onError = { callback.onError(it) }
        )
    }

    fun translateAsync(
        context: Context,
        text: String,
        hasSelection: Boolean,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val prefs = context.prefs()
        val translationEngine = prefs.getString("pref_translation_engine", prefs.getString("pref_translation_method", "plugin") ?: "plugin") ?: "plugin"

        val hasPlugin = TranslationLoader.hasPlugin(context)
        val usePlugin = translationEngine != "ai"

        performAsyncOperation(
            context = context,
            text = text,
            noTextErrorResId = R.string.translate_no_text,
            errorResId = R.string.translate_error,
            loadingKey = ToolbarKey.TRANSLATE,
            skipModelCheck = usePlugin,
            apiCall = { service ->
                val pluginProvider = if (usePlugin) TranslationLoader.getProvider(context) else null
                val targetLang = service.getTargetLanguage()
                val targetLangCode = getLangCode(targetLang)
                val configuredSourceLang = service.getSourceLanguage()
                val sourceLangCode = if (configuredSourceLang.isNotBlank() && !configuredSourceLang.equals("auto", ignoreCase = true)) {
                    getLangCode(configuredSourceLang)
                } else {
                    detectSourceLanguage(context, text, targetLangCode)
                }

                val hasLocalModel = !service.getModelPath().isNullOrBlank()

                if (pluginProvider != null && pluginProvider.isAvailable()) {
                    val missingModels = mutableListOf<String>()
                    if (sourceLangCode != "auto" && sourceLangCode != "en") {
                        val isDownloaded = try {
                            pluginProvider.isModelDownloaded(sourceLangCode)
                        } catch (_: Throwable) {
                            false
                        } || helium314.keyboard.latin.translation.TranslationModelImporter.isModelInstalled(context, sourceLangCode)
                        if (!isDownloaded) {
                            missingModels.add(sourceLangCode)
                        }
                    }
                    if (targetLangCode != "en" && !missingModels.contains(targetLangCode)) {
                        val isDownloaded = try {
                            pluginProvider.isModelDownloaded(targetLangCode)
                        } catch (_: Throwable) {
                            false
                        } || helium314.keyboard.latin.translation.TranslationModelImporter.isModelInstalled(context, targetLangCode)
                        if (!isDownloaded) {
                            missingModels.add(targetLangCode)
                        }
                    }

                    if (missingModels.isNotEmpty()) {
                        val missingNames = missingModels.joinToString(", ") { getLanguageDisplayName(context, it) }
                        val errorMsg = context.getString(R.string.translation_specific_model_not_downloaded, missingNames)
                        if (translationEngine == "plugin" || !hasLocalModel) {
                            mainHandler.post {
                                KeyboardSwitcher.getInstance().showToast(errorMsg, true)
                            }
                            return@performAsyncOperation Result.failure(Exception(errorMsg))
                        } else {
                            mainHandler.post {
                                KeyboardSwitcher.getInstance().showToast(
                                    context.getString(R.string.translation_switching_to_ai, missingNames),
                                    false
                                )
                            }
                            Log.i("ProofreadHelper", "Plugin model for $missingNames not downloaded, falling back to local AI")
                            return@performAsyncOperation service.translate(text)
                        }
                    }

                    try {
                        Log.i("ProofreadHelper", "Translating via Translation Plugin (source: $sourceLangCode, target: $targetLangCode)")
                        val result = pluginProvider.translate(text, targetLangCode, sourceLangCode)
                        currentCoroutineContext().ensureActive() // no fallback to AI after cancelling
                        if (result.isNotBlank()) {
                            Result.success(result)
                        } else if (translationEngine == "plugin" || !hasLocalModel) {
                            Result.failure(Exception("Plugin translation returned empty result"))
                        } else {
                            mainHandler.post {
                                KeyboardSwitcher.getInstance().showToast(
                                    context.getString(R.string.translation_plugin_fallback_to_ai),
                                    false
                                )
                            }
                            Log.w("ProofreadHelper", "Plugin returned blank text, falling back to local AI")
                            service.translate(text)
                        }
                    } catch (e: Throwable) {
                        currentCoroutineContext().ensureActive()
                        val errorMsg = if (e.message?.contains("not installed for en", ignoreCase = true) == true) {
                            val missingCode = if (sourceLangCode != "en") sourceLangCode else targetLangCode
                            val missingName = getLanguageDisplayName(context, missingCode)
                            context.getString(R.string.translation_specific_model_not_downloaded, missingName)
                        } else {
                            e.message ?: "Translation error"
                        }
                        if (translationEngine == "plugin" || !hasLocalModel) {
                            Result.failure(Exception(errorMsg, e))
                        } else {
                            mainHandler.post {
                                KeyboardSwitcher.getInstance().showToast(
                                    context.getString(R.string.translation_plugin_fallback_to_ai),
                                    false
                                )
                            }
                            Log.e("ProofreadHelper", "Plugin translation failed, falling back to local AI", e)
                            service.translate(text)
                        }
                    }
                } else if (translationEngine == "plugin" || !hasLocalModel) {
                    mainHandler.post {
                        KeyboardSwitcher.getInstance().showToast(
                            context.getString(R.string.translation_model_not_downloaded),
                            true
                        )
                    }
                    Result.failure(Exception("Translation plugin not available"))
                } else {
                    if (translationEngine != "ai") {
                        mainHandler.post {
                            KeyboardSwitcher.getInstance().showToast(
                                context.getString(R.string.translation_plugin_fallback_to_ai),
                                false
                            )
                        }
                    }
                    Log.i("ProofreadHelper", if (translationEngine == "ai") "Translating via local AI model" else "Plugin unavailable, translating via local AI model")
                    service.translate(text)
                }
            },
            onSuccess = onSuccess,
            onError = onError
        )
    }
    
    fun translateAsync(
        context: Context,
        text: String,
        hasSelection: Boolean,
        callback: ProofreadCallback
    ) {
        translateAsync(
            context = context,
            text = text,
            hasSelection = hasSelection,
            onSuccess = { callback.onSuccess(it) },
            onError = { callback.onError(it) }
        )
    }
    fun customAsync(
        context: Context,
        text: String,
        prompt: String,
        hasSelection: Boolean,
        showThinking: Boolean,
        /** the key that started the request, it shows an X while it runs */
        toolbarKey: ToolbarKey? = null,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        performAsyncOperation(
            context = context,
            text = text,
            noTextErrorResId = R.string.proofread_no_text,
            errorResId = R.string.proofread_error,
            loadingKey = toolbarKey ?: ToolbarKey.PROOFREAD,
            apiCall = { service -> service.proofread(text, overridePrompt = prompt, showThinking = showThinking) },
            onSuccess = onSuccess,
            onError = onError,
            allowEmptyInput = true // the prompt may work without text
        )
    }

    fun customAsync(
        context: Context,
        text: String,
        prompt: String,
        hasSelection: Boolean,
        showThinking: Boolean = false,
        callback: ProofreadCallback
    ) {
        customAsync(
            context = context,
            text = text,
            prompt = prompt,
            hasSelection = hasSelection,
            showThinking = showThinking,
            onSuccess = { callback.onSuccess(it) },
            onError = { callback.onError(it) }
        )
    }
}
