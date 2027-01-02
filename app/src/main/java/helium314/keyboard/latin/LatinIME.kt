package helium314.keyboard.latin

import helium314.keyboard.latin.utils.applyKeyboardStyle
import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Region
import android.graphics.drawable.ColorDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Message
import android.os.Process
import android.text.InputType
import android.util.PrintWriterPrinter
import android.util.Printer
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InlineSuggestion
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputMethodSubtype
import android.widget.FrameLayout
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import com.leanbitlab.leantype.voice.VoiceConstants
import helium314.keyboard.accessibility.AccessibilityUtils
import helium314.keyboard.compat.AppQuirksManager
import helium314.keyboard.compat.BrowserDetector
import helium314.keyboard.compat.EditorInfoCompatUtils
import helium314.keyboard.compat.isDeviceLocked
import helium314.keyboard.compat.refreshDeviceLocked
import helium314.keyboard.latin.style.UnicodeStyleEngine
import helium314.keyboard.compat.ImeCompat.shouldSwitchToOtherInputMethods
import helium314.keyboard.compat.ImeCompat.switchInputMethod
import helium314.keyboard.compat.ImeCompat.switchInputMethodAndSubtypeCompat
import helium314.keyboard.compat.ImeCompat.switchInputMethodCompat
import helium314.keyboard.compat.locale
import helium314.keyboard.dictionarypack.DictionaryPackConstants
import helium314.keyboard.event.Event
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.event.InputTransaction
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.KeyboardActionListenerImpl
import helium314.keyboard.keyboard.KeyboardId
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.MainKeyboardView
import helium314.keyboard.keyboard.emoji.EmojiPalettesView
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.CoordinateUtils
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.common.setInsetsOutlineProvider
import helium314.keyboard.latin.cjk.CjkCandidate
import helium314.keyboard.latin.cjk.CjkCandidateStripView
import helium314.keyboard.latin.cjk.CjkInputManager
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.inputlogic.InputLogic
import helium314.keyboard.latin.personalization.PersonalizationHelper
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsValues
import helium314.keyboard.latin.suggestions.SuggestionStripView
import helium314.keyboard.latin.suggestions.SuggestionStripViewAccessor
import helium314.keyboard.latin.suggestions.VoiceVisualizerView
import helium314.keyboard.latin.touchinputconsumer.GestureConsumer
import helium314.keyboard.latin.utils.createInputMethodPickerDialog
import helium314.keyboard.latin.utils.getDisplayContext
import helium314.keyboard.latin.utils.isBrightColor
import helium314.keyboard.latin.utils.isRemovedFromWindowManager
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.updateSoftInputWindowLayoutParameters
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.ExecutorUtils
import helium314.keyboard.latin.utils.InlineAutofillUtils
import helium314.keyboard.latin.gesture.SwipeDecoder
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.InputTypeUtils
import helium314.keyboard.latin.utils.LeakGuardHandlerWrapper
import helium314.keyboard.latin.utils.LocaleUtils
import helium314.keyboard.latin.ai.OfflineAiLoader
import helium314.keyboard.latin.sound.CustomSoundManager
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.ProofreadHelper
import helium314.keyboard.latin.utils.RecapitalizeMode
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.RevertedCorrectionHistory
import helium314.keyboard.latin.utils.ScreenProfileProvider
import helium314.keyboard.latin.utils.StatsUtils
import helium314.keyboard.latin.utils.StatsUtilsManager
import helium314.keyboard.latin.utils.SubtypeLocaleUtils
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.SubtypeState
import helium314.keyboard.latin.utils.getSecondaryLocales
import helium314.keyboard.latin.utils.locale
import helium314.keyboard.latin.utils.mainLayoutName
import helium314.keyboard.latin.translation.TranslationModelImporter
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.voice.VoiceInputManager
import helium314.keyboard.latin.voice.VoicePluginManager
import helium314.keyboard.settings.SettingsActivity2
import helium314.keyboard.settings.SettingsDestination
import java.io.FileDescriptor
import java.io.PrintWriter
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * Input method implementation for Qwerty'ish keyboard.
 */
class LatinIME : InputMethodService(),
    SuggestionStripView.Listener,
    SuggestionStripViewAccessor,
    DictionaryFacilitator.DictionaryInitializationListener {

    private var lastSettingsLocale: Locale? = null
    private var lastInputType = 0
    private var lastOrientation = 0
    private var lastNightMode = 0
    private var lastPackageName: String? = null
    private var lastImeOptions = 0
    private var lastPrivateImeOptions: String? = null
    private var lastInputPackageName: String? = null

    val mSettings: Settings = Settings.getInstance()
    val settings: Settings get() = mSettings

    private val dictionaryFacilitator: DictionaryFacilitator = DictionaryFacilitatorProvider.getDictionaryFacilitator(false)

    val mHandler: UIHandler = UIHandler(this)
    val handler: UIHandler get() = mHandler

    val mInputLogic: InputLogic = InputLogic(this, this, dictionaryFacilitator)
    val inputLogic: InputLogic get() = mInputLogic

    val mKeyboardSwitcher: KeyboardSwitcher = KeyboardSwitcher.getInstance()
    val keyboardSwitcher: KeyboardSwitcher get() = mKeyboardSwitcher

    val mKeyboardActionListener: KeyboardActionListener = KeyboardActionListenerImpl(this, mInputLogic)
    val keyboardActionListener: KeyboardActionListener get() = mKeyboardActionListener

    private var originalNavBarColor = 0
    private var originalNavBarFlags = 0
    private var originalNavBarSaved = false
    private var lastMainDictionaryAvailable = false

    var mInputView: View? = null
    val inputView: View?
        get() = mInputView

    private var insetsUpdater: helium314.keyboard.latin.common.InsetsOutlineProvider? = null
    private var suggestionStripView: SuggestionStripView? = null
    private var cjkCandidateStripView: CjkCandidateStripView? = null
    lateinit var richImm: RichInputMethodManager
        private set

    private val subtypeState = SubtypeState { subtype ->
        switchToSubtype(subtype)
    }

    private val statsUtilsManager: StatsUtilsManager = StatsUtilsManager.getInstance()

    private var isExecutingStartShowingInputView = false
    private var isExplicitShowRequested = false
    internal var displayContext: Context? = null

    private val dictionaryPackInstallReceiver: BroadcastReceiver = DictionaryPackInstallBroadcastReceiver(this)
    private val dictionaryDumpBroadcastReceiver: BroadcastReceiver = DictionaryDumpBroadcastReceiver(this)
    private val restartAfterDeviceUnlockReceiver = RestartAfterDeviceUnlockReceiver()

    private var optionsDialog: AlertDialog? = null
    private val isHardwareAcceleratedDrawingEnabled: Boolean

    private var gestureConsumer: GestureConsumer = GestureConsumer.NULL_GESTURE_CONSUMER
    val clipboardHistoryManager = ClipboardHistoryManager(this)
    private val mathSuggestionManager = MathSuggestionManager(this)
    var floatingKeyboardManager: FloatingKeyboardManager? = null
    private val mTempLocation = IntArray(2)
    private val mTempRect = Rect()
    private val mFloatingTouchableRect = Rect()
    @Volatile var isCursorGestureActive = false

    private var voicePluginManager: VoicePluginManager? = null
    private var voiceInputManager: VoiceInputManager? = null
    private var lastVoiceState = VoiceInputManager.VoiceState.IDLE
    private var lastVoiceKeepScreenOn: Boolean? = null
    private var lastEditorKey: EditorKey? = null

    private var appliedLanguage = ""

    init {
        isHardwareAcceleratedDrawingEnabled = this.enableHardwareAcceleration()
        Log.i(TAG, "Hardware accelerated drawing: $isHardwareAcceleratedDrawingEnabled")
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        val prefs = DeviceProtectedUtils.getSharedPreferences(newBase)
        val lang = prefs.getString(Settings.PREF_APP_LANGUAGE, Defaults.PREF_APP_LANGUAGE)
        appliedLanguage = lang ?: Defaults.PREF_APP_LANGUAGE
        LocaleUtils.applyAppLanguageToResources(this, appliedLanguage)
    }

    override fun onCreate() {
        sInstance = this
        KeyboardIconsSet.instance.loadIcons(this)
        SwipeDecoder.isInstalled(this) // lets the plugin take over from a supplied library from the first swipe
        richImm = RichInputMethodManager.getInstance()
        AudioAndHapticFeedbackManager.init(this)
        AccessibilityUtils.init(this)
        AppQuirksManager.init(this)
        RevertedCorrectionHistory.init(this)
        statsUtilsManager.onCreate(this, dictionaryFacilitator)
        displayContext = getDisplayContext()
        KeyboardSwitcher.init(this)
        floatingKeyboardManager = FloatingKeyboardManager(this, this)
        val vpm = VoicePluginManager(this)
        voicePluginManager = vpm
        voiceInputManager = VoiceInputManager(this, vpm).apply {
            onOfflineSessionIdle = { releaseVoicePluginOnIdle(preserveExistingSchedule = false) }
        }
        
        setTheme(R.style.platformInputMethodTheme)
        super.onCreate()
        window?.window?.let { win ->
            win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            win.setWindowAnimations(0)
        }

        loadSettings()
        settings.startListener()
        clipboardHistoryManager.onCreate()
        handler.onCreate()

        val filter = IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION)
        ContextCompat.registerReceiver(this, ringerModeChangeReceiver, filter, ContextCompat.RECEIVER_EXPORTED)

        val screenFilter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        ContextCompat.registerReceiver(this, screenStateReceiver, screenFilter, ContextCompat.RECEIVER_EXPORTED)

        val packageFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme(SCHEME_PACKAGE)
        }
        ContextCompat.registerReceiver(this, dictionaryPackInstallReceiver, packageFilter, ContextCompat.RECEIVER_NOT_EXPORTED)

        val newDictFilter = IntentFilter(DictionaryPackConstants.NEW_DICTIONARY_INTENT_ACTION)
        ContextCompat.registerReceiver(this, dictionaryPackInstallReceiver, newDictFilter, ContextCompat.RECEIVER_EXPORTED)

        val dictDumpFilter = IntentFilter(DictionaryDumpBroadcastReceiver.DICTIONARY_DUMP_INTENT_ACTION)
        ContextCompat.registerReceiver(this, dictionaryDumpBroadcastReceiver, dictDumpFilter, ContextCompat.RECEIVER_NOT_EXPORTED)

        val restartAfterUnlockFilter = IntentFilter()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            restartAfterUnlockFilter.addAction(Intent.ACTION_USER_UNLOCKED)
        }
        ContextCompat.registerReceiver(this, restartAfterDeviceUnlockReceiver, restartAfterUnlockFilter, ContextCompat.RECEIVER_NOT_EXPORTED)

        val layoutSwitchFilter = IntentFilter().apply {
            addAction(ACTION_SWITCH_SUBTYPE)
            addAction(ACTION_SWITCH_LAYOUT)
            addAction(ACTION_SWITCH_MODE)
        }
        ContextCompat.registerReceiver(this, layoutSwitchReceiver, layoutSwitchFilter, ContextCompat.RECEIVER_EXPORTED)

        StatsUtils.onCreate(settings.current, richImm)
        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
            TranslationModelImporter.migrateLegacyModels(this)
            helium314.keyboard.latin.handwriting.HandwritingModelImporter.migrateLegacyModels(this)
            helium314.keyboard.latin.utils.TextExpanderImageUtils.cleanUpOrphanedImages(this)
        }
    }

    private fun loadSettings() {
        val locale = richImm.currentSubtypeLocale
        val editorInfo = currentInputEditorInfo
        val inputType = editorInfo?.inputType ?: 0
        val orientation = resources.configuration.orientation
        val nightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val packageName = editorInfo?.packageName
        // InputAttributes read these too, e.g. "no personalized learning" (incognito) of private browser tabs
        val imeOptions = editorInfo?.imeOptions ?: 0
        val privateImeOptions = editorInfo?.privateImeOptions

        if (!sSettingsDirty &&
            locale == lastSettingsLocale &&
            inputType == lastInputType &&
            orientation == lastOrientation &&
            orientation == settings.current.mDisplayOrientation && // others also load settings
            nightMode == lastNightMode &&
            packageName == lastPackageName &&
            imeOptions == lastImeOptions &&
            privateImeOptions == lastPrivateImeOptions
        ) {
            return
        }

        sSettingsDirty = false
        lastSettingsLocale = locale
        lastInputType = inputType
        lastOrientation = orientation
        lastNightMode = nightMode
        lastPackageName = packageName
        lastImeOptions = imeOptions
        lastPrivateImeOptions = privateImeOptions

        val inputAttributes = InputAttributes(editorInfo, isFullscreenMode, packageName)
        val currentKeyboardScript = keyboardSwitcher.currentKeyboardScript
        settings.loadSettings(this, locale, inputAttributes, currentKeyboardScript)

        val currentSettingsValues = settings.current
        AudioAndHapticFeedbackManager.getInstance().onSettingsChanged(currentSettingsValues)

        val prefs = DeviceProtectedUtils.getSharedPreferences(this)
        if (prefs.getBoolean("pref_gesture_lib_just_installed", false)) {
            prefs.edit().remove("pref_gesture_lib_just_installed").apply()
            resetSuggestMainDict()
        } else if (!handler.hasPendingReopenDictionaries()) {
            resetDictionaryFacilitatorIfNecessary()
        }

        inputLogic.suggest.clearNextWordSuggestionsCache()
        inputLogic.updateEmojiDictionary(locale)
        statsUtilsManager.onLoadSettings(this, currentSettingsValues)
    }

    override fun onUpdateMainDictionaryAvailability(isMainDictionaryAvailable: Boolean) {
        keyboardSwitcher.mainKeyboardView?.setMainDictionaryAvailability(isMainDictionaryAvailable)
        handler.post {
            if (isMainDictionaryAvailable) {
                prepareBuiltInSwipe()
                preloadSwipeWords()
            }
            if (lastMainDictionaryAvailable != isMainDictionaryAvailable) {
                inputLogic.suggest.clearNextWordSuggestionsCache()
                if (isMainDictionaryAvailable && !handler.hasPendingWaitForDictionaryLoad()) {
                    handler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_TYPING)
                }
            }
            lastMainDictionaryAvailable = isMainDictionaryAvailable
            if (handler.hasPendingWaitForDictionaryLoad()) {
                handler.cancelWaitForDictionaryLoad()
                handler.postResumeSuggestions(false)
            }
        }
    }

    fun resetDictionaryFacilitatorIfNecessary() {
        val subtypeSwitcherLocale = richImm.currentSubtypeLocale
        val subtypeLocale = subtypeSwitcherLocale ?: resources.configuration.locale()

        val locales = ArrayList<Locale>().apply {
            add(subtypeLocale)
            addAll(settings.current.mSecondaryLocales)
        }

        if (dictionaryFacilitator.usesSameSettings(
                locales,
                settings.current.mUseAppsDictionary,
                settings.current.mUsePersonalizedDicts
            )
        ) {
            return
        }

        handler.post {
            inputLogic.suggest.clearNextWordSuggestionsCache()
            lastMainDictionaryAvailable = false
        }
        resetDictionaryFacilitator(subtypeLocale)
    }

    private fun resetDictionaryFacilitator(locale: Locale) {
        val settingsValues = settings.current
        try {
            dictionaryFacilitator.resetDictionaries(
                this, locale,
                settingsValues.mUseAppsDictionary,
                settingsValues.mUsePersonalizedDicts, false, "", this
            )
        } catch (e: Throwable) {
            Log.e(TAG, "Could not reset dictionary facilitator, please fix ASAP", e)
        }
        inputLogic.suggest.setAutoCorrectionThreshold(settingsValues.mAutoCorrectionThreshold)
    }

    fun resetSuggestMainDict() {
        val settingsValues = settings.current
        dictionaryFacilitator.resetDictionaries(
            this, dictionaryFacilitator.mainLocale,
            settingsValues.mUseAppsDictionary,
            settingsValues.mUsePersonalizedDicts, true, "", this
        )
        EmojiPalettesView.closeDictionaryFacilitator()
    }

    val localeAndConfidenceInfo: String? get() = dictionaryFacilitator.localesAndConfidences()

    fun isLowercaseFormMainDictWord(word: String) = dictionaryFacilitator.isLowercaseFormMainDictWord(word)

    override fun onDestroy() {
        CjkInputManager.getInstance(this).setUiListener(null) // it holds on to this service
        if (sInstance === this) sInstance = null
        if (SwipeDecoder.available) SwipeDecoder.markStale()
        updateVoiceKeepScreenOn(VoiceInputManager.VoiceState.IDLE)
        if (isShowingOptionDialog()) {
            try {
                optionsDialog?.dismiss()
            } catch (e: Exception) {
                Log.w(TAG, "optionsDialog dismiss threw onDestroy", e)
            }
            optionsDialog = null
        }
        voiceInputManager?.release(); voiceInputManager = null
        voicePluginManager?.release(); voicePluginManager = null
        handler.removeCallbacksAndMessages(null)
        floatingKeyboardManager?.destroy()
        clipboardHistoryManager.onDestroy()
        KeyboardLayoutSet.clearKeyboardCache() // the cached keyboards know this service
        
        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
            dictionaryFacilitator.closeDictionaries()
        }
        
        settings.onDestroy()
        try { unregisterReceiver(ringerModeChangeReceiver) } catch (e: Exception) {}
        try { unregisterReceiver(screenStateReceiver) } catch (e: Exception) {}
        try { unregisterReceiver(dictionaryPackInstallReceiver) } catch (e: Exception) {}
        try { unregisterReceiver(dictionaryDumpBroadcastReceiver) } catch (e: Exception) {}
        try { unregisterReceiver(restartAfterDeviceUnlockReceiver) } catch (e: Exception) {}
        try { unregisterReceiver(layoutSwitchReceiver) } catch (e: Exception) {}
        
        statsUtilsManager.onDestroy(this)
        AudioAndHapticFeedbackManager.getInstance().onDestroy()
        super.onDestroy()
        deallocateMemory()
    }

    private fun isImeSuppressedByHardwareKeyboard(): Boolean {
        val switcher = KeyboardSwitcher.getInstance()
        if (switcher.isShowingEmojiPalettes || switcher.isShowingClipboardHistory) return false
        return !onEvaluateInputViewShown() && switcher.isImeSuppressedByHardwareKeyboard(settings.current, switcher.keyboardSwitchState)
    }

    override fun onConfigurationChanged(conf: Configuration) {
        super.onConfigurationChanged(conf)
        dismissPhysicalKeyChoices() // for example when a keyboard is connected or disconnected
        ScreenProfileProvider.invalidateCache()
        displayContext = getDisplayContext()
        val oldSettingsValues = settings.current // the changes below are against these, not the reloaded ones
        loadSettings()
        
        val prefs = DeviceProtectedUtils.getSharedPreferences(this)
        val lang = prefs.getString(Settings.PREF_APP_LANGUAGE, Defaults.PREF_APP_LANGUAGE)
        if (!lang.isNullOrEmpty() && lang != "system") {
            val locale = LocaleUtils.parseLocale(lang)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                conf.setLocales(android.os.LocaleList(locale))
            } else {
                @Suppress("DEPRECATION")
                conf.locale = locale
            }
        }
        
        val settingsValues = settings.current
        Log.i(TAG, "onConfigurationChanged")
        SubtypeSettings.reloadSystemLocales(this)
        
        if (oldSettingsValues.mDisplayOrientation != conf.orientation) {
            handler.startOrientationChanging()
            inputLogic.onOrientationChange(settings.current)
            floatingKeyboardManager?.forgetDocking() // shown again below
        }
        
        if (oldSettingsValues.mHasHardwareKeyboard != Settings.readHasHardwareKeyboard(conf)) {
            if (isImeSuppressedByHardwareKeyboard()) {
                cleanupInternalStateForFinishInput()
            }
        }
        
        keyboardSwitcher.onConfigurationChanged(conf)
        // Changing the attributes of a window that is not added can throw (#1127); onStartInputView redoes the rest.
        // Not isAttachedToWindow: that stays false until the first frame.
        if (window?.window?.decorView?.parent == null) return
        keyboardSwitcher.updateKeyboardTheme(displayContext ?: this)
        val fkm = floatingKeyboardManager
        if (fkm != null) {
            val isLandscape = conf.orientation == Configuration.ORIENTATION_LANDSCAPE
            if (settingsValues.mFloatingKeyboardLandscape && isLandscape) {
                if (!fkm.isFloating) {
                    val autoLandscape = !(settingsValues.mRememberFloatingKeyboard && fkm.wasFloatingLastTime())
                    fkm.show(isAutoLandscape = autoLandscape)
                } else {
                    fkm.onOrientationChanged(isLandscape)
                }
            } else if (fkm.isAutoLandscapeFloating && !isLandscape) {
                fkm.hide(showDockedKeyboard = true)
            } else if (fkm.isFloating) {
                fkm.onOrientationChanged(isLandscape)
            }
            fkm.resetDragAndResizeState()
        }
        setNavigationBarColor()
    }

    fun onAppLanguageChanged() {
        val prefs = DeviceProtectedUtils.getSharedPreferences(this)
        val lang = prefs.getString(Settings.PREF_APP_LANGUAGE, Defaults.PREF_APP_LANGUAGE)
        appliedLanguage = lang ?: Defaults.PREF_APP_LANGUAGE
        LocaleUtils.applyAppLanguageToResources(this, appliedLanguage)
        displayContext?.let { LocaleUtils.applyAppLanguageToResources(it, appliedLanguage) }
        KeyboardIconsSet.instance.loadIcons(this)
        KeyboardLayoutSet.onSystemLocaleChanged()
        SubtypeSettings.reloadSystemLocales(this)
        keyboardSwitcher.setThemeNeedsReload()
        keyboardSwitcher.updateKeyboardTheme(displayContext ?: this)
        keyboardSwitcher.reloadKeyboard()
        suggestionStripView?.onAppLanguageChanged()
        keyboardSwitcher.emojiPalettesView?.clearKeyboardCache()
    }

    override fun onInitializeInterface() {
        displayContext = getDisplayContext()
        Log.d(TAG, "onInitializeInterface")
        keyboardSwitcher.updateKeyboardTheme(displayContext ?: this)
    }

    override fun onCreateInputView(): View {
        StatsUtils.onCreateInputView()
        return keyboardSwitcher.onCreateInputView(getDisplayContext(), isHardwareAcceleratedDrawingEnabled)
    }

    override fun setInputView(view: View) {
        super.setInputView(view)
        mInputView = view
        lastVoiceKeepScreenOn = null
        insetsUpdater = setInsetsOutlineProvider(view)
        updateSoftInputWindowLayoutParameters(inputView)
        
        suggestionStripView = view.findViewById(R.id.suggestion_strip_view)
        suggestionStripView?.let { strip ->
            strip.setRtl(richImm.currentSubtype.isRtlSubtype)
            strip.setListener(this, view)
        }

        cjkCandidateStripView = view.findViewById(R.id.cjk_candidate_strip_view)
        cjkCandidateStripView?.onCandidateClickListener = { index ->
            CjkInputManager.getInstance(this).selectCandidate(index, currentInputConnection)
        }

        CjkInputManager.getInstance(this).setUiListener(object : CjkInputManager.CjkUiListener {
            override fun onUpdateCandidates(candidates: List<CjkCandidate>, selectedIndex: Int, preedit: String) {
                cjkCandidateStripView?.update(candidates, selectedIndex, preedit)
            }

            override fun onClearCandidates() {
                cjkCandidateStripView?.clear()
            }

            override fun onSetCandidateStripVisibility(visible: Boolean) {
                if (visible) {
                    suggestionStripView?.visibility = View.GONE
                    cjkCandidateStripView?.applyTheme()
                    cjkCandidateStripView?.visibility = View.VISIBLE
                } else {
                    cjkCandidateStripView?.visibility = View.GONE
                    val hideSuggestionStrip = settings.current.mToolbarMode == ToolbarMode.HIDDEN
                    suggestionStripView?.visibility = if (hideSuggestionStrip) View.GONE else View.VISIBLE
                }
            }
        })
        
        floatingKeyboardManager?.takeIf { it.isFloating }?.onInputViewRecreated(view)

        val decor = window?.window?.decorView as? ViewGroup
        decor?.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
            override fun onChildViewAdded(parent: View?, child: View?) {
                val isFloatingNow = FloatingKeyboardManager.isFloatingMode(displayContext ?: this@LatinIME)
                if (isFloatingNow) {
                    updateNavigationBarFrameVisibility(true)
                }
            }
            override fun onChildViewRemoved(parent: View?, child: View?) {}
        })
        
        voiceInputManager?.setListener(object : VoiceInputManager.VoiceInputListener {
            override fun onStateChanged(state: VoiceInputManager.VoiceState) { onVoiceStateChanged(state) }
            override fun onScreenKeepAliveChanged(keepAlive: Boolean) {
                updateVoiceKeepScreenOn(voiceInputManager?.getState() ?: lastVoiceState)
            }
            override fun onError(message: String, canRetry: Boolean) {
                suggestionStripView?.showVoiceErrorWithRetry(
                    message = message,
                    onRetry = if (!canRetry) null else Runnable {
                        if (voiceInputManager?.lastFailedOnlineAudio != null) {
                            voiceInputManager?.retryLastFailedOnlineVoice()
                        } else {
                            voiceInputManager?.startVoice()
                        }
                    },
                    onDismiss = Runnable {
                        voiceInputManager?.clearFailedAudio()
                        suggestionStripView?.hideVoiceStatus()
                    }
                )
                // toast only when the strip can't show the error (hidden toolbar mode, no input view)
                if (suggestionStripView?.isShown != true) {
                    Toast.makeText(this@LatinIME, message, Toast.LENGTH_SHORT).show()
                }
                onVoiceStateChanged(VoiceInputManager.VoiceState.ERROR)
            }
        })
    }

    /** Call on the main thread. Not posted: a late update would replace an error that is already shown. */
    fun onVoiceStateChanged(state: VoiceInputManager.VoiceState) {
        if (state == lastVoiceState) return
        lastVoiceState = state
        updateVoiceKeepScreenOn(state)
        suggestionStripView?.let { strip ->
            when (state) {
                VoiceInputManager.VoiceState.CONNECTING_PLUGIN, VoiceInputManager.VoiceState.STARTING_SESSION -> {
                    strip.showVoiceStatus(
                        getString(R.string.voice_status_connecting), false,
                        { voiceInputManager?.stopVoice() }, { voiceInputManager?.discardVoice() },
                        VoiceVisualizerView.Mode.CONNECTING
                    )
                }
                VoiceInputManager.VoiceState.RECORDING -> {
                    strip.showVoiceStatus(
                        getString(R.string.voice_status_listening), false,
                        { voiceInputManager?.stopVoice() }, { voiceInputManager?.discardVoice() },
                        VoiceVisualizerView.Mode.RECORDING,
                        { voiceInputManager?.currentAudioLevel ?: 0f }
                    )
                }
                VoiceInputManager.VoiceState.PROCESSING_FINAL -> {
                    strip.showVoiceStatus(
                        getString(R.string.voice_status_processing), true,
                        null, { voiceInputManager?.discardVoice() },
                        VoiceVisualizerView.Mode.PROCESSING
                    )
                }
                VoiceInputManager.VoiceState.ERROR -> {} // keep the error strip shown by onError
                VoiceInputManager.VoiceState.IDLE -> strip.hideVoiceStatus()
            }
        }
        
        val kv = keyboardSwitcher.mainKeyboardView
        val kb = kv?.keyboard
        if (kv != null && kb != null) {
            for (key in kb.sortedKeys) {
                if (key.code == KeyCode.VOICE_INPUT) kv.invalidateKey(key)
            }
        }
    }

    private fun updateVoiceKeepScreenOn(state: VoiceInputManager.VoiceState) {
        val isImeWindowVisible = isInputViewShown || window?.window?.decorView?.windowVisibility == View.VISIBLE
        val shouldKeepScreenOn = VoiceInputManager.shouldKeepScreenOnForVoice(
            state = state,
            prefEnabled = prefs().getBoolean(VoiceConstants.PREF_VOICE_KEEP_SCREEN_ON, true),
            isImeWindowVisible = isImeWindowVisible,
            isRecordingKeepAliveActive = voiceInputManager?.isKeepScreenOnLeaseActive != false
        )
        if (lastVoiceKeepScreenOn == shouldKeepScreenOn) return
        lastVoiceKeepScreenOn = shouldKeepScreenOn

        try {
            val win = window?.window
            if (shouldKeepScreenOn) {
                win?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                win?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to update keepScreenOn flags on window", e)
        }
        inputView?.keepScreenOn = shouldKeepScreenOn
    }

    fun requestInsetsUpdate() {
        inputView?.post {
            inputView?.requestLayout()
        }
    }

    fun updateNavigationBarFrameVisibility(isFloating: Boolean) {
        val decor = window?.window?.decorView as? ViewGroup ?: return
        for (i in 0 until decor.childCount) {
            val child = decor.getChildAt(i) ?: continue
            if (child.javaClass.name.contains("NavigationBarFrame") || child.id == android.R.id.navigationBarBackground) {
                child.visibility = if (isFloating) View.GONE else View.VISIBLE
            }
        }
    }

    /**
     * The IME's own NavigationBarFrame sits below the input view and has no background. With edge-to-edge
     * enforced, window.navigationBarColor does not reach it, so the app behind shows through unless we paint it.
     */
    private fun setNavigationBarFrameBackground(color: Int?) {
        val frame = findNavigationBarFrame() ?: return
        if (color == null) frame.background = null else frame.setBackgroundColor(color)
    }

    fun findNavigationBarFrame(): View? {
        fun find(group: ViewGroup): View? {
            for (i in 0 until group.childCount) {
                // the hierarchy can change while the input view is being inflated, so a child may be gone already
                val child = group.getChildAt(i) ?: continue
                if (child.javaClass.name.contains("NavigationBarFrame")) return child
                if (child is ViewGroup && child !is InputView) find(child)?.let { return it }
            }
            return null
        }
        return (window?.window?.decorView as? ViewGroup)?.let { find(it) }
    }

    fun forceInsetsRefresh() {
        // Making a hidden window visible leaves a full screen window the system does not know about (#1006).
        // Not the decor visibility: it is still GONE in onStartInputView when the window is about to show.
        if (!isInputViewShown) return
        val win = window?.window ?: return
        if (win.isRemovedFromWindowManager()) return // changing it would throw (#1127)
        val attrs = win.attributes ?: return
        val origHeight = attrs.height
        val decor = win.decorView
        val px = decor.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        attrs.height = px - 1
        decor.visibility = View.INVISIBLE
        win.attributes = attrs
        decor.post {
            attrs.height = WindowManager.LayoutParams.MATCH_PARENT
            if (!win.isRemovedFromWindowManager()) win.attributes = attrs
            // not if the keyboard was hidden in the meantime
            if (decor.visibility == View.INVISIBLE) decor.visibility = View.VISIBLE
            requestInsetsUpdate()
            if (FloatingKeyboardManager.isFloatingMode(displayContext ?: this)) {
                updateNavigationBarFrameVisibility(true)
            }
        }
    }

    fun onFloatingKeyboardShown() {
        setNavigationBarColor()
        updateNavigationBarFrameVisibility(true)
        workaroundForHuaweiStatusBarIssue()
        requestInsetsUpdate()
        forceInsetsRefresh()
    }

    fun onFloatingKeyboardHidden(showDockedKeyboard: Boolean) {
        setNavigationBarColor()
        updateNavigationBarFrameVisibility(false)
        requestInsetsUpdate()
        window?.window?.decorView?.post {
            if (!FloatingKeyboardManager.isFloatingMode(displayContext ?: this)) {
                setNavigationBarColor()
                updateNavigationBarFrameVisibility(false)
            }
        }
    }

    override fun setCandidatesView(view: View) { /* To ensure that CandidatesView will never be set. */ }

    override fun onStartInput(editorInfo: EditorInfo, restarting: Boolean) {
        handler.onStartInput(editorInfo, restarting)
    }

    override fun onStartInputView(editorInfo: EditorInfo, restarting: Boolean) {
        handler.onStartInputView(editorInfo, restarting)
        statsUtilsManager.onStartInputView()
        val isFloating = FloatingKeyboardManager.isFloatingMode(displayContext ?: this)
        if (isFloating) {
            updateNavigationBarFrameVisibility(true)
            window?.window?.decorView?.post {
                updateNavigationBarFrameVisibility(true)
            }
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        if (finishingInput) {
            RevertedCorrectionHistory.clear()
        }
        isExplicitShowRequested = false
        StatsUtils.onFinishInputView()
        handler.onFinishInputView(finishingInput)
        statsUtilsManager.onFinishInputView()
        gestureConsumer = GestureConsumer.NULL_GESTURE_CONSUMER
        
        if (KeyboardActionListenerImpl.sPersistentTextEditModeActive && !Settings.getInstance().current.mPersistTextEditMode) {
            KeyboardActionListenerImpl.sPersistentTextEditModeActive = false
            keyboardSwitcher.hideTextEditView()
        }
    }

    override fun onFinishInput() {
        isExplicitShowRequested = false
        handler.onFinishInput()
        floatingKeyboardManager?.resetDragAndResizeState()
        if (KeyboardActionListenerImpl.sPersistentTextEditModeActive && !Settings.getInstance().current.mPersistTextEditMode) {
            KeyboardActionListenerImpl.sPersistentTextEditModeActive = false
            keyboardSwitcher.hideTextEditView()
        }
    }

    override fun onCurrentInputMethodSubtypeChanged(subtype: InputMethodSubtype) = changeSubtype(subtype, false)

    // isAutomatic: changed for the text field or app, and not by the user
    private fun changeSubtype(subtype: InputMethodSubtype, isAutomatic: Boolean) {
        if (subtype.hashCode() == 0x7000000f) return
        val oldSubtype = richImm.currentSubtype.rawSubtype
        if (subtype == oldSubtype) return
        
        subtypeState.onSubtypeChanged(isAutomatic)
        StatsUtils.onSubtypeChanged(oldSubtype, subtype)
        richImm.onSubtypeChanged(subtype)
        // The autocorrect default can change even when the locale and script stay the same.
        sSettingsDirty = true
        inputLogic.onSubtypeChanged(SubtypeLocaleUtils.getCombiningRulesExtraValue(subtype), settings.current)
        loadKeyboard()
        // for another language this happens when its dictionaries are loaded
        
        suggestionStripView?.setRtl(richImm.currentSubtype.isRtlSubtype)
        // there is no editor before the first input started
        if (!isAutomatic) currentInputEditorInfo?.packageName?.let { settings.saveSubtypeForApp(richImm.currentSubtype, it) }
        cjkCandidateStripView?.clear()
        cjkCandidateStripView?.visibility = View.GONE
        suggestionStripView?.visibility = View.VISIBLE
        CjkInputManager.getInstance(this).clearComposition(currentInputConnection)
        handler.cancelUpdateSuggestionStrip()
        setNeutralSuggestionStrip()
    }

    @JvmOverloads
    fun switchToSubtype(subtype: InputMethodSubtype?, isAutomatic: Boolean = false) {
        if (subtype == null) return
        changeSubtype(subtype, isAutomatic)
    }

    fun onStartInputInternal(editorInfo: EditorInfo?, restarting: Boolean) {
        super.onStartInput(editorInfo, restarting)
        floatingKeyboardManager?.resetDragAndResizeState()
        inputLogic.connection.onStartInput()
        
        val subtypeForApp = if (editorInfo == null) null else settings.getSubtypeForApp(editorInfo.packageName)
        val hintLocales = EditorInfoCompatUtils.getHintLocales(editorInfo).toMutableList()
        val subtypeForLocales = subtypeState.getSubtypeForLocales(richImm, hintLocales, subtypeForApp)
        
        if (subtypeForLocales != null) {
            handler.postSwitchLanguage(subtypeForLocales)
        }
    }

    fun onStartInputViewInternal(editorInfo: EditorInfo, restarting: Boolean) {
        super.onStartInputView(editorInfo, restarting)
        mShownKeyChoices = null // the strip is set up again below
        if (!restarting) mLastInputFromToolbar = false
        refreshDeviceLocked(this)
        ProofreadHelper.preloadModel(this)

        clipboardHistoryManager.onStartInputView()
        AudioAndHapticFeedbackManager.getInstance().onStartInputView()
        CjkInputManager.getInstance(this).onStartInputView(editorInfo, restarting, currentInputConnection)
        dictionaryFacilitator.onStartInput()
        gestureConsumer = GestureConsumer.NULL_GESTURE_CONSUMER
        richImm.refreshSubtypeCaches()
        
        val prefLang = DeviceProtectedUtils.getSharedPreferences(this).getString(Settings.PREF_APP_LANGUAGE, Defaults.PREF_APP_LANGUAGE) ?: Defaults.PREF_APP_LANGUAGE
        if (prefLang != appliedLanguage) {
            onAppLanguageChanged()
        }

        val switcher = keyboardSwitcher
        switcher.updateKeyboardTheme(displayContext ?: this)
        val mainKeyboardView = switcher.mainKeyboardView
        
        var currentSettingsValues = settings.current
        if (editorInfo == null) {
            if (DebugFlags.DEBUG_ENABLED) {
                Log.w(TAG, "Null EditorInfo in onStartInputViewInternal()")
            }
            return
        }
        if (mainKeyboardView == null) return
        if (!isExplicitShowRequested && isTransientFocusTypeNull(editorInfo)) {
            Log.d(TAG, "onStartInputViewInternal: suppressing implicit transient TYPE_NULL input view for ${editorInfo.packageName ?: "unknown"}")
            return
        }
        
        Log.i(TAG, "${if (restarting) "Res" else "S"}tarting input. Cursor position = ${editorInfo.initialSelStart},${editorInfo.initialSelEnd}")
        if (DebugFlags.DEBUG_ENABLED) EditorInfoCompatUtils.debugLog(editorInfo, TAG)
        
        gestureConsumer = GestureConsumer.newInstance(editorInfo, inputLogic.getPrivateCommandPerformer(), richImm.currentSubtypeLocale, switcher.keyboard)
        
        val accessUtils = AccessibilityUtils.instance
        if (accessUtils.isTouchExplorationEnabled) {
            accessUtils.onStartInputViewInternal(mainKeyboardView, editorInfo, restarting)
        }
        
        val inputTypeChanged = !currentSettingsValues.isSameInputType(editorInfo)
        val inputPackage = editorInfo.packageName ?: ""
        val packageChanged = inputPackage != lastInputPackageName
        lastInputPackageName = inputPackage
        if (packageChanged && UnicodeStyleEngine.isLiveStyleActive()) {
            UnicodeStyleEngine.clearActiveLiveStyle()
            switcher.suggestionStripView?.updateToolbarButtonsActivatedState()
        }
        val isDifferentTextField = !restarting || inputTypeChanged || packageChanged

        val currentEditorKey = EditorKey(
            editorInfo.packageName,
            editorInfo.inputType,
            editorInfo.imeOptions,
            editorInfo.actionId,
            editorInfo.fieldId,
            editorInfo.privateImeOptions
        )
        val keyChanged = lastEditorKey != currentEditorKey
        lastEditorKey = currentEditorKey
        val isPassword = InputTypeUtils.isAnyPasswordInputType(editorInfo.inputType)

        if (keyChanged || isPassword) {
            keyboardSwitcher.hideGifPicker()
            keyboardSwitcher.bumpEditorSession()
        } else if (!restarting) {
            keyboardSwitcher.bumpEditorSession()
        }

        StatsUtils.onStartInputView(editorInfo.inputType, Settings.getValues().mDisplayOrientation, !isDifferentTextField)
        
        floatingKeyboardManager?.forgetDocking() // a landscape floating keyboard is shown again below
        updateFullscreenMode()
        
        // A restarted field can change its learning policy without changing its input type.
        if (isDifferentTextField || editorInfo.imeOptions != lastImeOptions ||
            editorInfo.privateImeOptions != lastPrivateImeOptions || !currentSettingsValues.hasSameOrientation(resources.configuration)) {
            loadSettings()
            currentSettingsValues = settings.current
            suggestionStripView?.updateVoiceKey()
        }
        
        val needToCallLoadKeyboardLater: Boolean
        if (!isImeSuppressedByHardwareKeyboard() || currentSettingsValues.mHasHardwareKeyboard) {
            inputLogic.startInput(richImm.combiningRulesExtraValueOfCurrentSubtype, currentSettingsValues)
            resetDictionaryFacilitatorIfNecessary()
            inputLogic.connection.onEditorReportedSelection(editorInfo.initialSelStart)

            if (!inputLogic.connection.resetCachesUponCursorMoveAndReturnSuccess(editorInfo.initialSelStart, editorInfo.initialSelEnd, false)) {
                handler.postResetCaches(isDifferentTextField, 5)
                needToCallLoadKeyboardLater = true
            } else {
                inputLogic.connection.tryFixIncorrectCursorPosition()
                if (inputLogic.connection.isCursorTouchingWord(currentSettingsValues.mSpacingAndPunctuations, true)) {
                    handler.postResumeSuggestions(true)
                }
                needToCallLoadKeyboardLater = false
            }
        } else {
            needToCallLoadKeyboardLater = false
        }
        switcher.suggestionStripView?.updateClipboardKeysDimmed() // after the selection cache is reset for this field; the clip may also have changed while hidden

        val isNullOrInvalidCursor = editorInfo.inputType == InputType.TYPE_NULL
            || (editorInfo.initialSelStart == -1 && editorInfo.initialSelEnd == -1)
            || isTransientFocusTypeNull(editorInfo)

        if (isDifferentTextField) {
            mainKeyboardView.closing()
            inputLogic.suggest.setAutoCorrectionThreshold(currentSettingsValues.mAutoCorrectionThreshold)
            switcher.clearTransientShiftState()
            switcher.reloadMainKeyboard()
            if (needToCallLoadKeyboardLater) switcher.saveKeyboardState()
        } else if (restarting) {
            switcher.clearTransientShiftState()
            if (currentSettingsValues.mAbcOnReopen) {
                switcher.resetToMainKeyboard()
                val capsFlags = if (isNullOrInvalidCursor) Constants.TextUtils.CAP_MODE_OFF else currentAutoCapsState
                switcher.resetKeyboardStateToAlphabet(capsFlags, currentRecapitalizeState)
                switcher.requestUpdatingShiftState(capsFlags, currentRecapitalizeState)
            } else if (!switcher.isSecondaryViewShowing) {
                if (isNullOrInvalidCursor) {
                    switcher.resetKeyboardStateToAlphabet(Constants.TextUtils.CAP_MODE_OFF, currentRecapitalizeState)
                    switcher.requestUpdatingShiftState(Constants.TextUtils.CAP_MODE_OFF, currentRecapitalizeState)
                } else {
                    switcher.resetKeyboardStateToAlphabet(currentAutoCapsState, currentRecapitalizeState)
                    switcher.requestUpdatingShiftState(currentAutoCapsState, currentRecapitalizeState)
                }
            }
        }
        
        keyboardSwitcher.updateStripVisibility(currentSettingsValues)
        if (currentSettingsValues.mToolbarMode != ToolbarMode.HIDDEN) {
            suggestionStripView?.onStartInputView()
        }

        if (currentSettingsValues.mToolbarMode == ToolbarMode.EXPANDABLE && !currentSettingsValues.mRememberToolbarState) {
            val defaultVisible = currentSettingsValues.mAutoShowToolbar
            suggestionStripView?.let { strip ->
                strip.isToolbarManuallyOpen = defaultVisible
                strip.setToolbarVisibility(defaultVisible, false)
            }
        }

        if (CjkInputManager.getInstance(this).isCjkSubtypeActive(richImm.currentSubtype)) {
            cjkCandidateStripView?.clear()
            cjkCandidateStripView?.visibility = View.GONE
            suggestionStripView?.setSuggestions(SuggestedWords.getEmptyInstance(), richImm.currentSubtype.isRtlSubtype)
        }

        if (!handler.hasPendingResumeSuggestions()) {
            handler.cancelUpdateSuggestionStrip()
            setNeutralSuggestionStrip()
            if (currentSettingsValues.mToolbarMode == ToolbarMode.EXPANDABLE && (currentSettingsValues.mAutoShowToolbar || currentSettingsValues.mAutoShowToolbarNoSuggestions) && suggestionStripView?.isExternalSuggestionVisible != true) {
                // "on open" applies only here: later updates keep it open until auto-hide or the user closes it
                if (currentSettingsValues.mAutoShowToolbar) suggestionStripView?.isToolbarManuallyOpen = true
                suggestionStripView?.setToolbarVisibility(true)
            }
            if (currentSettingsValues.isSuggestionsEnabledPerUserSettings() && shouldRequestInitialPredictions(currentSettingsValues) && suggestionStripView?.isExternalSuggestionVisible != true) {
                handler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_RECORRECTION)
            }
        }
        
        mainKeyboardView.setMainDictionaryAvailability(dictionaryFacilitator.hasAtLeastOneInitializedMainDictionary())
        prepareBuiltInSwipe()
        SwipeDecoder.cancelIdleRelease()
        mainKeyboardView.setKeyPreviewPopupEnabled(currentSettingsValues.mKeyPreviewPopupOn)
        mainKeyboardView.setSlidingKeyInputPreviewEnabled(currentSettingsValues.mSlidingKeyInputPreviewEnabled)
        mainKeyboardView.setGestureHandlingEnabledByUser(
            currentSettingsValues.mGestureInputEnabled,
            currentSettingsValues.mGestureTrailEnabled,
            currentSettingsValues.mGestureFloatingPreviewTextEnabled
        )
        val activeKbView = keyboardSwitcher.activeMainKeyboardView
        if (activeKbView != null && activeKbView !== mainKeyboardView) {
            activeKbView.setMainDictionaryAvailability(dictionaryFacilitator.hasAtLeastOneInitializedMainDictionary())
            activeKbView.setKeyPreviewPopupEnabled(currentSettingsValues.mKeyPreviewPopupOn)
            activeKbView.setSlidingKeyInputPreviewEnabled(currentSettingsValues.mSlidingKeyInputPreviewEnabled)
            activeKbView.setGestureHandlingEnabledByUser(
                currentSettingsValues.mGestureInputEnabled,
                currentSettingsValues.mGestureTrailEnabled,
                currentSettingsValues.mGestureFloatingPreviewTextEnabled
            )
        }
        
        val fkm = floatingKeyboardManager
        if (fkm != null) {
            val isLandscape = (displayContext ?: this).resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            if (currentSettingsValues.mFloatingKeyboardLandscape && isLandscape) {
                val autoLandscape = !fkm.isFloating && !(currentSettingsValues.mRememberFloatingKeyboard && fkm.wasFloatingLastTime())
                fkm.show(isAutoLandscape = autoLandscape || fkm.isAutoLandscapeFloating)
            } else if (fkm.isAutoLandscapeFloating && !isLandscape) {
                fkm.hide(showDockedKeyboard = true)
            } else if (currentSettingsValues.mRememberFloatingKeyboard) {
                if (fkm.isFloating || fkm.wasFloatingLastTime()) {
                    fkm.show()
                }
            } else {
                if (fkm.isFloating) {
                    fkm.show()
                } else if (fkm.wasFloatingLastTime()) {
                    fkm.clearFloatingActiveState()
                }
            }
        }
        
        if (isInputViewShown) setNavigationBarColor()
        if (TRACE) Debug.startMethodTracing("/data/trace/latinime")
    }

    override fun onConfigureWindow(win: Window, isFullscreen: Boolean, isCandidatesOnly: Boolean) {
        super.onConfigureWindow(win, isFullscreen, isCandidatesOnly)
        win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        win.setWindowAnimations(0)
    }

    override fun onWindowShown() {
        super.onWindowShown()
        window?.window?.let { win ->
            win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            win.setWindowAnimations(0)
        }
        clipboardHistoryManager.onPrimaryClipChanged()
        val isFloating = FloatingKeyboardManager.isFloatingMode(displayContext ?: this)
        if (isFloating) {
            updateNavigationBarFrameVisibility(true)
            forceInsetsRefresh()
        }
        if (isInputViewShown) {
            setNavigationBarColor()
            workaroundForHuaweiStatusBarIssue()
        }
        updateVoiceKeepScreenOn(voiceInputManager?.getState() ?: lastVoiceState)
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        Log.i(TAG, "onWindowHidden")
        keyboardSwitcher.onHideWindow()
        if (isShowingOptionDialog()) {
            try {
                optionsDialog?.dismiss()
            } catch (e: Exception) {
                Log.w(TAG, "optionsDialog dismiss threw onWindowHidden", e)
            }
            optionsDialog = null
        }
        voiceInputManager?.cancelVoice()
        updateVoiceKeepScreenOn(VoiceInputManager.VoiceState.IDLE)
        releaseVoicePluginOnIdle(preserveExistingSchedule = true)
        keyboardSwitcher.hideGifPicker()
        keyboardSwitcher.hideOcrPanels()
        clipboardHistoryManager.onWindowHidden()
        dismissPhysicalKeyChoices()
        ProofreadHelper.cancelCurrentJob()
        val fkm = floatingKeyboardManager
        if (fkm != null) {
            if (!settings.current.mRememberFloatingKeyboard && !fkm.wasJustToggledOn()) {
                fkm.clearFloatingActiveState()
            } else {
                fkm.resetDragAndResizeState()
            }
        }
        keyboardSwitcher.mainKeyboardView?.closing()
        if (settings.current.mAbcOnReopen) {
            keyboardSwitcher.resetToMainKeyboard()
        }
        clearNavigationBarColor()
        originalNavBarSaved = false
    }

    fun onFinishInputInternal() {
        super.onFinishInput()
        Log.i(TAG, "onFinishInput")
        floatingKeyboardManager?.resetDragAndResizeState()
        dictionaryFacilitator.onFinishInput()
        keyboardSwitcher.mainKeyboardView?.closing()
        inputLogic.connection.onFinishInput()
    }

    fun onFinishInputViewInternal(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        Log.i(TAG, "onFinishInputView")
        keyboardSwitcher.hideGifPicker()
        if (keyboardSwitcher.isOcrShowing) {
            keyboardSwitcher.hideOcrPanels()
        }
        ProofreadHelper.cancelCurrentJob()
        voiceInputManager?.cancelVoice()
        updateVoiceKeepScreenOn(VoiceInputManager.VoiceState.IDLE)
        releaseVoicePluginOnIdle(preserveExistingSchedule = true)
        SwipeDecoder.releaseWhenIdle()
        clipboardHistoryManager.onFinishInputView()
        AudioAndHapticFeedbackManager.getInstance().onFinishInputView()
        cjkCandidateStripView?.clear()
        cjkCandidateStripView?.visibility = View.GONE
        suggestionStripView?.visibility = View.VISIBLE
        CjkInputManager.getInstance(this).onFinishInputView(finishingInput, currentInputConnection)
        keyboardSwitcher.onFinishHandwritingInput()
        if (settings.current.mAbcOnReopen) {
            keyboardSwitcher.resetToMainKeyboard()
        }
        cleanupInternalStateForFinishInput()
    }

    private fun cleanupInternalStateForFinishInput() {
        handler.cancelUpdateSuggestionStrip()
        inputLogic.finishInput()
        keyboardActionListener.resetMetaState()
    }

    private fun releaseVoicePluginOnIdle(preserveExistingSchedule: Boolean) {
        val vpm = voicePluginManager ?: return
        if (richImm.currentVoiceProvider != VoiceConstants.VOICE_PROVIDER_OFFLINE) {
            vpm.unbind()
            return
        }
        val keepLoadedSec = prefs()
            .getString(VoiceConstants.PREF_VOICE_WHISPER_KEEP_LOADED_SECONDS, "300")
            ?.toLongOrNull() ?: 300L
        val delayMs = if (keepLoadedSec < 0L) -1L else keepLoadedSec * 1000L
        vpm.unbindAfterDelay(delayMs, preserveExistingSchedule = preserveExistingSchedule) {
            val state = voiceInputManager?.getState()
            state == null || state == VoiceInputManager.VoiceState.IDLE || state == VoiceInputManager.VoiceState.ERROR
        }
    }

    protected fun deallocateMemory() {
        keyboardSwitcher.deallocateMemory()
    }

    override fun onUpdateCursorAnchorInfo(cursorAnchorInfo: android.view.inputmethod.CursorAnchorInfo) {
        super.onUpdateCursorAnchorInfo(cursorAnchorInfo)
        // only used by the delete swipe to know where the cursor line is, see KeyboardActionListenerImpl
        inputLogic.connection.lastCursorAnchorInfo = cursorAnchorInfo
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int,
        newSelStart: Int, newSelEnd: Int,
        composingSpanStart: Int, composingSpanEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, composingSpanStart, composingSpanEnd)
        mShownKeyChoices?.let {
            // a slow editor may only now report the way to the cursor after the held key
            val catchingUp = newSelStart == newSelEnd && newSelStart > oldSelStart && newSelStart <= it.cursor
            if (!catchingUp && (newSelStart != it.cursor || newSelEnd != it.cursor)) dismissPhysicalKeyChoices()
        }
        inputLogic.connection.onEditorReportedSelection(newSelStart)
        // after this update has reached the input logic, so Cut and Copy read the new selection
        if ((oldSelStart != oldSelEnd) != (newSelStart != newSelEnd)) mHandler.post { keyboardSwitcher.suggestionStripView?.updateClipboardKeysDimmed() }
        voiceInputManager?.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, composingSpanStart, composingSpanEnd)
        val cjkManager = CjkInputManager.getInstance(this)
        if (cjkManager.isCjkSubtypeActive(richImm.currentSubtype)) {
            cjkManager.onUpdateSelection(
                oldSelStart, oldSelEnd, newSelStart, newSelEnd,
                composingSpanStart, composingSpanEnd, currentInputConnection
            )
            inputLogic.connection.resetCachesUponCursorMoveAndReturnSuccess(newSelStart, newSelEnd, false)
            keyboardSwitcher.requestUpdatingShiftState(currentAutoCapsState, currentRecapitalizeState)
            return
        }
        
        if (DebugFlags.DEBUG_ENABLED) {
            Log.i(TAG, "onUpdateSelection: oss=$oldSelStart, ose=$oldSelEnd, nss=$newSelStart, nse=$newSelEnd, cs=$composingSpanStart, ce=$composingSpanEnd")
        }
        
        val settingsValues = settings.current
        val isViewShown = isInputViewShown || keyboardSwitcher.isShowingStripContainer
        // a physical keyboard also types while nothing is shown
        if ((isViewShown || settingsValues.mHasHardwareKeyboard) &&
            inputLogic.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, composingSpanStart, composingSpanEnd, settingsValues) &&
            isViewShown
        ) {
            val kb = keyboardSwitcher.keyboard
            if (kb != null && kb.mId.isAlphabetShiftedManually &&
                ((oldSelEnd == newSelEnd && oldSelStart != newSelStart) || (oldSelEnd != newSelEnd && oldSelStart == newSelStart))
            ) {
                return
            }
            keyboardSwitcher.requestUpdatingShiftState(currentAutoCapsState, currentRecapitalizeState)
        }
    }

    override fun onExtractedTextClicked() {
        if (settings.current.needsToLookupSuggestions()) return
        super.onExtractedTextClicked()
    }

    override fun onExtractedCursorMovement(dx: Int, dy: Int) {
        if (settings.current.needsToLookupSuggestions()) return
        super.onExtractedCursorMovement(dx, dy)
    }

    override fun hideWindow() {
        Log.i(TAG, "hideWindow")
        if (settings.current.mToolbarMode == ToolbarMode.EXPANDABLE) {
            suggestionStripView?.setToolbarVisibility(false)
        }
        keyboardSwitcher.onHideWindow()
        if (TRACE) Debug.stopMethodTracing()
        if (isShowingOptionDialog()) {
            try {
                optionsDialog?.dismiss()
            } catch (e: Exception) {
                Log.w(TAG, "optionsDialog dismiss threw hideWindow", e)
            }
            optionsDialog = null
        }
        super.hideWindow()
    }

    override fun requestHideSelf(flags: Int) {
        super.requestHideSelf(flags)
        Log.i(TAG, "requestHideSelf: $flags")
    }

    override fun onDisplayCompletions(applicationSpecifiedCompletions: Array<CompletionInfo>?) {
        if (DebugFlags.DEBUG_ENABLED) {
            Log.i(TAG, "Received completions:")
            applicationSpecifiedCompletions?.forEachIndexed { i, info -> Log.i(TAG, "  #$i: $info") }
        }
        
        if (!settings.current.isApplicationSpecifiedCompletionsOn()) return
        handler.cancelUpdateSuggestionStrip()
        
        if (applicationSpecifiedCompletions == null) {
            setNeutralSuggestionStrip()
            return
        }
        
        val applicationSuggestedWords = SuggestedWords.getFromApplicationSpecifiedCompletions(applicationSpecifiedCompletions)
        val suggestedWords = SuggestedWords(
            applicationSuggestedWords, null, null, false, false, false,
            SuggestedWords.INPUT_STYLE_APPLICATION_SPECIFIED, SuggestedWords.NOT_A_SEQUENCE_NUMBER
        )
        setSuggestedWords(suggestedWords)
    }

    private fun addVisibleChildWindowRects(parentView: ViewGroup?, outRegion: Region, windowWidth: Int, windowHeight: Int) {
        if (parentView == null || !parentView.isShown) return
        val count = parentView.childCount
        for (i in 0 until count) {
            val child = parentView.getChildAt(i) ?: continue
            if (child.isShown && child.width > 0 && child.height > 0) {
                child.getLocationInWindow(mTempLocation)
                mTempRect.set(
                    mTempLocation[0],
                    mTempLocation[1],
                    mTempLocation[0] + child.width,
                    mTempLocation[1] + child.height
                )
                if (windowWidth > 0 && windowHeight > 0) {
                    if (!mTempRect.intersect(0, 0, windowWidth, windowHeight)) mTempRect.setEmpty()
                }
                if (!mTempRect.isEmpty) {
                    outRegion.op(mTempRect, Region.Op.UNION)
                }
            }
        }
    }

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        val view = inputView ?: return

        val fkm = floatingKeyboardManager
        val isFloating = FloatingKeyboardManager.isFloatingMode(displayContext ?: this)
        if (fkm != null && isFloating && !isFullscreenMode) {
            updateNavigationBarFrameVisibility(true)
            val decorHeight = window?.window?.decorView?.height?.takeIf { it > 0 }
                ?: (displayContext ?: this).resources.displayMetrics.heightPixels
            val inputHeight = view.height
            val inputWidth = view.width
            val targetHeight = maxOf(decorHeight, inputHeight)
            outInsets.contentTopInsets = targetHeight
            outInsets.visibleTopInsets = targetHeight

            if (fkm.isDragging || fkm.isResizing) {
                outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_FRAME
            } else {
                outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
                outInsets.touchableRegion.setEmpty()
                if (fkm.getFloatingTouchableRect(mFloatingTouchableRect, inputWidth, inputHeight)) {
                    outInsets.touchableRegion.set(mFloatingTouchableRect)

                    if (keyboardSwitcher.isShowingPopupKeysPanel) {
                        addVisibleChildWindowRects(
                            keyboardSwitcher.activeMainKeyboardView?.drawingPreviewPlacerView,
                            outInsets.touchableRegion,
                            inputWidth,
                            inputHeight
                        )
                        addVisibleChildWindowRects(
                            keyboardSwitcher.emojiPalettesView?.getCurrentPageKeyboardView()?.popupKeysPlacerView,
                            outInsets.touchableRegion,
                            inputWidth,
                            inputHeight
                        )
                    }
                } else {
                    outInsets.touchableRegion.setEmpty()
                }
            }
            insetsUpdater?.setInsets(outInsets)
            return
        }
        
        if (keyboardSwitcher.isOcrCameraShowing) {
            val inputWidth = view.width
            val inputHeight = view.height
            if (inputWidth > 0 && inputHeight > 0) {
                val wrapperView = keyboardSwitcher.wrapperView
                var ocrHeight = if (wrapperView != null && (wrapperView.isShown || wrapperView.visibility == View.VISIBLE)) wrapperView.height else 0
                if (ocrHeight <= 0) {
                    ocrHeight = ResourceUtils.getOcrCameraHeight((displayContext ?: this).resources, Settings.getValues())
                }
                val visibleTopY = max(0, inputHeight - ocrHeight)
                outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
                outInsets.touchableRegion.set(0, visibleTopY, inputWidth, inputHeight + EXTENDED_TOUCHABLE_REGION_HEIGHT)
                outInsets.contentTopInsets = visibleTopY
                outInsets.visibleTopInsets = visibleTopY
                insetsUpdater?.setInsets(outInsets)
                return
            }
        }
        
        val visibleKeyboardView = keyboardSwitcher.visibleKeyboardView ?: return
        val inputHeight = view.height
        val frame = view.findViewById<View>(R.id.main_keyboard_frame)
        val visibleTopY = if (frame != null && (frame.isShown || frame.visibility == View.VISIBLE) && frame.height > 0) {
            val frameTop = if (frame.top > 0) frame.top else inputHeight - frame.height
            kotlin.math.max(0, frameTop)
        } else {
            val keyboardHeight = if (visibleKeyboardView.isShown) visibleKeyboardView.height else 0
            val stripHeight = if (keyboardSwitcher.isShowingStripContainer) keyboardSwitcher.stripContainer?.height ?: 0 else 0
            kotlin.math.max(0, inputHeight - keyboardHeight - stripHeight)
        }
        
        suggestionStripView?.setMoreSuggestionsHeight(visibleTopY)
        
        if (visibleKeyboardView.isShown || keyboardSwitcher.isShowingStripContainer) {
            val touchLeft = 0
            val touchTop = if (keyboardSwitcher.isShowingPopupKeysPanel) 0 else visibleTopY
            val touchRight = view.width
            val touchBottom = inputHeight + EXTENDED_TOUCHABLE_REGION_HEIGHT
            outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
            outInsets.touchableRegion.set(touchLeft, touchTop, touchRight, touchBottom)
        }
        
        outInsets.contentTopInsets = visibleTopY
        outInsets.visibleTopInsets = visibleTopY
        insetsUpdater?.setInsets(outInsets)
    }

    fun startShowingInputView(needsToLoadKeyboard: Boolean) {
        isExecutingStartShowingInputView = true
        showWindow(true)
        isExecutingStartShowingInputView = false
        if (needsToLoadKeyboard) loadKeyboard()
    }

    fun stopShowingInputView() {
        showWindow(false)
    }

    private fun isTransientFocusTypeNull(editorInfo: EditorInfo?): Boolean {
        if (editorInfo == null) return false
        if (editorInfo.inputType != InputType.TYPE_NULL) return false
        if (AppQuirksManager.isTypeNullKeyboardAllowed(editorInfo.packageName)) {
            return false
        }
        if (AppQuirksManager.isWebEditor(editorInfo.packageName)) {
            return false
        }
        // In landscape orientation, full-screen games, emulators, and media loaders commonly use TYPE_NULL
        // for custom in-game canvas text fields. Do not suppress in landscape.
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            return false
        }
        // A view with an active InputConnection can receive keystrokes or text commits.
        // If currentInputConnection is null, the view returned null from onCreateInputConnection()
        // (e.g. non-editable focusable Button, Menu, or container).
        if (currentInputConnection == null) {
            return true
        }
        return false
    }

    override fun onShowInputRequested(flags: Int, configChange: Boolean): Boolean {
        val settingsValues = settings.current
        if (settingsValues.mHasHardwareKeyboard && (settingsValues.mShowToolbarOnly || settingsValues.mToolbarMode != ToolbarMode.HIDDEN)) {
            return true
        }
        if (isImeSuppressedByHardwareKeyboard()) return true
        isExplicitShowRequested = true
        val editorInfo = currentInputEditorInfo
        if (isTransientFocusTypeNull(editorInfo)) {
            Log.d(TAG, "onShowInputRequested: ignoring transient TYPE_NULL focus without input connection for ${editorInfo?.packageName}")
            return false
        }
        return super.onShowInputRequested(flags, configChange)
    }

    override fun onEvaluateInputViewShown(): Boolean {
        if (isExecutingStartShowingInputView) return true
        val settingsValues = settings.current
        if (settingsValues.mHasHardwareKeyboard && (settingsValues.mShowToolbarOnly || settingsValues.mToolbarMode != ToolbarMode.HIDDEN)) return true
        return super.onEvaluateInputViewShown()
    }

    override fun onEvaluateFullscreenMode(): Boolean {
        if (FloatingKeyboardManager.isFloatingMode(displayContext ?: this)) return false
        if (isImeSuppressedByHardwareKeyboard() || settings.current.mHasHardwareKeyboard) return false
        val isFullscreenModeAllowed = Settings.readFullscreenModeAllowed(resources)
        if (super.onEvaluateFullscreenMode() && isFullscreenModeAllowed) {
            val ei = currentInputEditorInfo ?: return false
            val noExtractUi = (ei.imeOptions and EditorInfo.IME_FLAG_NO_EXTRACT_UI) != 0
            val noFullscreen = (ei.imeOptions and EditorInfo.IME_FLAG_NO_FULLSCREEN) != 0
            if (noExtractUi || noFullscreen) return false
            
            val kbView = keyboardSwitcher.visibleKeyboardView
            val stripView = suggestionStripView
            if (kbView == null || stripView == null) return false
            
            val usedHeight = kbView.height + stripView.height
            val availableHeight = resources.displayMetrics.heightPixels
            return usedHeight > availableHeight * 0.6
        }
        return false
    }

    override fun updateFullscreenMode() {
        super.updateFullscreenMode()
        if (isFullscreenMode) {
            floatingKeyboardManager?.onStartExtractMode()
        } else {
            floatingKeyboardManager?.onFinishExtractMode()
        }
        updateSoftInputWindowLayoutParameters(inputView)
    }

    override fun onUpdateExtractingVisibility(ei: EditorInfo) {
        super.onUpdateExtractingVisibility(ei)
        if (isExtractViewShown) {
            floatingKeyboardManager?.onStartExtractMode()
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle): InlineSuggestionsRequest? {
        Log.d(TAG, "onCreateInlineSuggestionsRequest called")
        if (Settings.getValues().mSuggestionStripHiddenPerUserSettings) return null
        return InlineAutofillUtils.createInlineSuggestionRequest(displayContext ?: this, keyboardSwitcher.suggestionStripView?.chipHeight())
    }

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean {
        Log.d(TAG, "onInlineSuggestionsResponse called")
        if (Settings.getValues().mSuggestionStripHiddenPerUserSettings) return false
        val inlineSuggestions = response.inlineSuggestions
        if (inlineSuggestions.isEmpty()) return false
        
        val inlineSuggestionView = InlineAutofillUtils.createView(inlineSuggestions, displayContext ?: this)
        handler.cancelResumeSuggestions()
        suggestionStripView?.setToolbarVisibility(false)
        suggestionStripView?.setExternalSuggestionView(inlineSuggestionView, true)
        return true
    }

    val currentAutoCapsState: Int get() = inputLogic.getCurrentAutoCapsState(settings.current)
    val currentRecapitalizeState: RecapitalizeMode? get() = inputLogic.getCurrentRecapitalizeState()

    fun getCoordinatesForCurrentKeyboard(codePoints: IntArray): IntArray {
        val keyboard = keyboardSwitcher.keyboard ?: return CoordinateUtils.newCoordinateArray(codePoints.size, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE)
        return keyboard.getCoordinates(codePoints)
    }

    fun displaySettingsDialog() { launchSettings() }

    fun onOptionDialogDismissed() {
        optionsDialog = null
    }

    fun showInputPickerDialog(): Boolean {
        if (isShowingOptionDialog()) return false
        if (richImm.hasMultipleEnabledIMEsOrSubtypes(true)) {
            val token = keyboardSwitcher.mainKeyboardView?.windowToken
                ?: window?.window?.decorView?.windowToken ?: return false
            val dialog = createInputMethodPickerDialog(this, richImm, token)
            optionsDialog = dialog
            try {
                dialog.show()
                dialog.applyKeyboardStyle()
                return true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to show optionsDialog", e)
                optionsDialog = null
                return false
            }
        }
        return false
    }

    private fun isShowingOptionDialog(): Boolean = optionsDialog?.isShowing == true

    fun switchToNextSubtype() {
        val switchSubtype = settings.current.mLanguageSwitchKeyToOtherSubtypes
        val switchIme = settings.current.mLanguageSwitchKeyToOtherImes
        
        val prefs = DeviceProtectedUtils.getSharedPreferences(this)
        val target = prefs.getString(Settings.PREF_DIRECT_IME_SWITCH_TARGET, Defaults.PREF_DIRECT_IME_SWITCH_TARGET)
        val hasDirectTarget = !target.isNullOrEmpty()
        
        if (switchIme && !switchSubtype) {
            if (hasDirectTarget) { switchToUserIme(); return }
            else if (switchInputMethod()) return
        }
        
        val hasMoreThanOneSubtype = richImm.hasMultipleEnabledSubtypesInThisIme(true)
        if (switchSubtype && !switchIme) {
            if (hasMoreThanOneSubtype) subtypeState.switchSubtype(richImm)
            return
        }
        
        if (hasMoreThanOneSubtype && subtypeState.currentSubtypeHasBeenUsed) {
            subtypeState.switchSubtype(richImm)
            return
        }
        
        if (shouldSwitchToOtherInputMethods()) {
            val nextSubtype = richImm.getNextSubtypeInThisIme(false)
            if (nextSubtype != null) { switchToSubtype(nextSubtype); return }
            else if (hasDirectTarget) { switchToUserIme(); return }
            else if (switchInputMethod()) return
        }
        subtypeState.switchSubtype(richImm)
    }

    fun switchToUserIme() {
        val prefs = DeviceProtectedUtils.getSharedPreferences(this)
        val target = prefs.getString(Settings.PREF_DIRECT_IME_SWITCH_TARGET, Defaults.PREF_DIRECT_IME_SWITCH_TARGET)
        if (target.isNullOrEmpty()) return
        
        val parts = target.split(";")
        if (parts.isEmpty()) return
        val imiId = parts[0]
        if (imiId.isEmpty()) return
        
        var targetImi: android.view.inputmethod.InputMethodInfo? = null
        for (imi in richImm.inputMethodManager.enabledInputMethodList) {
            if (imi.id == imiId) { targetImi = imi; break }
        }
        if (targetImi == null) return
        
        var targetSubtype: android.view.inputmethod.InputMethodSubtype? = null
        if (parts.size > 1 && parts[1].isNotEmpty()) {
            try {
                val subtypeHash = parts[1].toInt()
                for (subtype in richImm.getEnabledInputMethodSubtypes(targetImi, true)) {
                    if (subtype.hashCode() == subtypeHash) { targetSubtype = subtype; break }
                }
            } catch (ignored: NumberFormatException) {}
        }
        
        val thisImi = richImm.inputMethodInfoOfThisIme
        if ((thisImi != null && targetImi.id == thisImi.id) || targetImi.packageName == packageName) {
            if (targetSubtype != null) switchToSubtype(targetSubtype)
        } else if (targetSubtype != null) {
            switchInputMethodAndSubtypeCompat(targetImi, targetSubtype)
        } else {
            switchInputMethodCompat(targetImi.id)
        }
    }

    override fun onCodeInput(codePoint: Int, x: Int, y: Int, isKeyRepeat: Boolean) {
        if (keyboardSwitcher.isGifPickerShowing && keyboardSwitcher.onGifSearchKey(codePoint)) {
            val event = Event.createSoftwareKeypressEvent(codePoint, 0, x, y, isKeyRepeat)
            keyboardSwitcher.onEvent(event, Constants.TextUtils.CAP_MODE_OFF, null)
            val keyboard = keyboardSwitcher.keyboard
            if (codePoint >= 32 && keyboard?.mId?.isAlphabetShiftedManually == true && keyboard.mId.mElementId != KeyboardId.ELEMENT_ALPHABET_SHIFT_LOCKED) {
                keyboardSwitcher.returnToAlphabetKeyboard()
            }
            return
        }
        keyboardActionListener.onCodeInput(codePoint, x, y, isKeyRepeat)
    }

    // the last input was a toolbar key: suggestions for the word its action left the cursor on keep the toolbar open
    private var mLastInputFromToolbar = false

    fun onEvent(event: Event) {
        mLastInputFromToolbar = event.x == Constants.SUGGESTION_STRIP_COORDINATE
        // any further input keeps the typed letter
        if (event.keyCode != KeyCode.SHIFT) dismissPhysicalKeyChoices()
        if (keyboardSwitcher.isGifPickerShowing) {
            if (event.keyCode == KeyCode.SHIFT) {
                return
            }
            val text = event.text
            if (text != null) {
                if (keyboardSwitcher.onGifSearchText(text.toString())) {
                    keyboardSwitcher.onEvent(event, Constants.TextUtils.CAP_MODE_OFF, null)
                    val keyboard = keyboardSwitcher.keyboard
                    if (keyboard?.mId?.isAlphabetShiftedManually == true && keyboard.mId.mElementId != KeyboardId.ELEMENT_ALPHABET_SHIFT_LOCKED) {
                        keyboardSwitcher.returnToAlphabetKeyboard()
                    }
                    return
                }
            } else {
                val code = if (event.keyCode != Event.NOT_A_KEY_CODE) event.keyCode else event.codePoint
                if (keyboardSwitcher.onGifSearchKey(code)) {
                    keyboardSwitcher.onEvent(event, Constants.TextUtils.CAP_MODE_OFF, null)
                    val keyboard = keyboardSwitcher.keyboard
                    if (code >= 32 && keyboard?.mId?.isAlphabetShiftedManually == true && keyboard.mId.mElementId != KeyboardId.ELEMENT_ALPHABET_SHIFT_LOCKED) {
                        keyboardSwitcher.returnToAlphabetKeyboard()
                    }
                    return
                }
            }
        }
        if (event.keyCode == KeyCode.SWITCH_TO_USER_IME) {
            if (isDeviceLocked(this)) return
            switchToUserIme()
            return
        }
        if (event.keyCode == KeyCode.SYSTEM_INPUT_METHOD_PICKER) {
            showInputPickerDialog()
            return
        }
        if (event.keyCode == KeyCode.VOICE_INPUT) {
            when (richImm.currentVoiceProvider) {
                VoiceConstants.VOICE_PROVIDER_OFFLINE, VoiceConstants.VOICE_PROVIDER_ONLINE -> {
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        voiceInputManager?.let { vim ->
                            when (VoiceInputManager.voiceKeyActionFor(vim.getState(), vim.isRecording())) {
                                VoiceInputManager.Companion.VoiceKeyAction.STOP -> vim.stopVoice()
                                VoiceInputManager.Companion.VoiceKeyAction.START -> vim.startVoice()
                                VoiceInputManager.Companion.VoiceKeyAction.IGNORE -> Unit
                            }
                        }
                    } else if (!isDeviceLocked(this)) {
                        // Android hides toasts of a keyboard that may not send notifications
                        launchSettings(SettingsDestination.OfflineVoice)
                    } else {
                        Toast.makeText(this, "Microphone permission required for voice input. Enable in Settings -> Voice Input", Toast.LENGTH_LONG).show()
                    }
                }
                VoiceConstants.VOICE_PROVIDER_THIRD_PARTY -> {
                    richImm.switchToShortcutIme(this)
                }
                VoiceConstants.VOICE_PROVIDER_NONE -> {
                    // Voice input is disabled
                }
            }
            return
        }
        
        val cjkManager = CjkInputManager.getInstance(this)
        if (cjkManager.onEvent(event, currentInputConnection, richImm.currentSubtype, settings.current.mInputAttributes.mIsPasswordField)) {
            keyboardSwitcher.onEvent(event, currentAutoCapsState, currentRecapitalizeState)
            val keyboard = keyboardSwitcher.keyboard
            if (event.codePoint >= 32 && keyboard?.mId?.isAlphabetShiftedManually == true && keyboard.mId.mElementId != KeyboardId.ELEMENT_ALPHABET_SHIFT_LOCKED) {
                keyboardSwitcher.returnToAlphabetKeyboard()
            }
            return
        }
        
        val completeInputTransaction = inputLogic.onCodeInput(settings.current, event, keyboardSwitcher.keyboardShiftMode, handler)
        updateStateAfterInputTransaction(completeInputTransaction)
        keyboardSwitcher.onEvent(event, currentAutoCapsState, currentRecapitalizeState)
    }

    private class ShownKeyChoices(
        val choices: PhysicalKeyChoices, val typed: Int, val cursor: Int, val editorInfo: EditorInfo?
    )

    private var mShownKeyChoices: ShownKeyChoices? = null
    private var mLastKeyChoices: PhysicalKeyChoices? = null // to ignore a pick from a view that is not updated yet
    val isShowingPhysicalKeyChoices: Boolean get() = mShownKeyChoices != null

    /**
     * Shows [choices] for the just typed [typed] of a held physical key in the suggestion strip.
     * @return false if the strip can't be seen, or [typed] is not what is before the cursor
     */
    fun showPhysicalKeyChoices(typed: Int, choices: List<String>): Boolean {
        val strip = suggestionStripView ?: return false
        if (choices.isEmpty() || !hasSuggestionStripView() || !isInputViewShown || !strip.isShown) return false
        if (!inputLogic.canReplaceLastTyped(settings.current, typed)) return false
        // a pending update for the typed letter would replace the choices
        handler.cancelUpdateSuggestionStrip()
        val shown = ShownKeyChoices(PhysicalKeyChoices(choices), typed,
            inputLogic.connection.expectedSelectionStart, currentInputEditorInfo)
        mShownKeyChoices = shown
        mLastKeyChoices = shown.choices
        strip.setSuggestions(shown.choices, richImm.currentSubtype.isRtlSubtype)
        strip.setToolbarVisibility(false)
        return true
    }

    /** Removes the choices of a held physical key, if shown, and goes back to normal suggestions. */
    fun dismissPhysicalKeyChoices() {
        if (mShownKeyChoices == null) return
        mShownKeyChoices = null
        setNeutralSuggestionStrip()
        handler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_TYPING)
    }

    /** @return true if [info] is one of the shown choices of a held physical key, which is then used */
    private fun pickPhysicalKeyChoice(info: SuggestedWordInfo): Boolean {
        val choices = mLastKeyChoices ?: return false
        // identity, because an ordinary suggestion may be equal to a choice
        if ((0 until choices.size()).none { choices.getInfo(it) === info }) return false
        val shown = mShownKeyChoices?.takeIf { it.choices === choices } ?: return true // dismissed, do nothing
        // the choices must not replace a character somewhere else
        if (shown.cursor == inputLogic.connection.expectedSelectionStart && shown.editorInfo === currentInputEditorInfo)
            inputLogic.replaceLastTyped(settings.current, shown.typed, info.mWord)
        dismissPhysicalKeyChoices()
        return true
    }

    fun onTextInput(rawText: String?) {
        if (rawText == null) return
        mLastInputFromToolbar = false
        dismissPhysicalKeyChoices()
        if (keyboardSwitcher.isGifPickerShowing && keyboardSwitcher.onGifSearchText(rawText)) return
        CjkInputManager.getInstance(this).run { if (isComposing) clearComposition(currentInputConnection) }
        val event = Event.createSoftwareTextEvent(rawText, KeyCode.MULTIPLE_CODE_POINTS, null)
        val completeInputTransaction = inputLogic.onTextInput(settings.current, event, keyboardSwitcher.keyboardShiftMode, handler)
        updateStateAfterInputTransaction(completeInputTransaction)
        if (rawText.length <= Constants.EDITOR_CONTENTS_CACHE_SIZE) {
            inputLogic.restartSuggestionsOnWordTouchedByCursor(settings.current)
        } else {
            setNeutralSuggestionStrip()
        }
        keyboardSwitcher.onEvent(event, currentAutoCapsState, currentRecapitalizeState)
    }

    fun acceptsAnyImage(): Boolean {
        val editorInfo = currentInputEditorInfo ?: return false
        val acceptedMimes = androidx.core.view.inputmethod.EditorInfoCompat.getContentMimeTypes(editorInfo)
        return acceptedMimes.any { mime ->
            mime == "*/*" || mime.startsWith("image/", ignoreCase = true)
        }
    }

    fun onImageSelected(imageUri: String) {
        val editorInfo = currentInputEditorInfo ?: return
        if (currentInputConnection == null) return
        try {
            val isContentUri = imageUri.startsWith("content://")
            val resolvedFile = if (isContentUri) {
                null
            } else {
                helium314.keyboard.latin.utils.TextExpanderImageUtils.resolveImageFile(this, imageUri)
            }
            if (!isContentUri && resolvedFile == null) {
                Log.w(TAG, "Text expander image missing: $imageUri")
                Toast.makeText(this, R.string.text_expander_image_missing, Toast.LENGTH_SHORT).show()
                return
            }

            var targetFile = resolvedFile
            var contentUri = if (isContentUri) {
                android.net.Uri.parse(imageUri)
            } else {
                androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", resolvedFile!!)
            }

            var mimeType = contentResolver.getType(contentUri)?.takeIf { it.startsWith("image/") }
                ?: helium314.keyboard.latin.utils.TextExpanderImageUtils.getMimeType(resolvedFile?.name ?: imageUri)

            val acceptedMimes = androidx.core.view.inputmethod.EditorInfoCompat.getContentMimeTypes(editorInfo)
            if (targetFile != null && acceptedMimes.isNotEmpty()
                && acceptedMimes.none { android.content.ClipDescription.compareMimeTypes(mimeType, it) }
            ) {
                // converting a large image takes long enough to freeze typing
                val source = targetFile
                val sourceMime = mimeType
                val sourceUri = contentUri
                ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
                    val converted = runCatching {
                        helium314.keyboard.latin.utils.TextExpanderImageUtils.transcodeForEditorCompat(
                            this, source, sourceMime, acceptedMimes
                        )?.let { androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", it.first) to it.second }
                    }.onFailure { Log.e(TAG, "Failed to convert image", it) }.getOrNull()
                    handler.post {
                        // not if the user moved to another field in the meantime
                        if (currentInputEditorInfo === editorInfo)
                            commitImage(editorInfo, converted?.first ?: sourceUri, converted?.second ?: sourceMime)
                    }
                }
                return
            }

            commitImage(editorInfo, contentUri, mimeType)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to paste image", e)
            Toast.makeText(this, R.string.text_expander_image_missing, Toast.LENGTH_SHORT).show()
        }
    }

    private fun commitImage(editorInfo: EditorInfo, contentUri: android.net.Uri, mimeType: String) {
        val ic = currentInputConnection ?: return
        try {
            val inputContentInfoCompat = InputContentInfoCompat(
                contentUri,
                android.content.ClipDescription("Image", arrayOf(mimeType)),
                null
            )
            var flags = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
                flags = InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION
            } else {
                runCatching {
                    grantUriPermission(editorInfo.packageName, contentUri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            val inserted = try {
                InputConnectionCompat.commitContent(ic, editorInfo, inputContentInfoCompat, flags, null)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to commit content", e); false
            }
            if (!inserted) {
                Toast.makeText(this, R.string.image_pasting_not_supported, Toast.LENGTH_SHORT).show()
                val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = mimeType
                    putExtra(android.content.Intent.EXTRA_STREAM, contentUri)
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val chooser = android.content.Intent.createChooser(shareIntent, null).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { startActivity(chooser) }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to paste image", e)
            Toast.makeText(this, R.string.text_expander_image_missing, Toast.LENGTH_SHORT).show()
        }
    }

    // loading takes seconds, so it starts when the keyboard shows and not at the first swipe
    private fun prepareBuiltInSwipe() {
        if (SwipeDecoder.libraryDecides()) return
        if (!settings.current.mGestureInputEnabled) {
            if (SwipeDecoder.available) SwipeDecoder.release()
            return
        }
        keyboardSwitcher.keyboard?.let { SwipeDecoder.prepare(this, it, dictionaryFacilitator) }
        if (!isInputViewShown) SwipeDecoder.releaseWhenIdle() // loaded while hidden, as after a dictionary update
    }

    // needs no keyboard, so it runs as soon as the service has its dictionaries
    private fun preloadSwipeWords() {
        if (SwipeDecoder.libraryDecides() || !settings.current.mGestureInputEnabled) return
        // the current language first, it is the one waited for
        val locales = listOf(dictionaryFacilitator.mainLocale) + SubtypeSettings.getEnabledSubtypes(true)
            .flatMap { listOf(it.locale()) + getSecondaryLocales(it.extraValue) }
        SwipeDecoder.preload(this, locales.distinct(), settings.current.mSuggestEmojis)
    }

    // a supplied library, or the plugin engine, which takes over from it
    private fun canSwipeHere(): Boolean = SwipeDecoder.libraryDecides()
        || keyboardSwitcher.keyboard?.let { SwipeDecoder.supports(this, it.mId.locale) } == true

    fun onStartBatchInput() {
        mLastInputFromToolbar = false
        dismissPhysicalKeyChoices()
        if (!canSwipeHere()) {
            keyboardSwitcher.showToast(getString(R.string.load_gesture_library), true)
            inputLogic.onCancelBatchInput(handler)
            return
        }
        prepareBuiltInSwipe()
        inputLogic.onStartBatchInput(settings.current, keyboardSwitcher, handler)
        gestureConsumer.onGestureStarted(richImm.currentSubtypeLocale, keyboardSwitcher.keyboard)
    }

    fun onUpdateBatchInput(batchPointers: InputPointers) {
        if (!canSwipeHere()) return
        inputLogic.onUpdateBatchInput(batchPointers)
    }

    fun onEndBatchInput(batchPointers: InputPointers) {
        if (!canSwipeHere()) return
        inputLogic.onEndBatchInput(batchPointers)
        gestureConsumer.onGestureCompleted(batchPointers)
    }

    fun onCancelBatchInput() {
        inputLogic.onCancelBatchInput(handler)
        gestureConsumer.onGestureCanceled()
    }

    fun onTailBatchInputResultShown(suggestedWords: SuggestedWords) {
        gestureConsumer.onImeSuggestionsProcessed(suggestedWords, inputLogic.getComposingStart(), inputLogic.getComposingLength(), dictionaryFacilitator)
    }

    private fun showGesturePreviewAndSetSuggestions(suggestedWords: SuggestedWords, dismissGestureFloatingPreviewText: Boolean) {
        setSuggestions(suggestedWords)
        keyboardSwitcher.activeMainKeyboardView?.showGestureFloatingPreviewText(suggestedWords, dismissGestureFloatingPreviewText)
    }

    private fun hasSuggestionStripView(): Boolean =
        suggestionStripView != null && settings.current.mToolbarMode != ToolbarMode.HIDDEN
            && !CjkInputManager.getInstance(this).isComposing

    private fun setSuggestedWords(suggestedWords: SuggestedWords) {
        // late dictionary results must not replace the choices, dismissing them requests new ones
        if (mShownKeyChoices != null) return
        if (CjkInputManager.getInstance(this).isCjkSubtypeActive(richImm.currentSubtype)) {
            return
        }
        val currentSettingsValues = settings.current
        inputLogic.setSuggestedWords(suggestedWords)
        if (keyboardSwitcher.isGifPickerShowing) return
        if (!hasSuggestionStripView()) return
        if (!onEvaluateInputViewShown() && !currentSettingsValues.mHasHardwareKeyboard) return
        
        val isEmptyApplicationSpecifiedCompletions = currentSettingsValues.isApplicationSpecifiedCompletionsOn() && suggestedWords.isEmpty
        val noSuggestionsFromDictionaries = suggestedWords.isEmpty || suggestedWords.isPunctuationSuggestions || isEmptyApplicationSpecifiedCompletions
        
        if (currentSettingsValues.isSuggestionsEnabledPerUserSettings() ||
            currentSettingsValues.isApplicationSpecifiedCompletionsOn() ||
            noSuggestionsFromDictionaries
        ) {
            suggestionStripView?.setSuggestions(suggestedWords, richImm.currentSubtype.isRtlSubtype)
            if (shouldAutoHideToolbar(currentSettingsValues.mAutoHideToolbar, noSuggestionsFromDictionaries,
                    inputLogic.isComposingWord, suggestedWords.mInputStyle, mLastInputFromToolbar)) {
                suggestionStripView?.foldToolbar(!currentSettingsValues.mAutoShowToolbarNoSuggestions)
            } else if (currentSettingsValues.mAutoShowToolbarNoSuggestions && noSuggestionsFromDictionaries) {
                if (suggestionStripView?.isExternalSuggestionVisible != true) {
                    suggestionStripView?.setToolbarVisibility(true, saveState = false)
                }
            }
        }
    }

    override fun setSuggestions(suggestedWords: SuggestedWords) {
        if (CjkInputManager.getInstance(this).isCjkSubtypeActive(richImm.currentSubtype)) {
            return
        }
        if (tryShowMathSuggestion()) return
        if (suggestedWords.isEmpty) {
            if (keyboardSwitcher.isHandwritingShowing) {
                setSuggestedWords(suggestedWords)
            } else if (suggestedWords.mInputStyle != SuggestedWords.INPUT_STYLE_UPDATE_BATCH) {
                setNeutralSuggestionStrip()
            }
        } else {
            setSuggestedWords(suggestedWords)
        }
        AccessibilityUtils.instance.setAutoCorrection(suggestedWords)
    }

    override fun showSuggestionStrip() {
        suggestionStripView?.setToolbarVisibility(false)
    }

    override fun pickSuggestionManually(suggestionInfo: SuggestedWordInfo?) {
        if (suggestionInfo != null && pickPhysicalKeyChoice(suggestionInfo)) return
        if (suggestionInfo == null) return
        val completeInputTransaction = inputLogic.onPickSuggestionManually(settings.current, suggestionInfo, keyboardSwitcher.keyboardShiftMode, handler)
        updateStateAfterInputTransaction(completeInputTransaction)
        if (keyboardSwitcher.isHandwritingShowing) keyboardSwitcher.clearHandwritingCanvas()
        
        if (suggestionInfo.isEmoji || (suggestionInfo.mSourceDict != null && helium314.keyboard.latin.dictionary.Dictionary.TYPE_EMOJI == suggestionInfo.mSourceDict.mDictType)) {
            keyboardSwitcher.emojiPalettesView?.addRecentKey(suggestionInfo.mWord)
        }
    }

    fun tryShowMathSuggestion(): Boolean {
        val strip = suggestionStripView ?: return false
        val mathView = mathSuggestionManager.getMathSuggestionView(strip)
        if (mathView != null) {
            strip.setExternalSuggestionView(mathView, false)
            return true
        }
        return false
    }

    fun tryShowClipboardSuggestion(): Boolean {
        val strip = suggestionStripView ?: return false
        val clipboardView = clipboardHistoryManager.getClipboardSuggestionView(currentInputEditorInfo, strip)
        if (clipboardView != null) {
            strip.setExternalSuggestionView(clipboardView, false)
            return true
        }
        return false
    }

    fun tryShowExternalSuggestion(): Boolean {
        return tryShowMathSuggestion() || tryShowClipboardSuggestion()
    }

    override val isExternalSuggestionVisible: Boolean
        get() = suggestionStripView?.isExternalSuggestionVisible == true

    override fun setNeutralSuggestionStrip() {
        setNeutralSuggestionStrip(skipExternalSuggestions = false)
    }

    fun setNeutralSuggestionStrip(skipExternalSuggestions: Boolean) {
        if (keyboardSwitcher.isHandwritingShowing) return
        val cjkManager = CjkInputManager.getInstance(this)
        if (cjkManager.isComposing) return
        val currentSettings = settings.current
        if (!skipExternalSuggestions && tryShowExternalSuggestion()) {
            suggestionStripView?.setToolbarVisibility(false)
            return
        }
        if (cjkManager.isCjkSubtypeActive(richImm.currentSubtype)) {
            suggestionStripView?.setSuggestions(SuggestedWords.getEmptyInstance(), richImm.currentSubtype.isRtlSubtype)
            suggestionStripView?.setToolbarVisibility(!currentSettings.mAutoHideToolbar)
            return
        }
        
        val ngramContext = inputLogic.getNgramContextFromNthPreviousWordForSuggestion(currentSettings.mSpacingAndPunctuations, 1)
        val isFirstWord = ngramContext.isBeginningOfSentenceContext
        val predictionEnabled = !isFirstWord && currentSettings.mBigramPredictionEnabled
        
        if (predictionEnabled) {
            inputLogic.getSuggestedWords(SuggestedWords.INPUT_STYLE_PREDICTION, 0, object : Suggest.OnGetSuggestedWordsCallback {
                override fun onGetSuggestedWords(suggestedWords: SuggestedWords?) {
                    if (suggestedWords != null && !suggestedWords.isEmpty) {
                        setSuggestedWords(suggestedWords)
                        suggestionStripView?.let { strip ->
                            if (currentSettings.mInputAttributes.mIsPasswordField && strip.isExternalSuggestionVisible) {
                                strip.setToolbarVisibility(false)
                            } else if (currentSettings.mAutoShowToolbarOnSelect && inputLogic.connection.hasSelection()) {
                                strip.setToolbarVisibility(true)
                            } else {
                                val shouldShow = when {
                                    currentSettings.mToolbarMode == ToolbarMode.TOOLBAR_KEYS -> true
                                    strip.isToolbarManuallyOpen -> true
                                    currentSettings.mAutoShowToolbarNoSuggestions -> true
                                    currentSettings.mAutoHideToolbar -> false
                                    else -> false
                                }
                                strip.setToolbarVisibility(shouldShow)
                            }
                        }
                    } else {
                        setNeutralPunctuationSuggestionStrip(currentSettings)
                    }
                }
            })
        } else {
            setNeutralPunctuationSuggestionStrip(currentSettings)
        }
    }

    private fun setNeutralPunctuationSuggestionStrip(currentSettings: SettingsValues) {
        val neutralSuggestions = if (currentSettings.mSuggestPunctuation) currentSettings.mSpacingAndPunctuations.mSuggestPuncList else SuggestedWords.getEmptyInstance()
        setSuggestedWords(neutralSuggestions)
        suggestionStripView?.let { strip ->
            if (currentSettings.mInputAttributes.mIsPasswordField && strip.isExternalSuggestionVisible) {
                strip.setToolbarVisibility(false)
            } else if (currentSettings.mAutoShowToolbarOnSelect && inputLogic.connection.hasSelection()) {
                strip.setToolbarVisibility(true)
            } else {
                val shouldShow = when {
                    currentSettings.mToolbarMode == ToolbarMode.TOOLBAR_KEYS -> true
                    strip.isToolbarManuallyOpen -> true
                    currentSettings.mAutoShowToolbarNoSuggestions -> true
                    currentSettings.mAutoHideToolbar -> false
                    else -> false
                }
                strip.setToolbarVisibility(shouldShow)
            }
        }
    }

    private fun shouldRequestInitialPredictions(settingsValues: SettingsValues): Boolean {
        if (CjkInputManager.getInstance(this).isCjkSubtypeActive(richImm.currentSubtype)) return false
        if (!dictionaryFacilitator.hasAtLeastOneInitializedMainDictionary()) return false
        if (!settingsValues.needsToLookupSuggestions()) return false
        if (!settingsValues.mBigramPredictionEnabled) return false

        val ngramContext = inputLogic.getNgramContextFromNthPreviousWordForSuggestion(settingsValues.mSpacingAndPunctuations, 1)
        val firstWordContext = ngramContext.isBeginningOfSentenceContext
        return !firstWordContext
    }

    fun showTranslateLanguageSelector() {
        suggestionStripView?.showTranslateLanguageSelector()
    }

    override fun removeSuggestion(word: String?) {
        if (word == null) return
        dictionaryFacilitator.removeWord(word)
        prepareBuiltInSwipe()
        inputLogic.suggest.clearNextWordSuggestionsCache()
        handler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_TYPING)
    }

    fun reloadBlacklist() {
        dictionaryFacilitator.reloadBlacklist()
        inputLogic.suggest.clearNextWordSuggestionsCache()
    }

    fun clearUserHistory() {
        PersonalizationHelper.removeAllUserHistoryDictionaries(this)
        dictionaryFacilitator.clearUserHistoryDictionary(this)
        prepareBuiltInSwipe()
        inputLogic.suggest.clearNextWordSuggestionsCache()
        handler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_TYPING)
    }

    fun getDictionaryFacilitator(): DictionaryFacilitator = dictionaryFacilitator

    override fun removeExternalSuggestions() {
        suggestionStripView?.setExternalSuggestionView(null, false)
        setNeutralSuggestionStrip(skipExternalSuggestions = true)
        handler.postResumeSuggestions(false)
    }

    private fun loadKeyboard() {
        handler.postReopenDictionaries()
        loadSettings()
        if (keyboardSwitcher.mainKeyboardView != null) {
            keyboardSwitcher.reloadMainKeyboard()
            // the settings got the script of the previous layout, as the new one was not built yet (#1110)
            if (keyboardSwitcher.currentKeyboardScript != settings.current.mCurrentKeyboardScript) {
                sSettingsDirty = true
                loadSettings()
            }
        }
    }

    private fun updateStateAfterInputTransaction(inputTransaction: InputTransaction) {
        when (inputTransaction.requiredShiftUpdate) {
            InputTransaction.SHIFT_UPDATE_LATER -> handler.postUpdateShiftState()
            InputTransaction.SHIFT_UPDATE_NOW -> keyboardSwitcher.requestUpdatingShiftState(currentAutoCapsState, currentRecapitalizeState)
            else -> {}
        }
        
        if (inputTransaction.requiresUpdateSuggestions()) {
            val inputStyle = when {
                inputTransaction.event.isSuggestionStripPress -> SuggestedWords.INPUT_STYLE_NONE
                inputTransaction.event.isGesture -> SuggestedWords.INPUT_STYLE_TAIL_BATCH
                else -> SuggestedWords.INPUT_STYLE_TYPING
            }
            handler.postUpdateSuggestionStrip(inputStyle)
        }
        
        if (inputTransaction.didAffectContents()) {
            subtypeState.setCurrentSubtypeHasBeenUsed()
        }
    }

    /** Haptic and audio feedback when holding delete removed a word */
    fun feedbackForDeletedWord() {
        try {
            hapticAndAudioFeedback(KeyCode.DELETE, 0, HapticEvent.KEY_PRESS)
        } catch (e: Exception) {
            Log.w(TAG, "no feedback for deleted word", e)
        }
    }

    fun hapticAndAudioFeedback(code: Int, repeatCount: Int, hapticEvent: HapticEvent) {
        val keyboardView = keyboardSwitcher.mainKeyboardView
        if (keyboardView != null && keyboardView.isInDraggingFinger()) return
        
        // holding delete removes whole words: feedback comes per word, see feedbackForDeletedWord
        if (repeatCount > 0 && code == KeyCode.DELETE && inputLogic.isBackspaceWordModeActive(mSettings.current)) return
        if (repeatCount > 0) {
            when (code) {
                KeyCode.DELETE, KeyCode.ARROW_LEFT, KeyCode.ARROW_UP, KeyCode.WORD_LEFT, KeyCode.PAGE_UP -> if (!inputLogic.connection.canDeleteCharacters()) return
                KeyCode.ARROW_RIGHT, KeyCode.ARROW_DOWN, KeyCode.WORD_RIGHT, KeyCode.PAGE_DOWN -> if (!inputLogic.connection.hasTextAfterCursor()) return
            }
            if (repeatCount % PERIOD_FOR_AUDIO_AND_HAPTIC_FEEDBACK_IN_KEY_REPEAT == 0) return
        }
        
        var keyXRatio = 0.5f
        if (keyboardView != null) {
            val keyboard = keyboardView.keyboard
            if (keyboard != null) {
                val key = keyboard.getKey(code)
                if (key != null && keyboard.mOccupiedWidth > 0) {
                    keyXRatio = (key.x + key.width / 2f) / keyboard.mOccupiedWidth.toFloat()
                    keyXRatio = max(0f, minOf(1f, keyXRatio))
                }
            }
        }
        
        val feedbackManager = AudioAndHapticFeedbackManager.getInstance()
        feedbackManager.performHapticFeedback(keyboardView, hapticEvent)
        feedbackManager.performAudioFeedback(code, hapticEvent, keyXRatio)
    }

    override fun onKeyDown(keyCode: Int, keyEvent: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && isShowingOptionDialog()) {
            optionsDialog?.dismiss()
            optionsDialog = null
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && keyboardSwitcher.isOcrShowing) {
            keyboardSwitcher.hideOcrPanels()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && keyboardSwitcher.isGifPickerShowing) {
            keyboardSwitcher.hideGifPicker()
            return true
        }
        if (keyboardActionListener.onKeyDown(keyCode, keyEvent)) return true
        return super.onKeyDown(keyCode, keyEvent)
    }

    override fun onKeyUp(keyCode: Int, keyEvent: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && isShowingOptionDialog()) {
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && keyboardSwitcher.isOcrShowing) {
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && keyboardSwitcher.isGifPickerShowing) {
            return true
        }
        if (keyboardActionListener.onKeyUp(keyCode, keyEvent)) return true
        return super.onKeyUp(keyCode, keyEvent)
    }

    private val ringerModeChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (AudioManager.RINGER_MODE_CHANGED_ACTION == intent.action) {
                val dnd = try {
                    android.provider.Settings.Global.getInt(context.contentResolver, "zen_mode") != 0
                } catch (e: android.provider.Settings.SettingNotFoundException) {
                    Log.w(TAG, "zen_mode setting not found, assuming disabled"); false
                }
                Log.i(TAG, "ringer mode changed, zen_mode on: $dnd")
                AudioAndHapticFeedbackManager.getInstance().onRingerModeChanged(dnd)
            }
        }
    }

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (Intent.ACTION_SCREEN_OFF == intent.action) {
                voiceInputManager?.cancelVoice()
                updateVoiceKeepScreenOn(VoiceInputManager.VoiceState.IDLE)
                voicePluginManager?.unbind()
            }
        }
    }

    fun launchSettings(screen: String? = null) {
        inputLogic.commitTyped(settings.current, LastComposedWord.NOT_A_SEPARATOR)
        requestHideSelf(0)
        keyboardSwitcher.mainKeyboardView?.closing()
        
        val intent = Intent(this, SettingsActivity2::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("from_ime", true)
            putExtra("screen", screen)
        }
        startActivity(intent)
    }

    fun dumpDictionaryForDebug(dictName: String) {
        if (!dictionaryFacilitator.isActive()) resetDictionaryFacilitatorIfNecessary()
        dictionaryFacilitator.dumpDictionaryForDebug(dictName)
    }

    fun debugDumpStateAndCrashWithException(context: String) {
        val settingsValues = settings.current
        val s = settingsValues.toString() + "\nAttributes : " + settingsValues.mInputAttributes + "\nContext : $context"
        throw RuntimeException(s)
    }

    override fun dump(fd: FileDescriptor, fout: PrintWriter, args: Array<String>) {
        super.dump(fd, fout, args)
        val p = PrintWriterPrinter(fout)
        p.println("LatinIME state :")
        p.println("  VersionCode = ${BuildConfig.VERSION_CODE}")
        p.println("  VersionName = ${BuildConfig.VERSION_NAME}")
        val keyboard = keyboardSwitcher.keyboard
        val keyboardMode = keyboard?.mId?.mMode ?: -1
        p.println("  Keyboard mode = $keyboardMode")
        val settingsValues = settings.current
        p.println(settingsValues.dump())
        p.println(dictionaryFacilitator.dump(this))
    }

    @Suppress("DEPRECATION")
    private fun setNavigationBarColor() {
        val window = window?.window ?: return
        if (window.isRemovedFromWindowManager()) return // changing it would throw (#1127)
        if (!originalNavBarSaved && window.navigationBarColor != Color.TRANSPARENT) {
            originalNavBarColor = window.navigationBarColor
            originalNavBarFlags = window.decorView.systemUiVisibility
            originalNavBarSaved = true
        }
        if (FloatingKeyboardManager.isFloatingMode(displayContext ?: this)) {
            window.navigationBarColor = Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = true
        }
        val settingsValues = settings.current
        if (!settingsValues.mCustomNavBarColor) {
            setNavigationBarFrameBackground(null)
            clearNavigationBarColor()
            return
        }

        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        val color = settingsValues.mColors.get(ColorType.NAVIGATION_BAR)
        window.navigationBarColor = color
        setNavigationBarFrameBackground(color)

        val view = window.decorView
        val controller = WindowCompat.getInsetsController(window, view)
        if (controller != null) {
            controller.isAppearanceLightNavigationBars = isBrightColor(color)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            var flags = view.systemUiVisibility
            flags = if (isBrightColor(color)) flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else flags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
            view.systemUiVisibility = flags
        }
    }

    @Suppress("DEPRECATION")
    private fun clearNavigationBarColor() {
        if (!originalNavBarSaved) return
        val window = window?.window ?: return
        if (window.isRemovedFromWindowManager()) return // changing it would throw (#1127)
        window.navigationBarColor = originalNavBarColor
        
        val view = window.decorView
        val controller = WindowCompat.getInsetsController(window, view)
        if (controller != null) {
            controller.isAppearanceLightNavigationBars = (originalNavBarFlags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) != 0
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            view.systemUiVisibility = originalNavBarFlags
        }
        originalNavBarSaved = false
    }

    private fun workaroundForHuaweiStatusBarIssue() {
        val window = window?.window ?: return
        if (window.isRemovedFromWindowManager()) return // changing it would throw (#1127)
        if (FloatingKeyboardManager.isFloatingMode(displayContext ?: this)) {
            window.statusBarColor = Color.TRANSPARENT
            return
        }
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.S && Build.MANUFACTURER == "HUAWEI") {
            window.statusBarColor = Color.TRANSPARENT
        }
    }

    private fun trimPluginMemory(forceUnbindVoice: Boolean) {
        OfflineAiLoader.onTrimMemory()
        CustomSoundManager.getInstance(this).onTrimMemory()
        helium314.keyboard.latin.utils.TextExpanderImageUtils.clearCache()
        helium314.keyboard.latin.handwriting.HandwritingLoader.release()
        // UI_HIDDEN comes on every app switch: re-initializing the CJK engine there reloads its dictionaries and
        // dropped Japanese state, so only release it on real memory pressure. With a physical keyboard the input
        // view can be hidden while the user is typing, so also keep it while an input session is active.
        if (forceUnbindVoice && !currentInputStarted) helium314.keyboard.latin.cjk.CjkPluginLoader.release()
        if (forceUnbindVoice && !currentInputStarted && SwipeDecoder.available) SwipeDecoder.release()
        helium314.keyboard.latin.ocr.OcrPluginLoader.release()
        helium314.keyboard.latin.translation.TranslationLoader.unloadPlugin()
        helium314.keyboard.latin.gif.GifImageLoader.clearMemory()
        voiceInputManager?.cancelVoice()
        if (forceUnbindVoice) {
            voicePluginManager?.unbind()
        } else {
            releaseVoicePluginOnIdle(preserveExistingSchedule = true)
        }
    }

    @SuppressLint("SwitchIntDef")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND || level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            if (!isInputViewShown && !keyboardSwitcher.isShowingClipboardHistory) {
                keyboardSwitcher.trimMemory()
                deallocateMemory()
            }
            if (!isInputViewShown) {
                trimPluginMemory(forceUnbindVoice = level != ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
            }
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            KeyboardLayoutSet.onSystemLocaleChanged()
            if (!isInputViewShown && !keyboardSwitcher.isShowingClipboardHistory) {
                keyboardSwitcher.trimMemory()
            }
            if (!isInputViewShown) {
                trimPluginMemory(forceUnbindVoice = true)
            }
        }
    }

    class UIHandler(owner: LatinIME) : LeakGuardHandlerWrapper<LatinIME>(owner) {
        val ownerInstance: LatinIME?
            get() = getOwnerInstance()

        private var delayInMillisecondsToUpdateSuggestions = 0
        private var delayInMillisecondsToUpdateShiftState = 0

        fun onCreate() {
            val latinIme = ownerInstance ?: return
            val res = latinIme.resources
            delayInMillisecondsToUpdateSuggestions = res.getInteger(R.integer.config_delay_in_milliseconds_to_update_suggestions)
            delayInMillisecondsToUpdateShiftState = res.getInteger(R.integer.config_delay_in_milliseconds_to_update_shift_state)
        }

        override fun handleMessage(msg: Message) {
            val latinIme = ownerInstance ?: return
            when (msg.what) {
                MSG_UPDATE_SUGGESTION_STRIP -> {
                    cancelUpdateSuggestionStrip()
                    latinIme.inputLogic.performUpdateSuggestionStripSync(latinIme.settings.current, msg.arg1)
                }
                MSG_UPDATE_SHIFT_STATE -> latinIme.keyboardSwitcher.requestUpdatingShiftState(latinIme.currentAutoCapsState, latinIme.currentRecapitalizeState)
                MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS -> {
                    if (msg.arg1 == ARG1_NOT_GESTURE_INPUT) {
                        latinIme.setSuggestions(msg.obj as SuggestedWords)
                    } else {
                        latinIme.showGesturePreviewAndSetSuggestions(msg.obj as SuggestedWords, msg.arg1 == ARG1_DISMISS_GESTURE_FLOATING_PREVIEW_TEXT)
                    }
                }
                MSG_RESUME_SUGGESTIONS -> latinIme.inputLogic.restartSuggestionsOnWordTouchedByCursor(latinIme.settings.current)
                MSG_REOPEN_DICTIONARIES -> {
                    postWaitForDictionaryLoad()
                    latinIme.resetDictionaryFacilitatorIfNecessary()
                }
                MSG_UPDATE_TAIL_BATCH_INPUT_COMPLETED -> {
                    val suggestedWords = msg.obj as SuggestedWords
                    val word = if (suggestedWords.isEmpty) null else suggestedWords.getWord(0)
                    if (!word.isNullOrEmpty()) {
                        if (latinIme.keyboardSwitcher.isGifPickerShowing) {
                            val suffix = if (latinIme.settings.current.mAutospaceAfterGestureTyping) " " else ""
                            latinIme.keyboardSwitcher.onGifSearchText(word + suffix)
                            latinIme.onTailBatchInputResultShown(suggestedWords)
                            return
                        }
                        if (latinIme.keyboardSwitcher.isShowingClipboardHistory) {
                            val clip = latinIme.keyboardSwitcher.clipboardHistoryView
                            if (clip != null && (clip.inEditMode || clip.inSearchMode)) {
                                val suffix = if (latinIme.settings.current.mAutospaceAfterGestureTyping) " " else ""
                                clip.onTextInput(word + suffix)
                                latinIme.onTailBatchInputResultShown(suggestedWords)
                                return
                            }
                        }
                        if (latinIme.keyboardSwitcher.isShowingEmojiPalettes) {
                            val emoji = latinIme.keyboardSwitcher.emojiPalettesView
                            if (emoji != null && emoji.isInSearchMode) {
                                val suffix = if (latinIme.settings.current.mAutospaceAfterGestureTyping) " " else ""
                                emoji.onSearchTextInput(word + suffix)
                                latinIme.onTailBatchInputResultShown(suggestedWords)
                                return
                            }
                        }
                    }
                    latinIme.inputLogic.onUpdateTailBatchInputCompleted(latinIme.settings.current, suggestedWords, latinIme.keyboardSwitcher)
                    latinIme.onTailBatchInputResultShown(suggestedWords)
                }
                MSG_RESET_CACHES -> {
                    if (latinIme.inputLogic.retryResetCachesAndReturnSuccess(msg.arg1 == ARG1_TRUE, msg.arg2, this)) {
                        latinIme.keyboardSwitcher.reloadMainKeyboard()
                    }
                }
                MSG_DEALLOCATE_MEMORY -> {
                    if (!latinIme.isInputViewShown && !latinIme.keyboardSwitcher.isShowingClipboardHistory) {
                        latinIme.deallocateMemory()
                    }
                }
                MSG_SWITCH_LANGUAGE_AUTOMATICALLY -> latinIme.switchToSubtype(msg.obj as InputMethodSubtype, isAutomatic = true)
            }
        }

        fun postUpdateSuggestionStrip(inputStyle: Int) {
            val latinIme = ownerInstance
            if (latinIme != null && latinIme.keyboardSwitcher.isHandwritingShowing) return
            if (latinIme != null && CjkInputManager.getInstance(latinIme).isCjkSubtypeActive(latinIme.richImm.currentSubtype)) return
            sendMessageDelayed(obtainMessage(MSG_UPDATE_SUGGESTION_STRIP, inputStyle, 0), delayInMillisecondsToUpdateSuggestions.toLong())
        }

        fun postReopenDictionaries() { sendMessage(obtainMessage(MSG_REOPEN_DICTIONARIES)) }

        fun postResumeSuggestions(shouldDelay: Boolean) {
            val latinIme = ownerInstance ?: return
            if (latinIme.isCursorGestureActive) return
            if (latinIme.keyboardSwitcher.isHandwritingShowing) return
            if (CjkInputManager.getInstance(latinIme).isCjkSubtypeActive(latinIme.richImm.currentSubtype)) return
            if (!latinIme.settings.current.needsToLookupSuggestions()) return
            removeMessages(MSG_RESUME_SUGGESTIONS)
            if (shouldDelay) sendMessageDelayed(obtainMessage(MSG_RESUME_SUGGESTIONS), delayInMillisecondsToUpdateSuggestions.toLong())
            else sendMessage(obtainMessage(MSG_RESUME_SUGGESTIONS))
        }

        fun postResetCaches(tryResumeSuggestions: Boolean, remainingTries: Int) {
            removeMessages(MSG_RESET_CACHES)
            sendMessage(obtainMessage(MSG_RESET_CACHES, if (tryResumeSuggestions) 1 else 0, remainingTries, null))
        }

        fun postWaitForDictionaryLoad() { sendMessageDelayed(obtainMessage(MSG_WAIT_FOR_DICTIONARY_LOAD), DELAY_WAIT_FOR_DICTIONARY_LOAD_MILLIS) }
        fun cancelWaitForDictionaryLoad() { removeMessages(MSG_WAIT_FOR_DICTIONARY_LOAD) }
        fun hasPendingWaitForDictionaryLoad(): Boolean = hasMessages(MSG_WAIT_FOR_DICTIONARY_LOAD)
        fun cancelUpdateSuggestionStrip() { removeMessages(MSG_UPDATE_SUGGESTION_STRIP) }
        fun cancelResumeSuggestions() { removeMessages(MSG_RESUME_SUGGESTIONS) }
        fun hasPendingUpdateSuggestions(): Boolean = hasMessages(MSG_UPDATE_SUGGESTION_STRIP)
        fun hasPendingResumeSuggestions(): Boolean = hasMessages(MSG_RESUME_SUGGESTIONS)
        fun hasPendingReopenDictionaries(): Boolean = hasMessages(MSG_REOPEN_DICTIONARIES)

        fun postUpdateShiftState() {
            removeMessages(MSG_UPDATE_SHIFT_STATE)
            sendMessageDelayed(obtainMessage(MSG_UPDATE_SHIFT_STATE), delayInMillisecondsToUpdateShiftState.toLong())
        }

        fun postDeallocateMemory() { sendMessageDelayed(obtainMessage(MSG_DEALLOCATE_MEMORY), DELAY_DEALLOCATE_MEMORY_MILLIS) }
        fun cancelDeallocateMemory() { removeMessages(MSG_DEALLOCATE_MEMORY) }
        fun hasPendingDeallocateMemory(): Boolean = hasMessages(MSG_DEALLOCATE_MEMORY)

        fun removeAllMessages() {
            for (i in 0..MSG_LAST) removeMessages(i)
        }

        fun showGesturePreviewAndSetSuggestions(suggestedWords: SuggestedWords, dismissGestureFloatingPreviewText: Boolean) {
            removeMessages(MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS)
            val arg1 = if (dismissGestureFloatingPreviewText) ARG1_DISMISS_GESTURE_FLOATING_PREVIEW_TEXT else ARG1_SHOW_GESTURE_FLOATING_PREVIEW_TEXT
            obtainMessage(MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS, arg1, ARG2_UNUSED, suggestedWords).sendToTarget()
        }

        fun setSuggestions(suggestedWords: SuggestedWords) {
            removeMessages(MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS)
            obtainMessage(MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS, ARG1_NOT_GESTURE_INPUT, ARG2_UNUSED, suggestedWords).sendToTarget()
        }

        fun showTailBatchInputResult(suggestedWords: SuggestedWords) {
            obtainMessage(MSG_UPDATE_TAIL_BATCH_INPUT_COMPLETED, suggestedWords).sendToTarget()
        }

        fun postSwitchLanguage(subtype: InputMethodSubtype) {
            obtainMessage(MSG_SWITCH_LANGUAGE_AUTOMATICALLY, subtype).sendToTarget()
        }

        private var isOrientationChanging = false
        private var pendingSuccessiveImsCallback = false
        private var hasPendingStartInput = false
        private var hasPendingFinishInputView = false
        private var hasPendingFinishInput = false
        private var appliedEditorInfo: EditorInfo? = null

        fun startOrientationChanging() {
            removeMessages(MSG_PENDING_IMS_CALLBACK)
            resetPendingImsCallback()
            isOrientationChanging = true
            val latinIme = ownerInstance
            if (latinIme?.isInputViewShown == true) latinIme.keyboardSwitcher.saveKeyboardState()
        }

        private fun resetPendingImsCallback() {
            hasPendingFinishInputView = false
            hasPendingFinishInput = false
            hasPendingStartInput = false
        }

        private fun executePendingImsCallback(latinIme: LatinIME, editorInfo: EditorInfo?, restarting: Boolean) {
            if (hasPendingFinishInputView) latinIme.onFinishInputViewInternal(hasPendingFinishInput)
            if (hasPendingFinishInput) latinIme.onFinishInputInternal()
            if (hasPendingStartInput) latinIme.onStartInputInternal(editorInfo, restarting)
            resetPendingImsCallback()
        }

        fun onStartInput(editorInfo: EditorInfo, restarting: Boolean) {
            if (hasMessages(MSG_PENDING_IMS_CALLBACK)) {
                hasPendingStartInput = true
            } else {
                if (isOrientationChanging && restarting) {
                    isOrientationChanging = false
                    pendingSuccessiveImsCallback = true
                }
                val latinIme = ownerInstance
                if (latinIme != null) {
                    executePendingImsCallback(latinIme, editorInfo, restarting)
                    latinIme.onStartInputInternal(editorInfo, restarting)
                }
            }
        }

        fun onStartInputView(editorInfo: EditorInfo, restarting: Boolean) {
            if (hasMessages(MSG_PENDING_IMS_CALLBACK) && KeyboardId.equivalentEditorInfoForKeyboard(editorInfo, appliedEditorInfo)) {
                resetPendingImsCallback()
            } else {
                if (pendingSuccessiveImsCallback) {
                    pendingSuccessiveImsCallback = false
                    resetPendingImsCallback()
                    sendMessageDelayed(obtainMessage(MSG_PENDING_IMS_CALLBACK), PENDING_IMS_CALLBACK_DURATION_MILLIS.toLong())
                }
                val latinIme = ownerInstance
                if (latinIme != null) {
                    executePendingImsCallback(latinIme, editorInfo, restarting)
                    latinIme.onStartInputViewInternal(editorInfo, restarting)
                    appliedEditorInfo = editorInfo
                }
                cancelDeallocateMemory()
            }
        }

        fun onFinishInputView(finishingInput: Boolean) {
            if (hasMessages(MSG_PENDING_IMS_CALLBACK)) {
                hasPendingFinishInputView = true
            } else {
                val latinIme = ownerInstance
                if (latinIme != null) {
                    latinIme.onFinishInputViewInternal(finishingInput)
                    appliedEditorInfo = null
                }
                if (!hasPendingDeallocateMemory()) postDeallocateMemory()
            }
        }

        fun onFinishInput() {
            if (hasMessages(MSG_PENDING_IMS_CALLBACK)) {
                hasPendingFinishInput = true
            } else {
                val latinIme = ownerInstance
                if (latinIme != null) {
                    executePendingImsCallback(latinIme, null, false)
                    latinIme.onFinishInputInternal()
                }
            }
        }

        companion object {
            private const val MSG_UPDATE_SHIFT_STATE = 0
            private const val MSG_PENDING_IMS_CALLBACK = 1
            private const val MSG_UPDATE_SUGGESTION_STRIP = 2
            private const val MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS = 3
            private const val MSG_RESUME_SUGGESTIONS = 4
            private const val MSG_REOPEN_DICTIONARIES = 5
            private const val MSG_UPDATE_TAIL_BATCH_INPUT_COMPLETED = 6
            private const val MSG_RESET_CACHES = 7
            private const val MSG_WAIT_FOR_DICTIONARY_LOAD = 8
            private const val MSG_DEALLOCATE_MEMORY = 9
            private const val MSG_SWITCH_LANGUAGE_AUTOMATICALLY = 10
            private const val MSG_LAST = MSG_SWITCH_LANGUAGE_AUTOMATICALLY

            private const val ARG1_NOT_GESTURE_INPUT = 0
            private const val ARG1_DISMISS_GESTURE_FLOATING_PREVIEW_TEXT = 1
            private const val ARG1_SHOW_GESTURE_FLOATING_PREVIEW_TEXT = 2
            private const val ARG2_UNUSED = 0
            private const val ARG1_TRUE = 1
        }
    }

    private val layoutSwitchReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action ?: return
            if (action != ACTION_SWITCH_SUBTYPE && action != ACTION_SWITCH_LAYOUT && action != ACTION_SWITCH_MODE) return
            // any app may send these, so only when switched on (e.g. for Tasker)
            if (!prefs().getBoolean(Settings.PREF_AUTOMATION_BROADCASTS, Defaults.PREF_AUTOMATION_BROADCASTS)) return

            val editorInfo = currentInputEditorInfo
            if (isDeviceLocked(this@LatinIME) || InputTypeUtils.isAnyPasswordInputType(editorInfo?.inputType ?: 0)) return

            val mode = intent.getStringExtra(EXTRA_KEYBOARD_MODE) ?: intent.getStringExtra("keyboard_mode")
            if (mode != null) {
                when (mode.lowercase()) {
                    "alpha", "text", "letters" -> onCodeInput(KeyCode.ALPHA, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                    "symbols", "symbol", "sym" -> onCodeInput(KeyCode.SYMBOL, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                    "numpad", "num", "numbers", "number" -> onCodeInput(KeyCode.NUMPAD, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                    "emoji" -> onCodeInput(KeyCode.EMOJI, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                    "clipboard", "clip" -> onCodeInput(KeyCode.CLIPBOARD, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                    "text_edit", "edit" -> onCodeInput(KeyCode.TOGGLE_TEXT_EDIT_MODE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                    "one_handed", "onehanded" -> keyboardSwitcher.switchOneHandedMode()
                }
            }

            val subtypes = SubtypeSettings.getEnabledSubtypes(true)
            if (subtypes.isEmpty()) return

            val direction = intent.getStringExtra(EXTRA_SUBTYPE_DIRECTION)
            val step = intent.getIntExtra(EXTRA_SUBTYPE_STEP, 0).takeIf { it != 0 }
                ?: intent.getStringExtra(EXTRA_SUBTYPE_STEP)?.toIntOrNull() ?: 0
            val isNext = intent.getBooleanExtra("next", false)
                || intent.getStringExtra("next")?.toBooleanStrictOrNull() == true
                || direction.equals("next", ignoreCase = true)
                || step > 0
            val isPrev = intent.getBooleanExtra("prev", false)
                || intent.getBooleanExtra("previous", false)
                || intent.getStringExtra("prev")?.toBooleanStrictOrNull() == true
                || intent.getStringExtra("previous")?.toBooleanStrictOrNull() == true
                || direction.equals("prev", ignoreCase = true)
                || direction.equals("previous", ignoreCase = true)
                || step < 0

            if (isNext || isPrev) {
                val current = richImm.currentSubtype.rawSubtype
                val currentIndex = subtypes.indexOf(current).let { if (it < 0) 0 else it }
                val delta = if (step != 0) step else (if (isNext) 1 else -1)
                var targetIndex = (currentIndex + delta) % subtypes.size
                if (targetIndex < 0) targetIndex += subtypes.size
                switchToSubtype(subtypes[targetIndex])
                return
            }

            val rawIndex = intent.getIntExtra(EXTRA_SUBTYPE_INDEX, -1).takeIf { it != -1 }
                ?: intent.getStringExtra(EXTRA_SUBTYPE_INDEX)?.toIntOrNull()
                ?: intent.getIntExtra("subtype_index", -1).takeIf { it != -1 }
                ?: intent.getStringExtra("subtype_index")?.toIntOrNull()

            if (rawIndex != null) {
                if (rawIndex in subtypes.indices) {
                    switchToSubtype(subtypes[rawIndex])
                    return
                } else if (rawIndex in 1..subtypes.size) {
                    switchToSubtype(subtypes[rawIndex - 1])
                    return
                }
            }

            val targetLocale = intent.getStringExtra(EXTRA_SUBTYPE_LOCALE) ?: intent.getStringExtra(EXTRA_SUBTYPE_LANGUAGE)
            val targetLayout = intent.getStringExtra(EXTRA_SUBTYPE_LAYOUT)

            if (targetLocale != null || targetLayout != null) {
                val matched = subtypes.firstOrNull { subtype ->
                    val localeMatches = targetLocale == null || run {
                        val subLocale = subtype.locale()
                        subLocale.toLanguageTag().equals(targetLocale, ignoreCase = true)
                            || subLocale.language.equals(targetLocale, ignoreCase = true)
                            || subLocale.toString().equals(targetLocale, ignoreCase = true)
                    }
                    val layoutMatches = targetLayout == null || run {
                        subtype.mainLayoutName()?.equals(targetLayout, ignoreCase = true) == true
                    }
                    localeMatches && layoutMatches
                }
                if (matched != null) {
                    switchToSubtype(matched)
                }
            }
        }
    }

    private class RestartAfterDeviceUnlockReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (Intent.ACTION_USER_UNLOCKED == intent.action) {
                val myPid = Process.myPid()
                Log.i(TAG, "Killing my process: pid=$myPid")
                Process.killProcess(myPid)
            } else {
                Log.e(TAG, "Unexpected intent $intent")
            }
        }
    }

    companion object {
        val TAG = LatinIME::class.java.simpleName
        private const val TRACE = false
        private const val EXTENDED_TOUCHABLE_REGION_HEIGHT = 100
        private const val PERIOD_FOR_AUDIO_AND_HAPTIC_FEEDBACK_IN_KEY_REPEAT = 2
        private const val PENDING_IMS_CALLBACK_DURATION_MILLIS = 800
        val DELAY_WAIT_FOR_DICTIONARY_LOAD_MILLIS = TimeUnit.SECONDS.toMillis(2)
        val DELAY_DEALLOCATE_MEMORY_MILLIS = TimeUnit.SECONDS.toMillis(10)
        private const val SCHEME_PACKAGE = "package"
        
        var sSettingsDirty = true
        
        @Volatile
        private var sInstance: LatinIME? = null

        const val ACTION_SWITCH_SUBTYPE = "helium314.keyboard.ACTION_SWITCH_SUBTYPE"
        const val ACTION_SWITCH_LAYOUT = "helium314.keyboard.ACTION_SWITCH_LAYOUT"
        const val ACTION_SWITCH_MODE = "helium314.keyboard.ACTION_SWITCH_MODE"

        const val EXTRA_SUBTYPE_INDEX = "index"
        const val EXTRA_SUBTYPE_LOCALE = "locale"
        const val EXTRA_SUBTYPE_LANGUAGE = "language"
        const val EXTRA_SUBTYPE_LAYOUT = "layout"
        const val EXTRA_SUBTYPE_DIRECTION = "direction"
        const val EXTRA_SUBTYPE_STEP = "step"
        const val EXTRA_KEYBOARD_MODE = "mode"

        val settings: Settings = Settings.getInstance()

        init {
            JniUtils.loadNativeLibrary()
        }

        fun getInstance(): LatinIME? = sInstance
    }
}

private data class EditorKey(
    val packageName: String?,
    val inputType: Int,
    val imeOptions: Int,
    val actionId: Int,
    val fieldId: Int,
    val privateImeOptions: String?
)

/**
 * Whether "Auto hide toolbar" folds the toolbar for new suggestions: only for suggestions of a word, not
 * for predictions. A finished swipe sets its suggestions before its word is composing, so its input
 * style counts too (#870). After a toolbar key such as Undo the toolbar stays for the next tap (#1349).
 */
@VisibleForTesting
internal fun shouldAutoHideToolbar(autoHideToolbar: Boolean, noSuggestions: Boolean, isComposingWord: Boolean, inputStyle: Int,
                                   afterToolbarKey: Boolean) =
    autoHideToolbar && !noSuggestions && !afterToolbarKey && (isComposingWord || inputStyle == SuggestedWords.INPUT_STYLE_TAIL_BATCH)
