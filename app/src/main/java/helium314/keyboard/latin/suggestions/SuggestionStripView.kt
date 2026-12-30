/*
 * Copyright (C) 2011 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */
package helium314.keyboard.latin.suggestions

import helium314.keyboard.latin.databinding.InlineSuggestionBinding
import helium314.keyboard.latin.utils.applyKeyboardStyle
import helium314.keyboard.latin.utils.keyboardCornerRadiusPx
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import java.util.Locale
import android.content.Context
import android.content.SharedPreferences
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.GestureDetector
import android.view.GestureDetector.SimpleOnGestureListener
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.View.OnLongClickListener
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.view.accessibility.AccessibilityEvent
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.forEach
import androidx.core.view.isVisible
import com.leanbitlab.leantype.voice.VoiceConstants
import helium314.keyboard.compat.isDeviceLocked
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.FloatingKeyboardManager
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.PhysicalKeyChoices
import helium314.keyboard.latin.R
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Colors
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.isEmoji
import helium314.keyboard.latin.common.LocaleUtils.localizedDisplayName
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.settings.DebugSettings
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.addPinnedKey
import helium314.keyboard.latin.utils.createToolbarKey
import helium314.keyboard.latin.utils.setClipboardKeyDimmed
import helium314.keyboard.latin.utils.setToolbarButtonActivatedState
import helium314.keyboard.latin.utils.isRepeatableToolbarKey
import helium314.keyboard.latin.utils.RepeatableKeyTouchListener
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.getCodeForToolbarKey
import helium314.keyboard.latin.utils.getCodeForToolbarKeyLongClick
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.getPinnedToolbarKeys
import helium314.keyboard.latin.utils.InputTypeUtils
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.removeFirst
import helium314.keyboard.latin.utils.removePinnedKey
import helium314.keyboard.latin.utils.setToolbarButtonsActivatedStateOnPrefChange
import helium314.keyboard.latin.utils.isMainDictionaryMissing
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.getPlatformDialogThemeContext
import helium314.keyboard.latin.utils.locale
import helium314.keyboard.settings.SettingsWithoutKey

import kotlin.math.min

private val TOOLBAR_INTERPOLATOR = PathInterpolator(0.1f, 0.9f, 0.2f, 1.0f)

@SuppressLint("InflateParams")
class SuggestionStripView(context: Context, attrs: AttributeSet?, defStyle: Int) :
    RelativeLayout(context, attrs, defStyle), View.OnClickListener, OnLongClickListener, OnSharedPreferenceChangeListener {

    /** Construct a [SuggestionStripView] for showing suggestions to be picked by the user. */
    constructor(context: Context, attrs: AttributeSet?) : this(context, attrs, R.attr.suggestionStripViewStyle)

    interface Listener {
        fun pickSuggestionManually(word: SuggestedWordInfo?)
        fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean)
        fun removeSuggestion(word: String?)
        fun removeExternalSuggestions()
    }

    private val moreSuggestionsContainer: View
    private val wordViews = ArrayList<TextView>()
    private val debugInfoViews = ArrayList<TextView>()
    private val dividerViews = ArrayList<View>()
    private lateinit var layoutHelper: SuggestionStripLayoutHelper
    private val deleteModeRunnables = mutableMapOf<TextView, Runnable>()

    init {
        val inflater = LayoutInflater.from(context)
        inflater.inflate(R.layout.suggestions_strip, this)
        moreSuggestionsContainer = inflater.inflate(R.layout.more_suggestions, null)

        val colors = Settings.getValues().mColors
        colors.setBackground(this, ColorType.STRIP_BACKGROUND)
        val customTypeface = Settings.getInstance().customTypeface
        repeat(SuggestedWords.MAX_SUGGESTIONS) {
            // the strip has no background of its own over an image, an outline keeps the words readable (#1039)
            val outlineColor = OutlinedTextView.outlineColor(colors)
            val word = if (outlineColor != null) OutlinedTextView(context, outlineColor)
                else TextView(context, null, R.attr.suggestionWordStyle)
            // a word may be measured and then not fit, setting its text crashes if it has no params by then
            word.layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT)
            word.contentDescription = resources.getString(R.string.spoken_empty_suggestion)
            word.setOnClickListener(this)
            word.setOnLongClickListener(this)
            if (customTypeface != null)
                word.typeface = customTypeface
            colors.setBackground(word, ColorType.STRIP_BACKGROUND)
            wordViews.add(word)
            val divider = inflater.inflate(R.layout.suggestion_divider, null)
            dividerViews.add(divider)
            val info = TextView(context, null, R.attr.suggestionWordStyle)
            info.setTextColor(colors.get(ColorType.KEY_TEXT))
            info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, DEBUG_INFO_TEXT_SIZE_IN_DIP)
            debugInfoViews.add(info)
        }

        DEBUG_SUGGESTIONS = context.prefs().getBoolean(DebugSettings.PREF_SHOW_SUGGESTION_INFOS, Defaults.PREF_SHOW_SUGGESTION_INFOS)
    }

    // toolbar views, drawables and setup
    private val toolbar: ViewGroup = findViewById(R.id.toolbar)
    private val toolbarContainer: View = findViewById(R.id.toolbar_container)
    private val pinnedKeys: ViewGroup = findViewById(R.id.pinned_keys)
    private val suggestionsStrip: ViewGroup = findViewById(R.id.suggestions_strip)
    private val toolbarExpandKey = findViewById<ImageButton>(R.id.suggestions_strip_toolbar_key)
    private var toolbarRow: LinearLayout? = null
    private var missingDictPromptView: TextView? = null
    private val toolbarArrowIcon = KeyboardIconsSet.instance.getNewDrawable(KeyboardIconsSet.NAME_TOOLBAR_KEY, context)
    private val defaultToolbarBackground: Drawable = toolbarExpandKey.background
    private val enabledToolKeyBackground = GradientDrawable()
    private var direction = 1 // 1 if LTR, -1 if RTL

    // Track whether the user manually toggles the toolbar open/close
    var isToolbarManuallyOpen: Boolean = false

    val isToolbarShowing: Boolean
        get() = toolbarContainer.visibility == VISIBLE

    // Translate language selector
    private var isTranslateLanguageSelectorVisible = false
    private val translateLanguageContainer: View = findViewById(R.id.translate_language_container)
    private val translateLanguageSelector: ViewGroup = findViewById(R.id.translate_language_selector)
    private val translateLanguageCloseButton: ImageButton by lazy {
        findViewById(R.id.translate_language_close_button)
    }

    // Loading animation for proofreading/translation
    private var loadingAnimator: ValueAnimator? = null
    private val loadingBorderDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 8f
        setStroke(4, Color.TRANSPARENT)
        setColor(Color.TRANSPARENT)
    }
    private var isLoadingAnimationActive = false
    /** the toolbar key that started the running AI request, it shows an X */
    private var loadingKey: ToolbarKey? = null
    /** buttons showing the X, with their own icon */
    private val loadingKeyIcons = mutableListOf<Pair<ImageButton, Drawable?>>()

    private val keyDimension: Int
        get() {
            val stripHeight = ResourceUtils.getSuggestionsStripHeight(resources)
            val defaultEdgeWidth = resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_edge_key_width)
            val defaultStripHeight = resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height)
            val ratio = if (defaultStripHeight > 0) defaultEdgeWidth.toFloat() / defaultStripHeight else 0.9f
            val baseDim = (stripHeight * ratio).toInt()
            val isFloating = FloatingKeyboardManager.isFloatingMode(context)
            if (isFloating) {
                // Toolbar keys should fill the strip height proportionally (matching docked ratio ~88%)
                return (stripHeight * 0.88f).toInt()
            }
            return baseDim
        }

    private val toolbarKeyLayoutParams: LinearLayout.LayoutParams
        get() = LinearLayout.LayoutParams(keyDimension, keyDimension).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
        }

    init {
        val settingsValues = Settings.getValues()
        if (settingsValues.mRememberToolbarState) {
            isToolbarManuallyOpen = context.prefs().getBoolean(Settings.PREF_TOOLBAR_EXPANDED, settingsValues.mAutoShowToolbar)
        } else {
            isToolbarManuallyOpen = settingsValues.mAutoShowToolbar
        }
        
        val colors = settingsValues.mColors

        // expand key
        // weird way of setting size (default is config_suggestions_strip_edge_key_width)
        // but better not change it or people will complain
        val toolbarHeight = getEffectiveKeyDimension()
        toolbarExpandKey.minimumWidth = 0
        toolbarExpandKey.minimumHeight = 0
        val expandLp = toolbarExpandKey.layoutParams ?: LinearLayout.LayoutParams(toolbarHeight, toolbarHeight)
        expandLp.height = toolbarHeight
        expandLp.width = toolbarHeight // we want it square
        (expandLp as? LinearLayout.LayoutParams)?.gravity = Gravity.CENTER_VERTICAL
        toolbarExpandKey.layoutParams = expandLp
        toolbarExpandKey.setBackgroundResource(R.drawable.toolbar_key_background)
        val density = resources.displayMetrics.density
        val expandPadding = Math.round(toolbarHeight * 0.16f).coerceIn((2 * density).toInt(), (toolbarHeight / 4))
        toolbarExpandKey.setPadding(expandPadding, expandPadding, expandPadding, expandPadding)
        colors.setColor(toolbarExpandKey, ColorType.TOOL_BAR_EXPAND_KEY)
        colors.setColor(toolbarExpandKey.background, ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND)

        // background indicator for pinned keys
        val color = colors.get(ColorType.TOOL_BAR_KEY_ENABLED_BACKGROUND) or -0x1000000 // ignore alpha (in Java this is more readable 0xFF000000)
        enabledToolKeyBackground.colors = intArrayOf(color, Color.TRANSPARENT)
        enabledToolKeyBackground.gradientType = GradientDrawable.RADIAL_GRADIENT
        enabledToolKeyBackground.gradientRadius = ResourceUtils.getSuggestionsStripHeight(resources) / 2.1f

        val mToolbarMode = settingsValues.mToolbarMode
        if (mToolbarMode == ToolbarMode.TOOLBAR_KEYS) {
            setToolbarVisibility(true, saveState = false)
        } else if (mToolbarMode == ToolbarMode.EXPANDABLE) {
            // Always start with toolbar collapsed (unless auto-show is enabled)
            isToolbarManuallyOpen = settingsValues.mAutoShowToolbar
            setToolbarVisibility(isToolbarManuallyOpen, saveState = false)
        }

        // toolbar keys setup
        rebuildToolbarKeys()

        if (settingsValues.mSplitToolbar) {
            val stripHeight = ResourceUtils.getSuggestionsStripHeight(resources)
            
            val wrapper = findViewById<LinearLayout>(R.id.suggestions_strip_wrapper)
            
            // Set wrapper to vertical
            wrapper.orientation = LinearLayout.VERTICAL
            
            // Create toolbar row for Expand Key, Toolbar, Pinned Keys
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    stripHeight
                )
            }
            toolbarRow = row
            
            // Remove views from wrapper
            wrapper.removeView(toolbarExpandKey)
            wrapper.removeView(toolbarContainer)
            wrapper.removeView(pinnedKeys)
            
            // Set new layout params when adding to toolbarRow
            val expandKeyParams = LinearLayout.LayoutParams(
                toolbarExpandKey.layoutParams.width,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
            toolbarExpandKey.layoutParams = expandKeyParams
            
            val toolbarParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.MATCH_PARENT,
                1f  // weight
            )
            toolbarContainer.layoutParams = toolbarParams
            
            val pinnedParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
            pinnedKeys.layoutParams = pinnedParams
            
            // Add views to toolbar row
            row.addView(toolbarExpandKey)
            row.addView(toolbarContainer)
            row.addView(pinnedKeys)
            
            // Add toolbar row to wrapper at the START (Top) - Toolbar at top, Suggestions at bottom
            wrapper.addView(row, 0)
            
            // Set suggestions strip params - use weight to fill remaining space
            val suggestionsParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            suggestionsStrip.layoutParams = suggestionsParams
            translateLanguageContainer.layoutParams = suggestionsParams
        }

        if (Settings.getValues().mSplitToolbar) {
             // Ensure Expand Key is visible (actually handled in updateKeys now)
        }

        layoutHelper = SuggestionStripLayoutHelper(context, attrs, defStyle, wordViews, dividerViews, debugInfoViews)
        updateKeys()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val stripHeight = ResourceUtils.getSuggestionsStripHeight(resources)
        val settingsValues = Settings.getValues()
        val split = settingsValues.mSplitToolbar
        val isEmojiView = split && (isShowingEmojiSuggestions || helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().isShowingEmojiPalettes)
        val singleRow = isEmojiView || settingsValues.mToolbarMode == ToolbarMode.SUGGESTION_STRIP || settingsValues.mToolbarMode == ToolbarMode.TOOLBAR_KEYS

        val newHeightSpec = if (split && !singleRow) {
            MeasureSpec.makeMeasureSpec(stripHeight * 2, MeasureSpec.EXACTLY)
        } else {
            MeasureSpec.makeMeasureSpec(stripHeight, MeasureSpec.EXACTLY)
        }
        super.onMeasure(widthMeasureSpec, newHeightSpec)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.prefs().registerOnSharedPreferenceChangeListener(this)
        if (Settings.getValues().mSplitToolbar) {
            updateSplitToolbarState()
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (Settings.getValues().mSplitToolbar) {
        }
    }

    private lateinit var listener: Listener
    private var suggestedWords = SuggestedWords.getEmptyInstance()
    private var startIndexOfMoreSuggestions = 0
    internal var isExternalSuggestionVisible = false // Required to disable the more suggestions if other suggestions are visible
    private val moreSuggestionsView = moreSuggestionsContainer.findViewById<MoreSuggestionsView>(R.id.more_suggestions_view).apply {
        val slidingListener = object : SimpleOnGestureListener() {
            override fun onScroll(down: MotionEvent?, me: MotionEvent, deltaX: Float, deltaY: Float): Boolean {
                if (down == null) return false
                val dy = me.y - down.y
                val canShowMore = if (Settings.getValues().mSplitToolbar) suggestionsStrip.visibility == VISIBLE else toolbarContainer.visibility != VISIBLE
                return if (canShowMore && deltaY > 0 && dy < (-10).dpToPx(resources)) showMoreSuggestions()
                else false
            }
        }
        gestureDetector = GestureDetector(context, slidingListener)
    }

    private var swipeStartY = 0f
    private var swipeStartX = 0f
    private var isSwipeTriggered = false

    // public stuff

    val isShowingMoreSuggestionPanel get() = moreSuggestionsView.isShowingInParent

    /** A connection back to the input method. */
    fun setListener(newListener: Listener, inputView: View) {
        listener = newListener
        moreSuggestionsView.listener = newListener
        moreSuggestionsView.mainKeyboardView = inputView.findViewById(R.id.keyboard_view)
    }

    fun setRtl(isRtlLanguage: Boolean) {
        val newLayoutDirection: Int
        if (!Settings.getValues().mVarToolbarDirection)
            newLayoutDirection = LAYOUT_DIRECTION_LOCALE
        else {
            newLayoutDirection = if (isRtlLanguage) LAYOUT_DIRECTION_RTL else LAYOUT_DIRECTION_LTR
            direction = if (isRtlLanguage) -1 else 1
            toolbarExpandKey.scaleX = (if (toolbarContainer.visibility != VISIBLE) 1f else -1f) * direction
        }
        layoutDirection = newLayoutDirection
        suggestionsStrip.layoutDirection = newLayoutDirection
    }

    // Overload for Java compatibility (default saveState = false)
    @JvmOverloads
    fun setToolbarVisibility(toolbarVisible: Boolean, saveState: Boolean = false) {
        // avoid showing toolbar keys when locked
        val locked = isDeviceLocked(context)
        val split = Settings.getValues().mSplitToolbar

        // In split mode, show only full toolbar, hide pinned keys
        if (split) {
            // suggestionsStrip visibility is handled dynamically in updateSplitToolbarState
            val isEmojiView = isShowingEmojiSuggestions || helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().isShowingEmojiPalettes
            val hideToolbarRow = Settings.getValues().mToolbarMode == ToolbarMode.SUGGESTION_STRIP
            toolbarRow?.isVisible = !isEmojiView && !hideToolbarRow
            toolbarContainer.isVisible = !locked && !isEmojiView && !hideToolbarRow
            toolbar.visibility = if (isEmojiView || hideToolbarRow) GONE else VISIBLE
            pinnedKeys.isVisible = false // Hide pinned keys
            toolbarExpandKey.isVisible = false // Hide expand key
            updateSplitToolbarState()
        } else {
            val mode = Settings.getValues().mToolbarMode
            val isPassword = Settings.getValues().mInputAttributes.mIsPasswordField
            // the voice status must stay visible even when the toolbar was opened manually (typing a recognized piece updates the strip)
            val suppressToolbarForAutofill = isExternalSuggestionVisible && (isPassword || !isToolbarManuallyOpen || isVoiceActive)
            val forceToolbar = mode == ToolbarMode.TOOLBAR_KEYS && !suppressToolbarForAutofill
            val effectiveToolbarVisible = !suppressToolbarForAutofill && (forceToolbar || toolbarVisible)
            val showPinned = !locked && !effectiveToolbarVisible && mode != ToolbarMode.SUGGESTION_STRIP && !isVoiceActive
            val duration = Settings.getAnimationDuration(60)
            val prevToolbarVisible = toolbarContainer.isVisible
            val nextToolbarVisible = !locked && effectiveToolbarVisible
            val prevSuggestionsVisible = suggestionsStrip.isVisible
            val nextSuggestionsVisible = locked || !effectiveToolbarVisible
            val prevPinnedVisible = pinnedKeys.isVisible

            if (nextToolbarVisible) {
                toolbarContainer.isVisible = true
                if (duration > 0L && isAttachedToWindow && !prevToolbarVisible) {
                    toolbarContainer.alpha = 0.5f
                    toolbarContainer.translationX = 4f * resources.displayMetrics.density * direction
                    toolbarContainer.animate()?.cancel()
                    toolbarContainer.animate()
                        ?.alpha(1f)
                        ?.translationX(0f)
                        ?.setDuration(duration)
                        ?.setInterpolator(TOOLBAR_INTERPOLATOR)
                        ?.start()
                } else {
                    toolbarContainer.animate()?.cancel()
                    toolbarContainer.alpha = 1f
                    toolbarContainer.translationX = 0f
                }
            } else {
                toolbarContainer.animate()?.cancel()
                toolbarContainer.isVisible = false
            }

            if (nextSuggestionsVisible) {
                suggestionsStrip.isVisible = true
                if (duration > 0L && isAttachedToWindow && !prevSuggestionsVisible) {
                    suggestionsStrip.alpha = 0.5f
                    suggestionsStrip.animate()?.cancel()
                    suggestionsStrip.animate()
                        ?.alpha(1f)
                        ?.setDuration(duration)
                        ?.setInterpolator(TOOLBAR_INTERPOLATOR)
                        ?.start()
                } else {
                    suggestionsStrip.animate()?.cancel()
                    suggestionsStrip.alpha = 1f
                }
            } else {
                suggestionsStrip.animate()?.cancel()
                suggestionsStrip.isVisible = false
            }

            if (showPinned) {
                pinnedKeys.isVisible = true
                if (duration > 0L && isAttachedToWindow && !prevPinnedVisible) {
                    pinnedKeys.alpha = 0.5f
                    pinnedKeys.animate()?.cancel()
                    pinnedKeys.animate()
                        ?.alpha(1f)
                        ?.setDuration(duration)
                        ?.setInterpolator(TOOLBAR_INTERPOLATOR)
                        ?.start()
                } else {
                    pinnedKeys.animate()?.cancel()
                    pinnedKeys.alpha = 1f
                }
            } else {
                pinnedKeys.animate()?.cancel()
                pinnedKeys.isVisible = false
            }
        }

        if (DEBUG_SUGGESTIONS) {
            for (view in debugInfoViews) {
                view.visibility = suggestionsStrip.visibility
            }
        }

        val targetScaleX = (if (toolbarVisible && !locked) -1f else 1f) * direction
        val duration = Settings.getAnimationDuration(60)
        if (duration > 0L && isAttachedToWindow && toolbarExpandKey.scaleX != targetScaleX) {
            toolbarExpandKey.animate()?.cancel()
            toolbarExpandKey.animate()
                ?.scaleX(targetScaleX)
                ?.setDuration(duration)
                ?.setInterpolator(TOOLBAR_INTERPOLATOR)
                ?.start()
        } else {
            toolbarExpandKey.animate()?.cancel()
            toolbarExpandKey.scaleX = targetScaleX
        }

        if (toolbarContainer.width == 0 || !toolbarContainer.isLaidOut) {
            toolbarContainer.post { applyToolbarKeyLayoutParams(toolbarContainer.isVisible) }
        } else {
            applyToolbarKeyLayoutParams(toolbarContainer.isVisible)
            post { applyToolbarKeyLayoutParams(toolbarContainer.isVisible) }
        }

        if (saveState && Settings.getValues().mRememberToolbarState) {
            context.prefs().edit().putBoolean(Settings.PREF_TOOLBAR_EXPANDED, toolbarVisible).apply()
        }
    }

    /** Collapse the toolbar and show suggestions instead. Called from LatinIME.onStartInputView() or for auto-hide. */
    fun foldToolbar(saveState: Boolean = false) {
        isToolbarManuallyOpen = false
        setToolbarVisibility(false, saveState = saveState)
    }

    /** Refresh toolbar and suggestions visibility and keys when starting input view. */
    fun onStartInputView() {
        val settingsValues = Settings.getValues()
        if (!isVoiceActive) isExternalSuggestionVisible = false // the ones of the previous text field
        rebuildToolbarKeys()
        updateKeys()
        // the scroll offset is toolbar state too: without "remember toolbar state" it starts at the first key
        if (!settingsValues.mRememberToolbarState) toolbarContainer.scrollTo(0, 0)
        val split = settingsValues.mSplitToolbar
        if (split) {
            updateSplitToolbarState()
        } else {
            val shouldShow = when (settingsValues.mToolbarMode) {
                ToolbarMode.TOOLBAR_KEYS -> true
                ToolbarMode.SUGGESTION_STRIP -> false
                ToolbarMode.HIDDEN -> false
                ToolbarMode.EXPANDABLE -> {
                    if (settingsValues.mRememberToolbarState) {
                        isToolbarManuallyOpen
                    } else {
                        settingsValues.mAutoShowToolbar
                    }
                }
            }
            setToolbarVisibility(shouldShow, saveState = false)
        }
        requestLayout()
        invalidate()
    }

    fun setSuggestions(suggestions: SuggestedWords, isRtlLanguage: Boolean) {
        // typing dismisses a voice error, so it can't keep blocking suggestions
        if (isVoiceError && !suggestions.isEmpty && suggestions.mInputStyle == SuggestedWords.INPUT_STYLE_TYPING) voiceErrorDismiss?.run() // also frees the recording kept for a retry
        if (isVoiceActive) return

        if (isShowingEmojiSuggestions && !helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().isShowingEmojiPalettes) {
            isShowingEmojiSuggestions = false
        }
        if (isShowingEmojiSuggestions) return
        if (isExternalSuggestionVisible && (suggestions.isEmpty || suggestions.isPunctuationSuggestions || suggestions.isPrediction || suggestions.mInputStyle == SuggestedWords.INPUT_STYLE_RECORRECTION || suggestions.mInputStyle == SuggestedWords.INPUT_STYLE_NONE)) {
            // Keep external suggestion (clipboard/screenshot/calculator) if new suggestions are empty, punctuation, or passive predictions/recorrections
            return
        }
        clear()
        isExternalSuggestionVisible = false
        setRtl(isRtlLanguage)

        val settingsValues = Settings.getValues()
        val currentLocale = KeyboardSwitcher.getInstance().keyboard?.mId?.mSubtype?.locale
            ?: RichInputMethodManager.getInstance().currentSubtypeLocale
        // a secondary language with a dictionary still gives useful words (and auto-corrects), so they stay visible
        val isMissingDict = settingsValues.mShowDownloadButtonInToolbar && suggestions !is PhysicalKeyChoices && !hasOffersWithoutDictionary(suggestions)
                && (settingsValues.mSecondaryLocales + currentLocale).all { isMainDictionaryMissing(context, it) }
        val promptView = if (isMissingDict) getMissingDictPromptView(currentLocale) else null
        // the few learned words or emojis found without a dictionary would only squeeze the prompt
        suggestedWords = if (isMissingDict) SuggestedWords.getEmptyInstance() else suggestions

        layoutHelper.chipHeight = SuggestionChip.height(getEffectiveKeyDimension(), resources)
        startIndexOfMoreSuggestions = layoutHelper.layoutAndReturnStartIndexOfMoreSuggestions(
            context, suggestedWords, suggestionsStrip, this, promptView
        )
        updateKeys()
        // Update toolbar visibility state
        if (settingsValues.mToolbarMode == ToolbarMode.EXPANDABLE && !settingsValues.mSplitToolbar) {
            val hasNoSuggestions = (suggestions.isEmpty || suggestions.isPunctuationSuggestions) && !isMissingDict
            val shouldShow = when {
                isToolbarManuallyOpen -> true
                settingsValues.mAutoShowToolbarNoSuggestions && hasNoSuggestions -> true
                settingsValues.mAutoHideToolbar && !hasNoSuggestions -> false
                else -> false
            }
            setToolbarVisibility(shouldShow, saveState = false)
        }
        updateSplitToolbarState()
    }

    // text expander offers, and the alternatives of handwriting (all of them are typed words) need no dictionary
    private fun hasOffersWithoutDictionary(suggestions: SuggestedWords) = (1 until suggestions.size()).any {
        val info = suggestions.getInfo(it)
        info.isKindOf(SuggestedWordInfo.KIND_TYPED) || info.isKindOf(SuggestedWordInfo.KIND_SHORTCUT) && info.mDisplayLabel != null
    }

    fun pickSuggestionByVisualPosition(positionInStrip: Int): Boolean {
        disarmDeleteMode()
        if (suggestedWords.isEmpty || suggestedWords.isPunctuationSuggestions) return false

        val wordView = wordViews.getOrNull(positionInStrip) ?: return false
        if (!wordView.isEnabled) return false

        val tag = wordView.tag as? Int ?: return false
        if (tag >= suggestedWords.size()) return false

        listener.pickSuggestionManually(suggestedWords.getInfo(tag))
        return true
    }

    fun setExternalSuggestionView(view: View?, addCloseButton: Boolean) {
        if (view == null) {
            clear()
            isExternalSuggestionVisible = false
            updateSplitToolbarState()
            setToolbarVisibility(isToolbarManuallyOpen)
            return
        }
        if (isVoiceActive) return
        if (isShowingEmojiSuggestions && !helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().isShowingEmojiPalettes) {
            isShowingEmojiSuggestions = false
        }
        if (isShowingEmojiSuggestions) return
        // the view is set again with every key, fading in each time would flicker
        val isReplacing = isExternalSuggestionVisible
        clear()
        isExternalSuggestionVisible = true
        SuggestionChip.apply(view, getEffectiveKeyDimension())

        val targetView = if (addCloseButton) {
            // autofill: one pill around the password manager's suggestions and the close button, like the clipboard suggestion
            val chip = InlineSuggestionBinding.inflate(LayoutInflater.from(context), suggestionsStrip, false)
            chip.root.removeView(chip.inlineSuggestionText)
            chip.root.addView(view, 0, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, 1f))
            val icons = KeyboardSwitcher.getInstance().keyboard?.mIconsSet
            chip.inlineSuggestionClose.setImageDrawable(icons?.getIconDrawable(ToolbarKey.CLOSE_HISTORY.name.lowercase()))
            chip.inlineSuggestionClose.setOnClickListener { listener.removeExternalSuggestions() }
            SuggestionChip.apply(chip.root, getEffectiveKeyDimension())
            suggestionsStrip.addView(chip.root)
            chip.root
        } else {
            suggestionsStrip.addView(view)
            view
        }
        setToolbarVisibility(false)

        val duration = Settings.getAnimationDuration(100)
        if (duration > 0L && !isReplacing && suggestionsStrip.isAttachedToWindow) {
            targetView.alpha = 0.3f
            targetView.scaleX = 0.94f
            targetView.scaleY = 0.94f
            targetView.animate()?.cancel()
            targetView.animate()
                ?.alpha(1f)
                ?.scaleX(1f)
                ?.scaleY(1f)
                ?.setDuration(duration)
                ?.setInterpolator(TOOLBAR_INTERPOLATOR)
                ?.start()
        }

        if (Settings.getValues().mAutoHideToolbar) setToolbarVisibility(false, saveState = false)
        updateSplitToolbarState()
    }

    fun setMoreSuggestionsHeight(remainingHeight: Int) {
        layoutHelper.setMoreSuggestionsHeight(remainingHeight)
    }

    fun dismissMoreSuggestionsPanel() {
        moreSuggestionsView.dismissPopupKeysPanel()
    }

    /**
     * Shows pulse border loading animation on the whole toolbar.
     * Used during proofreading/translation API calls.
     */
    fun showLoadingAnimation(activeKey: ToolbarKey = ToolbarKey.PROOFREAD) {
        if (isLoadingAnimationActive) return
        if (!isAttachedToWindow || visibility != View.VISIBLE || windowVisibility != View.VISIBLE) return
        isLoadingAnimationActive = true
        
        // Set loading border on the whole toolbar view
        this.foreground = loadingBorderDrawable

        // the key that started the request shows an X: tapping it again cancels
        loadingKey = activeKey
        for (container in listOf(toolbar, pinnedKeys)) {
            val button = container.findViewWithTag<ImageButton>(activeKey) ?: continue
            val closeIcon = KeyboardIconsSet.instance.getNewDrawable(ToolbarKey.CLOSE_HISTORY.name.lowercase(java.util.Locale.US), context)
                ?: continue
            loadingKeyIcons.add(button to button.drawable)
            button.setImageDrawable(closeIcon)
            Settings.getValues().mColors.setColor(button, ColorType.TOOL_BAR_KEY)
        }
        
        // Get accent color from theme (GESTURE_TRAIL is the accent color)
        val accentColor = Settings.getValues().mColors.get(ColorType.GESTURE_TRAIL) 
        
        // Create pulse animation
        loadingAnimator = ValueAnimator.ofFloat(0.25f, 1f).apply {
            duration = 800
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { animator ->
                val alpha = (animator.animatedValue as Float * 255).toInt()
                val animatedColor = (alpha shl 24) or (accentColor and 0x00FFFFFF)
                loadingBorderDrawable.setStroke(4, animatedColor)
            }
            start()
        }
    }

    /**
     * Hides the pulse border loading animation.
     */
    fun hideLoadingAnimation() {
        if (!isLoadingAnimationActive) return
        isLoadingAnimationActive = false
        
        loadingAnimator?.cancel()
        loadingAnimator = null
        loadingBorderDrawable.setStroke(4, Color.TRANSPARENT)
        this.foreground = null

        // restore the icon of the key that showed the X; buttons are looked up again, as the toolbar
        // may have been rebuilt meanwhile (then the new buttons already have their own icon)
        val key = loadingKey
        loadingKey = null
        if (key != null) {
            for (container in listOf(toolbar, pinnedKeys)) {
                val button = container.findViewWithTag<ImageButton>(key) ?: continue
                val icon = loadingKeyIcons.firstOrNull { it.first === button } ?: continue
                button.setImageDrawable(icon.second)
                Settings.getValues().mColors.setColor(button, ColorType.TOOL_BAR_KEY)
            }
        }
        loadingKeyIcons.clear()
    }

    private var isVoiceActive = false
    private var isVoiceError = false
    private var voiceErrorDismiss: Runnable? = null
    private var voiceVisualizerView: VoiceVisualizerView? = null

    @JvmOverloads
    fun showVoiceStatus(
        statusText: String,
        isProcessing: Boolean,
        onStop: Runnable? = null,
        onCancel: Runnable? = null,
        mode: VoiceVisualizerView.Mode = if (isProcessing) VoiceVisualizerView.Mode.PROCESSING else VoiceVisualizerView.Mode.RECORDING,
        audioLevelProvider: (() -> Float)? = null
    ) {
        clear()
        isExternalSuggestionVisible = true
        isVoiceActive = true
        isVoiceError = false

        val colors = Settings.getValues().mColors
        val accentColor = colors.get(ColorType.GESTURE_TRAIL)
        val textColor = colors.get(ColorType.KEY_TEXT)
        val actionColor = if (accentColor != 0) accentColor else textColor

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            setPadding(12.dpToPx(resources), 0, 4.dpToPx(resources), 0)
        }

        // Animated Audio Waveform Visualizer occupying the full free space
        val visualizer = VoiceVisualizerView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = 4.dpToPx(resources)
                marginEnd = 6.dpToPx(resources)
            }
            contentDescription = statusText
            setColor(actionColor)
            this.audioLevelProvider = audioLevelProvider
            setMode(mode)
        }
        voiceVisualizerView = visualizer
        container.addView(visualizer)

        // Done / Stop Button (Checkmark)
        if (!isProcessing && onStop != null) {
            val doneButton = ImageButton(context, null, R.attr.suggestionWordStyle).apply {
                val doneIcon = KeyboardIconsSet.instance.getNewDrawable(KeyboardIconsSet.NAME_DONE_KEY, context)
                    ?: ContextCompat.getDrawable(context, R.drawable.sym_keyboard_done_lxx)?.mutate()
                setImageDrawable(doneIcon)
                setBackgroundResource(R.drawable.toolbar_key_background)
                background?.let { colors.setColor(it, ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND) }
                colors.setColor(this, ColorType.TOOL_BAR_KEY)
                scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                val pad = 9.dpToPx(resources)
                setPadding(pad, pad, pad, pad)
                layoutParams = LinearLayout.LayoutParams(40.dpToPx(resources), LayoutParams.MATCH_PARENT)
                contentDescription = context.getString(R.string.voice_action_done)
                setOnClickListener {
                    AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this@SuggestionStripView, HapticEvent.KEY_PRESS)
                    onStop.run()
                }
            }
            container.addView(doneButton)
        }

        // Close / Cancel Button (X)
        if (onCancel != null) {
            val closeButton = ImageButton(context, null, R.attr.suggestionWordStyle).apply {
                val closeIcon = KeyboardIconsSet.instance.getNewDrawable(ToolbarKey.CLOSE_HISTORY.name.lowercase(Locale.US), context)
                    ?: ContextCompat.getDrawable(context, R.drawable.ic_close)?.mutate()
                setImageDrawable(closeIcon)
                setBackgroundResource(R.drawable.toolbar_key_background)
                background?.let { colors.setColor(it, ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND) }
                colors.setColor(this, ColorType.TOOL_BAR_KEY)
                scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                val pad = 9.dpToPx(resources)
                setPadding(pad, pad, pad, pad)
                layoutParams = LinearLayout.LayoutParams(40.dpToPx(resources), LayoutParams.MATCH_PARENT)
                contentDescription = context.getString(android.R.string.cancel)
                setOnClickListener {
                    AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this@SuggestionStripView, HapticEvent.KEY_PRESS)
                    onCancel.run()
                }
            }
            container.addView(closeButton)
        }

        suggestionsStrip.addView(container)
        pinnedKeys.isVisible = false
        suggestionsStrip.isVisible = true
        toolbarContainer.isVisible = false
        updateSplitToolbarState()
    }

    fun showVoiceErrorWithRetry(
        message: String,
        onRetry: Runnable?,
        onDismiss: Runnable
    ) {
        clear()
        isExternalSuggestionVisible = true
        isVoiceActive = true
        isVoiceError = true
        voiceErrorDismiss = onDismiss

        val colors = Settings.getValues().mColors
        val textColor = colors.get(ColorType.KEY_TEXT)
        val accentColor = colors.get(ColorType.GESTURE_TRAIL)

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            setPadding(8.dpToPx(resources), 0, 4.dpToPx(resources), 0)
        }

        // Error message text
        val textView = TextView(context).apply {
            text = message
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = 8.dpToPx(resources)
                marginEnd = 8.dpToPx(resources)
            }
        }
        container.addView(textView)

        // Retry Button
        if (onRetry != null) {
            val retryButton = TextView(context).apply {
                text = context.getString(R.string.voice_retry_button)
                setTextColor(if (accentColor != 0) accentColor else textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                val padH = 12.dpToPx(resources)
                val padV = 6.dpToPx(resources)
                setPadding(padH, padV, padH, padV)
                val bg = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = keyboardCornerRadiusPx(resources)
                    setColor(colors.get(ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND))
                }
                background = bg
                isClickable = true
                setOnClickListener {
                    AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this@SuggestionStripView, HapticEvent.KEY_PRESS)
                    onRetry.run()
                }
            }
            container.addView(retryButton)
        }

        // Close / Dismiss Button
        val closeButton = ImageButton(context, null, R.attr.suggestionWordStyle).apply {
            val closeIcon = ContextCompat.getDrawable(context, R.drawable.ic_close)?.mutate()
            setImageDrawable(closeIcon)
            setBackgroundResource(R.drawable.toolbar_key_background)
            background?.let { colors.setColor(it, ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND) }
            colors.setColor(this, ColorType.TOOL_BAR_KEY)
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            val pad = 9.dpToPx(resources)
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(40.dpToPx(resources), LayoutParams.MATCH_PARENT)
            contentDescription = context.getString(android.R.string.cancel)
            setOnClickListener {
                AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this@SuggestionStripView, HapticEvent.KEY_PRESS)
                onDismiss.run()
            }
        }
        container.addView(closeButton)

        suggestionsStrip.addView(container)
        pinnedKeys.isVisible = false
        suggestionsStrip.isVisible = true
        toolbarContainer.isVisible = false
        updateSplitToolbarState()
    }

    fun hideVoiceStatus() {
        if (!isVoiceActive) return
        isVoiceActive = false
        isVoiceError = false
        isExternalSuggestionVisible = false
        voiceVisualizerView?.setMode(VoiceVisualizerView.Mode.IDLE)
        voiceVisualizerView = null
        clear()
        setToolbarVisibility(isToolbarManuallyOpen, saveState = false)
        updateSplitToolbarState()
    }

    // overrides: necessarily public, but not used from outside

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        setToolbarButtonsActivatedStateOnPrefChange(pinnedKeys, key)
        setToolbarButtonsActivatedStateOnPrefChange(toolbar, key)
        if (key == VoiceConstants.PREF_VOICE_OFFLINE_ENABLED || key == VoiceConstants.PREF_VOICE_ONLINE_ENABLED || key == VoiceConstants.PREF_VOICE_PROVIDER) {
            updateVoiceKey()
        }
        if (key == Settings.PREF_PINNED_TOOLBAR_KEYS 
            || key == Settings.PREF_TOOLBAR_KEYS 
            || key == Settings.PREF_QUICK_PIN_TOOLBAR_KEYS 
            || key == Settings.PREF_AUTO_HIDE_PINNED_KEYS
            || key == Settings.PREF_FADE_UNAVAILABLE_TOOLBAR_KEYS
            || key == Settings.PREF_AUTO_SPAN_TOOLBAR_KEYS
            || key == Settings.PREF_TOOLBAR_KEYS_ALIGNMENT
            || key == Settings.PREF_CLIPBOARD_KEYS_ALIGNMENT
            || key == Settings.PREF_SPLIT_TOOLBAR
            || key == Settings.PREF_SUGGESTIONS_COUNT_IN_STRIP
            || key == Settings.PREF_SHOW_DOWNLOAD_BUTTON_IN_TOOLBAR
            || key == Settings.PREF_CUSTOM_ICON_NAMES
            || key == Settings.PREF_ICON_STYLE
            || key == Settings.PREF_CLEAR_CLIPBOARD_ICON
            || key == Settings.PREF_APP_LANGUAGE
            || key == "pref_custom_ai_show_tags_on_toolbar"
            || key?.startsWith("pref_custom_ai_tag_") == true
            || key?.startsWith("pref_dict_download_link_") == true) {
            missingDictPromptView = null
            KeyboardIconsSet.instance.loadIcons(context)
            rebuildToolbarKeys()
            // Update visibility with auto-hide logic
            setToolbarVisibility(isToolbarManuallyOpen, false)
            updateKeys()
        }
    }

    fun onAppLanguageChanged() {
        missingDictPromptView = null
        KeyboardIconsSet.instance.loadIcons(context)
        rebuildToolbarKeys()
        updateKeys()
        updateSplitToolbarState()
    }

    override fun onVisibilityChanged(view: View, visibility: Int) {
        super.onVisibilityChanged(view, visibility)
        // workaround for a bug with inline suggestions views that just keep showing up otherwise, https://github.com/Helium314/HeliBoard/pull/386
        if (view === this) {
            if (visibility == View.VISIBLE) {
                setToolbarVisibility(isToolbarManuallyOpen, saveState = false)
            } else {
                suggestionsStrip.visibility = visibility
                hideLoadingAnimation()
            }
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != View.VISIBLE) {
            hideLoadingAnimation()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        hideLoadingAnimation()
        context.prefs().unregisterOnSharedPreferenceChangeListener(this)
        dismissMoreSuggestionsPanel()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if ((w != oldw || h != oldh) && w > 0) {
            post {
                if (FloatingKeyboardManager.isFloatingMode(context)) {
                    onFloatingKeyboardScaleChanged()
                } else {
                    applyToolbarKeyLayoutParams(toolbarContainer.isVisible)
                }
            }
        }
    }

    override fun dispatchPopulateAccessibilityEvent(event: AccessibilityEvent): Boolean {
        // Don't populate accessibility event with suggested words and voice key.
        return true
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            // also while the suggestion popup is open, or a later move is measured from an older touch (#1276)
            swipeStartY = ev.rawY
            swipeStartX = ev.rawX
            isSwipeTriggered = false
        }
        if (isSwipeTriggered) {
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                isSwipeTriggered = false
            }
            return true
        }
        if (isShowingMoreSuggestionPanel) {
            return super.dispatchTouchEvent(ev)
        }
        val swipeUpAction = Settings.getValues().mToolbarSwipeUp
        val swipeDownAction = Settings.getValues().mToolbarSwipeDown
        if (swipeUpAction != KeyboardActionListener.SWIPE_NO_ACTION || swipeDownAction != KeyboardActionListener.SWIPE_NO_ACTION) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    if (!isSwipeTriggered) {
                        val dy = ev.rawY - swipeStartY
                        val dx = Math.abs(ev.rawX - swipeStartX)
                        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
                        // twice the spacebar step: one slider serves both, and a toolbar swipe is a longer flick than a cursor step (#1184)
                        val verticalThreshold = Settings.getValues().mVerticalSwipeThreshold.dpToPx(resources) * 2
                        val minDistance = Math.max(touchSlop * 2, verticalThreshold)

                        // distance only: a quick tap slides a little and must not count as a swipe (#1184)
                        val isDragDown = dy > minDistance && dy > dx * 1.2f
                        val isDragUp = -dy > minDistance && -dy > dx * 1.2f

                        if (swipeDownAction != KeyboardActionListener.SWIPE_NO_ACTION && isDragDown) {
                            isSwipeTriggered = true
                            val cancelEvent = MotionEvent.obtain(ev).apply {
                                action = MotionEvent.ACTION_CANCEL
                            }
                            super.dispatchTouchEvent(cancelEvent)
                            cancelEvent.recycle()
                            executeToolbarSwipeAction(swipeDownAction, isUp = false)
                            return true
                        } else if (swipeUpAction != KeyboardActionListener.SWIPE_NO_ACTION && isDragUp) {
                            isSwipeTriggered = true
                            val cancelEvent = MotionEvent.obtain(ev).apply {
                                action = MotionEvent.ACTION_CANCEL
                            }
                            super.dispatchTouchEvent(cancelEvent)
                            cancelEvent.recycle()
                            executeToolbarSwipeAction(swipeUpAction, isUp = true)
                            return true
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (isSwipeTriggered) {
                        isSwipeTriggered = false
                        return true
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun executeToolbarSwipeAction(action: Int, isUp: Boolean) {
        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
        when (action) {
            KeyboardActionListener.SWIPE_HIDE_KEYBOARD -> {
                listener.onCodeInput(KeyCode.IME_HIDE_UI, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false)
            }
            KeyboardActionListener.SWIPE_SWITCH_LANGUAGE -> {
                listener.onCodeInput(KeyCode.LANGUAGE_SWITCH, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false)
            }
            KeyboardActionListener.SWIPE_TOGGLE_NUMPAD -> {
                listener.onCodeInput(KeyCode.NUMPAD, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false)
            }
            KeyboardActionListener.SWIPE_TOUCHPAD_MODE -> {
                listener.onCodeInput(KeyCode.TOGGLE_TOUCHPAD_MODE, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false)
            }
            KeyboardActionListener.SWIPE_MOVE_CURSOR -> {
                val code = if (isUp) KeyCode.ARROW_UP else KeyCode.ARROW_DOWN
                listener.onCodeInput(code, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false)
            }
            KeyboardActionListener.SWIPE_MORE_SUGGESTIONS -> {
                showMoreSuggestions(modal = true)
            }
        }
    }

    override fun onInterceptTouchEvent(motionEvent: MotionEvent): Boolean {
        // Disable More Suggestions if external suggestions are visible
        if (isExternalSuggestionVisible) {
            return false
        }

        // In split mode, don't intercept touches on the top row (toolbar row)
        // to prevent accidentally cancelling long presses on toolbar buttons.
        if (Settings.getValues().mSplitToolbar) {
            val stripHeight = ResourceUtils.getSuggestionsStripHeight(resources)
            if (motionEvent.y < stripHeight) {
                return false
            }
        }

        // Detecting sliding up finger to show MoreSuggestionsView.
        return moreSuggestionsView.shouldInterceptTouchEvent(motionEvent)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(motionEvent: MotionEvent): Boolean {
        if (isShowingMoreSuggestionPanel && moreSuggestionsView.isInModalMode) {
            if (motionEvent.actionMasked == MotionEvent.ACTION_DOWN) {
                dismissMoreSuggestionsPanel()
                return true
            }
        }
        moreSuggestionsView.touchEvent(motionEvent)
        return true
    }

    override fun onClick(view: View) {
        if (isShowingMoreSuggestionPanel) {
            dismissMoreSuggestionsPanel()
        }
        disarmDeleteMode()
        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
        val tag = view.tag
        if (tag is ToolbarKey) {
            val code = getCodeForToolbarKey(tag)
            if (code != KeyCode.UNSPECIFIED) {
                Log.d(TAG, "click toolbar key $tag")
                listener.onCodeInput(code, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false)
                if (tag === ToolbarKey.INCOGNITO) updateKeys() // update expand key icon
                if (tag === ToolbarKey.SELECT_MODE) updateToolbarButtonsActivatedState()
                return
            }
        }
        if (view === toolbarExpandKey) {
            val willBeVisible = toolbarContainer.visibility != VISIBLE
            isToolbarManuallyOpen = willBeVisible
            setToolbarVisibility(willBeVisible, saveState = true)
        }

        // tag for word views is set in SuggestionStripLayoutHelper (setupWordViewsTextAndColor, layoutPunctuationSuggestions)
        if (tag is Int) {
            if (tag >= suggestedWords.size()) {
                return
            }
            val wordInfo = suggestedWords.getInfo(tag)
            listener.pickSuggestionManually(wordInfo)
        }
    }

    override fun onLongClick(view: View): Boolean {
        AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
        if (view.tag is ToolbarKey) {
            onLongClickToolbarKey(view)
            return true
        }
        return if (view is TextView && wordViews.contains(view)) {
            onLongClickSuggestion(view)
        } else {
            showMoreSuggestions()
        }
    }

    // actually private stuff

    private fun onLongClickToolbarKey(view: View) {
        val tag = view.tag as? ToolbarKey ?: return

        val longClickCode = getCodeForToolbarKeyLongClick(tag)
        if (longClickCode != KeyCode.UNSPECIFIED) {
            // Always perform long-press shortcut if one exists
            listener.onCodeInput(longClickCode, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false)
        } else if (Settings.getValues().mQuickPinToolbarKeys && !Settings.getValues().mSplitToolbar) {
            // If no shortcut exists, and quick pin is enabled, perform pinning/unpinning
            if (view.parent === toolbar) {
                addPinnedKey(context.prefs(), tag)
            } else if (view.parent === pinnedKeys) {
                removePinnedKey(context.prefs(), tag)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility") // no need for View#performClick, we only return false mostly anyway
    private fun onLongClickSuggestion(wordView: TextView): Boolean {
        // Cancel any pending restore for this recycled view
        deleteModeRunnables.remove(wordView)?.let(wordView::removeCallbacks)

        var showIcon = true
        if (wordView.tag is Int) {
            val index = wordView.tag as Int
            if (index < suggestedWords.size() && suggestedWords.getInfo(index).mSourceDict == Dictionary.DICTIONARY_USER_TYPED)
                showIcon = false
        }

        if (showIcon) {
            val icon = KeyboardIconsSet.instance.getNewDrawable(KeyboardIconsSet.NAME_BIN, context)
            if (icon == null) return true

            Settings.getValues().mColors.setColor(icon, ColorType.REMOVE_SUGGESTION_ICON)
            wordView.setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null)
            wordView.ellipsize = TextUtils.TruncateAt.END

            val savedTag = wordView.tag
            val restoreRunnable = Runnable {
                wordView.setCompoundDrawablesWithIntrinsicBounds(null, null, null, null)
                wordView.setOnTouchListener(null)
                wordView.tag = savedTag
                wordView.setOnClickListener(this)
                deleteModeRunnables.remove(wordView)
            }

            deleteModeRunnables[wordView] = restoreRunnable
            wordView.setOnClickListener { removeSuggestion(wordView) }
            wordView.postDelayed(restoreRunnable, 3000)
        }

        if (DebugFlags.DEBUG_ENABLED && (isShowingMoreSuggestionPanel || !showMoreSuggestions())) {
            showSourceDict(wordView)
            return true
        }
        return showMoreSuggestions()
    }

    private fun showMoreSuggestions(modal: Boolean = false): Boolean {
        if (suggestedWords.size() <= startIndexOfMoreSuggestions) {
            return false
        }
        if (!moreSuggestionsView.show(
                suggestedWords, startIndexOfMoreSuggestions, moreSuggestionsContainer, layoutHelper, this, modal
        ))
            return false
        for (i in 0..<startIndexOfMoreSuggestions) {
            wordViews[i].isPressed = false
        }
        return true
    }

    private fun showSourceDict(wordView: TextView) {
        val word = wordView.text.toString()
        val index = wordView.tag as? Int ?: return
        if (index >= suggestedWords.size()) return
        val info = suggestedWords.getInfo(index)
        if (info.word != word) return

        val text = info.mSourceDict.mDictType + ":" + info.mSourceDict.mLocale
        if (isShowingMoreSuggestionPanel) {
            moreSuggestionsView.dismissPopupKeysPanel()
        }
        KeyboardSwitcher.getInstance().showToast(text, true)
    }

    private fun removeSuggestion(wordView: TextView) {
        // the shown text can be shortened, have a number hint or be empty for an image
        val index = wordView.tag as? Int ?: return
        if (index !in 0..<suggestedWords.size()) return
        val word = suggestedWords.getInfo(index).word
        if (word.isEmpty()) return
        listener.removeSuggestion(word)
        moreSuggestionsView.dismissPopupKeysPanel()
        KeyboardSwitcher.getInstance().showToast(context.getString(R.string.suggestion_word_removed, word), true)
        // show suggestions, but without the removed word
        val suggestedWordInfos = ArrayList<SuggestedWordInfo>()
        for (i in 0..<suggestedWords.size()) {
            val info = suggestedWords.getInfo(i)
            if (!info.word.equals(word, ignoreCase = true)) suggestedWordInfos.add(info)
        }
        suggestedWords.mRawSuggestions?.removeAll { it.word.equals(word, ignoreCase = true) }

        val newSuggestedWords = SuggestedWords(
            suggestedWordInfos, suggestedWords.mRawSuggestions, suggestedWords.typedWordInfo, suggestedWords.mTypedWordValid,
            suggestedWords.mWillAutoCorrect, suggestedWords.mIsObsoleteSuggestions, suggestedWords.mInputStyle, suggestedWords.mSequenceNumber
        )
        setSuggestions(newSuggestedWords, direction != 1)
        suggestionsStrip.isVisible = true

        // Show the toolbar if no suggestions are left and the auto-show setting is enabled
        if (this.suggestedWords.isEmpty && Settings.getValues().mAutoShowToolbarNoSuggestions) {
            setToolbarVisibility(true, saveState = false)
        }
    }

    fun disarmDeleteMode() {
        for (word in wordViews) {
            deleteModeRunnables.remove(word)?.let(word::removeCallbacks)
            word.setCompoundDrawablesWithIntrinsicBounds(null, null, null, null)
            word.setOnTouchListener(null)
            word.setOnClickListener(this)
        }
        deleteModeRunnables.clear()
    }

    private fun clear() {
        if (isTranslateLanguageSelectorVisible) hideTranslateLanguageSelector()
        suggestionsStrip.removeAllViews()
        if (DEBUG_SUGGESTIONS) removeAllDebugInfoViews()
        if (!toolbarContainer.isVisible)
            suggestionsStrip.isVisible = true
        dismissMoreSuggestionsPanel()

        disarmDeleteMode()

        updateSplitToolbarState()
    }

    private fun removeAllDebugInfoViews() {
        for (debugInfoView in debugInfoViews) {
            val parent = debugInfoView.parent
            if (parent is ViewGroup) {
                parent.removeView(debugInfoView)
            }
        }
    }

    fun updateVoiceKey() {
        val show = Settings.getValues().mShowsVoiceInputKey
        toolbar.findViewWithTag<View>(ToolbarKey.VOICE)?.isVisible = show
        pinnedKeys.findViewWithTag<View>(ToolbarKey.VOICE)?.isVisible = show
    }

    private fun getLanguageHistory(prefs: SharedPreferences) = helium314.keyboard.latin.utils.TranslationUtils.getLanguageHistory(prefs)

    private fun saveLanguageHistory(prefs: SharedPreferences, name: String, code: String) = helium314.keyboard.latin.utils.TranslationUtils.saveLanguageHistory(prefs, name, code)

    private fun isSameLanguage(p1: Pair<String, String>, p2: Pair<String, String>) = helium314.keyboard.latin.utils.TranslationUtils.isSameLanguage(p1, p2)

    private fun showDialogForIme(builder: android.app.AlertDialog.Builder) {
        val dialog = builder.create()
        val window = dialog.window
        if (window != null) {
            val lp = window.attributes
            lp.token = windowToken
            lp.type = android.view.WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG
            window.attributes = lp
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        }
        dialog.show()
        dialog.applyKeyboardStyle()
    }

    fun showTranslateLanguageSelector() {
        // Hide other views
        suggestionsStrip.isVisible = false
        if (!Settings.getValues().mSplitToolbar) {
            toolbarContainer.isVisible = false
            pinnedKeys.isVisible = false
            toolbarExpandKey.isVisible = false
        }

        // Populate language buttons
        val languageList = findViewById<LinearLayout>(R.id.translate_language_list)
        languageList.removeAllViews()

        val languageNames = resources.getStringArray(R.array.translate_language_names)
        val languageCodes = resources.getStringArray(R.array.translate_language_codes)
        val prefs = context.prefs()

        val defaultList = languageNames.zip(languageCodes).toMutableList()
        val rawCode = prefs.getString(SettingsWithoutKey.GEMINI_TARGET_LANGUAGE, "en") ?: "en"
        val currentLanguageCode = if (rawCode.equals("English", ignoreCase = true)) "en" else rawCode
        val currentLanguageName = prefs.getString(Settings.PREF_OFFLINE_TRANSLATE_TARGET_LANGUAGE, currentLanguageCode) ?: currentLanguageCode
        
        val history = getLanguageHistory(prefs).toMutableList()
        if (currentLanguageCode.isNotEmpty() && currentLanguageCode != "custom" && !currentLanguageCode.equals("keyboard", ignoreCase = true)) {
            val currentPair = currentLanguageName to currentLanguageCode
            if (history.none { isSameLanguage(it, currentPair) }) {
                history.add(0, currentPair)
            }
        }

        val list = mutableListOf<Pair<String, String>>()
        val defaultKeyboardLabel = context.getString(R.string.translate_language_keyboard_short)
        list.add(defaultKeyboardLabel to "keyboard")

        for (item in history) {
            if (list.none { isSameLanguage(it, item) }) {
                list.add(item)
            }
        }
        for (item in defaultList) {
            if (list.none { isSameLanguage(it, item) }) {
                list.add(item)
            }
        }

        val removed = helium314.keyboard.latin.utils.TranslationUtils.getRemovedLanguages(prefs)
        val filteredList = list.filter { 
            it.first.lowercase() !in removed && it.second.lowercase() !in removed 
        }

        // Create a button for each language
        for ((languageName, languageCode) in filteredList) {
            val button = android.widget.TextView(context, null, R.attr.suggestionWordStyle).apply {
                text = languageName
                gravity = android.view.Gravity.CENTER
                setPadding(8.dpToPx(resources), 0, 8.dpToPx(resources), 0)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setSingleLine()
                ellipsize = android.text.TextUtils.TruncateAt.END
                minimumWidth = 100.dpToPx(resources)
            }
            button.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            ).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
            
            button.setOnClickListener {
                // Set the selected language and start translation
                context.prefs().edit().apply {
                    putString(Settings.PREF_OFFLINE_TRANSLATE_TARGET_LANGUAGE, languageName)
                    putString(SettingsWithoutKey.GEMINI_TARGET_LANGUAGE, languageCode)
                }.apply()
                if (!languageCode.equals("keyboard", ignoreCase = true)) {
                    saveLanguageHistory(context.prefs(), languageName, languageCode)
                }
                helium314.keyboard.latin.utils.ProofreadService(context).setTargetLanguage(languageCode)
                hideTranslateLanguageSelector()
                listener.onCodeInput(KeyCode.TRANSLATE, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false)
            }

            button.setBackgroundResource(R.drawable.toolbar_key_background)
            val colors = Settings.getValues().mColors
            colors.setColor(button.background, ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND)
            button.setTextColor(colors.get(ColorType.KEY_TEXT))
            languageList.addView(button)
        }

        // Setup close button
        val colors = Settings.getValues().mColors
        translateLanguageCloseButton.setBackgroundResource(R.drawable.toolbar_key_background)
        val closePadding = 9.dpToPx(resources)
        translateLanguageCloseButton.setPadding(closePadding, closePadding, closePadding, closePadding)
        translateLanguageCloseButton.setImageDrawable(KeyboardIconsSet.instance.getNewDrawable(ToolbarKey.CLOSE_HISTORY.name, context))
        colors.setColor(translateLanguageCloseButton, ColorType.TOOL_BAR_EXPAND_KEY)
        colors.setColor(translateLanguageCloseButton.background, ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND)
        translateLanguageCloseButton.setOnClickListener {
            hideTranslateLanguageSelector()
        }

        // Show the selector
        translateLanguageContainer.isVisible = true
        isTranslateLanguageSelectorVisible = true
    }

    fun hideTranslateLanguageSelector() {
        translateLanguageContainer.isVisible = false

        // Restore normal view
        val settingsValues = Settings.getValues()
        if (!settingsValues.mSplitToolbar) {
            toolbarExpandKey.isVisible = settingsValues.mToolbarMode == ToolbarMode.EXPANDABLE
            setToolbarVisibility(isToolbarManuallyOpen, saveState = false)
        } else {
            val isEmojiView = isShowingEmojiSuggestions || helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().isShowingEmojiPalettes
            toolbarRow?.isVisible = !isEmojiView
            toolbarContainer.isVisible = !isDeviceLocked(context) && !isEmojiView
            toolbar.visibility = if (isEmojiView) GONE else VISIBLE
            updateSplitToolbarState()
        }

        isTranslateLanguageSelectorVisible = false
    }

    private fun updateKeys() {
        updateVoiceKey()
        val settingsValues = Settings.getValues()
        val split = settingsValues.mSplitToolbar

        val toolbarIsExpandable = settingsValues.mToolbarMode == ToolbarMode.EXPANDABLE
        toolbarExpandKey.setImageDrawable(toolbarArrowIcon)

        val hideToolbarKeys = isDeviceLocked(context)
        // Keep click listener active in split mode (though key is hidden, better to leave logic clean)
        toolbarExpandKey.setOnClickListener(if (hideToolbarKeys || !toolbarIsExpandable) null else this)
        
        if (split) {
            toolbarExpandKey.isVisible = false
            pinnedKeys.isVisible = false // Hide pinned keys completely in split mode

            val isEmojiView = isShowingEmojiSuggestions || helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().isShowingEmojiPalettes
            val hideToolbarRow = settingsValues.mToolbarMode == ToolbarMode.SUGGESTION_STRIP
            toolbarRow?.isVisible = !isEmojiView && !hideToolbarRow
            toolbarContainer.isVisible = !hideToolbarKeys && !isEmojiView && !hideToolbarRow
            toolbar.visibility = if (isEmojiView || hideToolbarRow) GONE else VISIBLE

            updateVoiceKey() // Re-apply voice logic to pinned keys
            val count = Settings.getValues().mSuggestionsCountInStrip
            val splitCount = Math.max(5, count)
            layoutHelper.setSuggestionsCountInStrip(splitCount)
            if (toolbarContainer.width == 0 || !toolbarContainer.isLaidOut) {
                toolbarContainer.post { applyToolbarKeyLayoutParams(true) }
            } else {
                applyToolbarKeyLayoutParams(true)
            }
        } else {
            toolbarExpandKey.isVisible = toolbarIsExpandable
            // Don't manage visibility here - let setToolbarVisibility handle it
            // This prevents conflicts with auto-hide pinned keys logic
            val count = Settings.getValues().mSuggestionsCountInStrip
            layoutHelper.setSuggestionsCountInStrip(count)
        }
    }

    private fun getMissingDictPromptView(currentLocale: Locale): TextView {
        val colors = Settings.getValues().mColors
        val accentColor = colors.get(ColorType.SUGGESTION_AUTO_CORRECT)
        val bgColor = colors.get(ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND)

        val promptView = missingDictPromptView ?: TextView(context, null, R.attr.suggestionWordStyle).also {
            missingDictPromptView = it
        }

        val parent = promptView.parent
        if (parent is ViewGroup) {
            parent.removeView(promptView)
        }

        promptView.apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END

            val langName = currentLocale.localizedDisplayName(context.resources)
            val paddingH = 10.dpToPx(resources)
            val paddingV = 4.dpToPx(resources)
            setPadding(paddingH, paddingV, paddingH, paddingV)

            text = context.getString(R.string.download_dictionary_chip)
            setTextColor(accentColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD

            val icon = ContextCompat.getDrawable(context, R.drawable.ic_dictionary_download)?.mutate()
            if (icon != null) {
                colors.setColor(icon, ColorType.SUGGESTION_AUTO_CORRECT)
                val iconSize = 18.dpToPx(resources)
                icon.setBounds(0, 0, iconSize, iconSize)
                setCompoundDrawablesRelative(icon, null, null, null)
                compoundDrawablePadding = 6.dpToPx(resources)
            } else {
                setCompoundDrawablesRelative(null, null, null, null)
            }

            val bg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = keyboardCornerRadiusPx(resources)
                setColor(bgColor)
            }
            background = bg
            isClickable = true
            isFocusable = false

            setOnClickListener {
                val builder = android.app.AlertDialog.Builder(getPlatformDialogThemeContext(context))
                    .setTitle(context.getString(R.string.download_dictionary_for_language, langName))
                    .setMessage(context.getString(R.string.download_dictionary_prompt_description))
                    .setPositiveButton(R.string.download) { _, _ ->
                        val intent = android.content.Intent().apply {
                            setClass(context, helium314.keyboard.settings.SettingsActivity2::class.java)
                            putExtra("screen", "dictionaries")
                            putExtra("from_ime", true)
                            setFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                                    or android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                                    or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        }
                        context.startActivity(intent)
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                showDialogForIme(builder)
            }

            setOnLongClickListener {
                android.widget.Toast.makeText(context, context.getString(R.string.download_dictionary_for_language, langName), android.widget.Toast.LENGTH_SHORT).show()
                true
            }
        }
        return promptView
    }

    @SuppressLint("ClickableViewAccessibility") // touch listeners handle key repeat and scroll locking, not clicks
    private fun setupKey(view: ImageButton, colors: Colors) {
        val tag = view.tag
        if (tag is ToolbarKey && isRepeatableToolbarKey(tag)) {
            view.setOnTouchListener(RepeatableKeyTouchListener { repeatCount ->
                if (repeatCount == 0 || repeatCount % 4 == 0) {
                    AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, view, HapticEvent.KEY_PRESS)
                }
                val code = getCodeForToolbarKey(tag)
                if (code != KeyCode.UNSPECIFIED) {
                    listener.onCodeInput(code, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, repeatCount > 0)
                }
            })
        } else {
            view.setOnClickListener(this)
            view.setOnLongClickListener(this)
        }
        setToolbarButtonActivatedState(view)
        setClipboardKeyDimmed(view)
    }

    fun updateClipboardKeysDimmed() {
        toolbar.forEach { if (it is ImageButton) setClipboardKeyDimmed(it) }
        pinnedKeys.forEach { if (it is ImageButton) setClipboardKeyDimmed(it) }
    }

    fun updateToolbarButtonsActivatedState() {
        toolbar.forEach { if (it is ImageButton) setToolbarButtonActivatedState(it) }
        pinnedKeys.forEach { if (it is ImageButton) setToolbarButtonActivatedState(it) }
    }

    /** Height of the pill that suggestion chips (clipboard, autofill) are drawn in. */
    fun chipHeight(): Int = SuggestionChip.height(getEffectiveKeyDimension(), resources)

    private fun getEffectiveKeyDimension(): Int {
        val baseDim = keyDimension
        val isFloating = FloatingKeyboardManager.isFloatingMode(context)
        if (!isFloating) return baseDim

        val pinnedList = getPinnedToolbarKeys(context.prefs())
        val isPassword = InputTypeUtils.isAnyPasswordInputType(
            KeyboardSwitcher.getInstance().latinIME?.currentInputEditorInfo?.inputType ?: 0
        )
        val pinnedCount = pinnedList.count { it != ToolbarKey.GIF || !isPassword }
        val totalKeys = pinnedCount + 1 // +1 for expand key
        if (totalKeys <= 1) return baseDim

        val floatingWidth = ResourceUtils.getFloatingKeyboardWidth()
        val currentStripWidth = if (floatingWidth > 0) floatingWidth else {
            (if (width > 0) width else measuredWidth).takeIf { it > 0 }
                ?: ResourceUtils.getKeyboardWidth(context, Settings.getValues())
        }
        if (currentStripWidth <= 0) return baseDim

        // Pinned and full toolbar keys share this size: it follows the floating strip height
        // (baseDim), shrinks when many pinned keys would take more than half the strip, and is
        // clamped between a fixed minimum and the docked key size.
        val maxSingleKeyWidth = (currentStripWidth * 0.50f).toInt() / totalKeys
        val stripHeight = ResourceUtils.getSuggestionsStripHeight(resources)
        val minDim = (MIN_FLOATING_TOOLBAR_KEY_DP * resources.displayMetrics.density).toInt()
            .coerceAtMost(stripHeight)
        val dockedStripHeight = resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height)
        val maxDim = (dockedStripHeight * 0.88f).toInt().coerceAtLeast(minDim)
        return minOf(baseDim, maxSingleKeyWidth).coerceIn(minDim, maxDim)
    }

    private fun rebuildToolbarKeys() {
        KeyboardIconsSet.instance.loadIcons(context)
        toolbar.removeAllViews()
        pinnedKeys.removeAllViews()

        val colors = Settings.getValues().mColors
        val pinnedKeysList = getPinnedToolbarKeys(context.prefs())
        val mToolbarMode = Settings.getValues().mToolbarMode
        val isSplitToolbar = Settings.getValues().mSplitToolbar

        val isPassword = InputTypeUtils.isAnyPasswordInputType(KeyboardSwitcher.getInstance().latinIME?.currentInputEditorInfo?.inputType ?: 0)
        val effectiveDim = getEffectiveKeyDimension()
        val density = resources.displayMetrics.density
        val keyPadding = Math.round(effectiveDim * 0.15f).coerceIn((3 * density).toInt(), (effectiveDim / 4))

        // Expand key sizing - always square (effectiveDim x effectiveDim)
        toolbarExpandKey.minimumWidth = 0
        toolbarExpandKey.minimumHeight = 0
        val expandLp = toolbarExpandKey.layoutParams ?: LinearLayout.LayoutParams(effectiveDim, effectiveDim)
        expandLp.width = effectiveDim
        expandLp.height = effectiveDim
        (expandLp as? LinearLayout.LayoutParams)?.gravity = Gravity.CENTER_VERTICAL
        toolbarExpandKey.layoutParams = expandLp
        toolbarExpandKey.setPadding(keyPadding, keyPadding, keyPadding, keyPadding)

        // Ensure pinned keys container is centered vertically
        (pinnedKeys as? LinearLayout)?.gravity = Gravity.CENTER_VERTICAL

        // Toolbar keys setup
        // Always populate toolbar keys if mode allows, visibility handled in updateKeys
        if (mToolbarMode == ToolbarMode.TOOLBAR_KEYS || mToolbarMode == ToolbarMode.EXPANDABLE) {
            val keysToRender = if (isSplitToolbar || mToolbarMode == ToolbarMode.TOOLBAR_KEYS || !Settings.getValues().mAutoHidePinnedKeys) {
                getEnabledToolbarKeys(context.prefs())
            } else {
                getEnabledToolbarKeys(context.prefs()).filterNot { it in pinnedKeysList }
            }
            for (key in keysToRender) {
                if (key == ToolbarKey.GIF && isPassword) continue
                val button = createToolbarKey(context, key)
                button.layoutParams = LinearLayout.LayoutParams(effectiveDim, effectiveDim).apply {
                    gravity = Gravity.CENTER_VERTICAL
                }
                button.setPadding(keyPadding, keyPadding, keyPadding, keyPadding)
                setupKey(button, colors)
                toolbar.addView(button)
            }
        }

        // Only draw pinned keys if not in split mode
        if (!isSplitToolbar && !Settings.getValues().mSuggestionStripHiddenPerUserSettings) {
            for (pinnedKey in pinnedKeysList) {
                if (pinnedKey == ToolbarKey.GIF && isPassword) continue
                val button = createToolbarKey(context, pinnedKey)
                button.layoutParams = LinearLayout.LayoutParams(effectiveDim, effectiveDim).apply {
                    gravity = Gravity.CENTER_VERTICAL
                }
                button.setPadding(keyPadding, keyPadding, keyPadding, keyPadding)
                setupKey(button, colors)
                pinnedKeys.addView(button)
            }
        }
        updateVoiceKey()
        if (toolbarContainer.width == 0 || !toolbarContainer.isLaidOut) {
            toolbarContainer.post { applyToolbarKeyLayoutParams(toolbarContainer.isVisible) }
        } else {
            applyToolbarKeyLayoutParams(toolbarContainer.isVisible)
            post { applyToolbarKeyLayoutParams(toolbarContainer.isVisible) }
        }
    }

    private fun applyToolbarKeyLayoutParams(isExpanded: Boolean) {
        val count = toolbar.childCount
        if (count == 0) return
        val singleKeyWidth = getEffectiveKeyDimension()

        val visibleCount = (0 until count).count {
            val child = toolbar.getChildAt(it)
            child != null && child.visibility != View.GONE
        }
        if (visibleCount == 0) return

        val isSplit = Settings.getValues().mSplitToolbar
        val hasExpandKey = Settings.getValues().mToolbarMode == ToolbarMode.EXPANDABLE && !isSplit
        val expandKeyWidth = if (hasExpandKey) {
            if (toolbarExpandKey.width > 0 && toolbarExpandKey.width <= width) toolbarExpandKey.width else singleKeyWidth
        } else 0

        val floatingWidth = ResourceUtils.getFloatingKeyboardWidth()
        val keyboardWidth = if (floatingWidth > 0) floatingWidth else ResourceUtils.getKeyboardWidth(context, Settings.getValues())
        val currentStripWidth = (if (width > 0) width else measuredWidth).takeIf { it > 0 } ?: keyboardWidth
        val fallbackAvailableWidth = (currentStripWidth - expandKeyWidth).coerceAtLeast(0)

        val containerWidth = (if (toolbarContainer.width > 0 && toolbarContainer.width <= currentStripWidth) {
            toolbarContainer.width
        } else null)
            ?: (if (toolbarContainer.measuredWidth > 0 && toolbarContainer.measuredWidth <= currentStripWidth) {
                toolbarContainer.measuredWidth
            } else null)
            ?: fallbackAvailableWidth

        val isAutoSpan = Settings.getValues().mAutoSpanToolbarKeys
        val isToolbarVisible = toolbarContainer.isVisible || isExpanded || isSplit
        val canSpan = containerWidth > 0 && (containerWidth >= visibleCount * singleKeyWidth)
        val useEqualSpacing = isAutoSpan && isToolbarVisible && canSpan

        val alignmentGravity = when (Settings.getValues().mToolbarKeysAlignment) {
            "left" -> Gravity.START or Gravity.CENTER_VERTICAL
            "center" -> Gravity.CENTER
            else -> Gravity.END or Gravity.CENTER_VERTICAL
        }
        (toolbar as? LinearLayout)?.gravity = if (useEqualSpacing) Gravity.NO_GRAVITY else alignmentGravity

        (toolbarContainer as? HorizontalScrollView)?.let { hsv ->
            hsv.overScrollMode = if (useEqualSpacing) View.OVER_SCROLL_NEVER else View.OVER_SCROLL_IF_CONTENT_SCROLLS
            if (useEqualSpacing) hsv.scrollTo(0, 0)
        }

        val density = resources.displayMetrics.density
        val keyPadding = Math.round(singleKeyWidth * 0.15f).coerceIn((3 * density).toInt(), (singleKeyWidth / 4))
        // Floating mode: keep full toolbar keys square like the pinned keys and spread them with
        // margins, instead of stretching each key to an equal share of the strip width
        val spreadWithMargins = useEqualSpacing && FloatingKeyboardManager.isFloatingMode(context)
        val sideMargin = if (spreadWithMargins) {
            ((containerWidth - visibleCount * singleKeyWidth) / (2 * visibleCount)).coerceAtLeast(0)
        } else 0

        for (i in 0 until count) {
            val child = toolbar.getChildAt(i) ?: continue
            if (child.visibility == View.GONE) continue
            child.minimumWidth = 0
            child.minimumHeight = 0
            val targetWidth = if (useEqualSpacing && !spreadWithMargins) 0 else singleKeyWidth
            val targetHeight = singleKeyWidth
            val targetWeight = if (useEqualSpacing && !spreadWithMargins) 1f else 0f
            val targetGravity = Gravity.CENTER_VERTICAL

            val lp = child.layoutParams as? LinearLayout.LayoutParams
            if (lp != null) {
                if (lp.width != targetWidth || lp.height != targetHeight || lp.weight != targetWeight || lp.gravity != targetGravity
                    || lp.leftMargin != sideMargin || lp.rightMargin != sideMargin) {
                    lp.width = targetWidth
                    lp.height = targetHeight
                    lp.weight = targetWeight
                    lp.gravity = targetGravity
                    lp.setMargins(sideMargin, lp.topMargin, sideMargin, lp.bottomMargin)
                    child.layoutParams = lp
                }
            } else {
                child.layoutParams = LinearLayout.LayoutParams(targetWidth, targetHeight, targetWeight).apply {
                    gravity = targetGravity
                    setMargins(sideMargin, 0, sideMargin, 0)
                }
            }
            child.setPadding(keyPadding, keyPadding, keyPadding, keyPadding)
        }
    }

    fun onFloatingKeyboardScaleChanged() {
        val effectiveDim = getEffectiveKeyDimension()
        val density = resources.displayMetrics.density
        val expandPadding = Math.round(effectiveDim * 0.15f).coerceIn((3 * density).toInt(), (effectiveDim / 4))

        toolbarExpandKey.minimumWidth = 0
        toolbarExpandKey.minimumHeight = 0
        val lp = toolbarExpandKey.layoutParams ?: LinearLayout.LayoutParams(effectiveDim, effectiveDim)
        lp.height = effectiveDim
        lp.width = effectiveDim
        (lp as? LinearLayout.LayoutParams)?.gravity = Gravity.CENTER_VERTICAL
        toolbarExpandKey.layoutParams = lp
        toolbarExpandKey.setPadding(expandPadding, expandPadding, expandPadding, expandPadding)

        rebuildToolbarKeys()
        requestLayout()
        invalidate()
        post { applyToolbarKeyLayoutParams(toolbarContainer.isVisible) }
    }

    fun updateSplitToolbarState() {
        val settingsValues = Settings.getValues()
        if (!settingsValues.mSplitToolbar) return
        val isEmojiView = isShowingEmojiSuggestions || helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().isShowingEmojiPalettes
        val hideToolbarRow = settingsValues.mToolbarMode == ToolbarMode.SUGGESTION_STRIP
        val hideSuggestions = settingsValues.mToolbarMode == ToolbarMode.TOOLBAR_KEYS || settingsValues.mSuggestionStripHiddenPerUserSettings
        val isTextEdit = helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().keyboard?.mId?.mElementId == helium314.keyboard.keyboard.KeyboardId.ELEMENT_TEXT_EDIT || helium314.keyboard.keyboard.KeyboardActionListenerImpl.sPersistentTextEditModeActive
        if (isTextEdit) {
            toolbarRow?.isVisible = false
            toolbarContainer.isVisible = false
            suggestionsStrip.isVisible = false
            return
        }
        if (isEmojiView) {
            toolbarRow?.isVisible = false
            toolbarContainer.isVisible = false
            suggestionsStrip.isVisible = true
            return
        }
        toolbarRow?.isVisible = !hideToolbarRow
        toolbarContainer.isVisible = !isDeviceLocked(context) && !hideToolbarRow
        // Clipboard/screenshot suggestions are LinearLayout roots, not TextViews -
        // skip placeholder logic entirely so the external view is not obscured.
        if (isExternalSuggestionVisible) {
            suggestionsStrip.isVisible = true
            return
        }
        suggestionsStrip.isVisible = !hideSuggestions
        
        // ponytail: no fallback suggestions to keep it clean and minimal
        val PLACEHOLDER_TAG = "PLACEHOLDER_VIEW"
        val placeholder = suggestionsStrip.findViewWithTag<View>(PLACEHOLDER_TAG)
        if (placeholder != null) {
            suggestionsStrip.removeView(placeholder)
        }
    }

    private var isShowingEmojiSuggestions = false

    /**
     * Populates the suggestion strip with emoji items (used in split toolbar mode).
     * @param emojis List of emoji strings to display
     * @param onEmojiClick Callback when an emoji is tapped
     */
    @SuppressLint("ClickableViewAccessibility") // touch listeners handle key repeat and scroll locking, not clicks
    fun setEmojiSuggestions(emojis: List<String>, onEmojiClick: (String) -> Unit) {
        if (isVoiceActive) return
        if (!Settings.getValues().mSplitToolbar) return
        isShowingEmojiSuggestions = true
        suggestionsStrip.removeAllViews()

        val colors = Settings.getValues().mColors
        val customTypeface = Settings.getInstance().customEmojiTypeface
        val stripHeight = ResourceUtils.getSuggestionsStripHeight(resources)

        // Create a horizontal scroll container for emojis
        val scrollView = android.widget.HorizontalScrollView(context)
        scrollView.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.MATCH_PARENT
        )
        scrollView.isHorizontalScrollBarEnabled = false
        scrollView.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE ->
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.parent?.requestDisallowInterceptTouchEvent(false)
            }
            false
        }

        val emojiContainer = LinearLayout(context)
        emojiContainer.orientation = LinearLayout.HORIZONTAL
        emojiContainer.gravity = android.view.Gravity.CENTER_VERTICAL
        emojiContainer.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        for (emoji in emojis) {
            val emojiView = TextView(context)
            emojiView.text = emoji
            val isEmojiItem = isEmoji(emoji)
            if (isEmojiItem) {
                emojiView.textSize = 22f
                if (customTypeface != null) emojiView.typeface = customTypeface
            } else {
                val emoticonTextSize = if (emoji.length > 8) 11f else if (emoji.length > 4) 12f else 13f
                emojiView.textSize = emoticonTextSize
                emojiView.setTextColor(colors.get(ColorType.KEY_TEXT))
            }
            emojiView.setSingleLine(true)
            emojiView.gravity = android.view.Gravity.CENTER
            emojiView.setPadding(
                8.dpToPx(resources), 2.dpToPx(resources), 
                8.dpToPx(resources), 2.dpToPx(resources)
            )
            emojiView.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, 
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            emojiView.setOnClickListener {
                AudioAndHapticFeedbackManager.getInstance()
                    .performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
                onEmojiClick(emoji)
            }
            emojiContainer.addView(emojiView)
        }

        scrollView.addView(emojiContainer)
        suggestionsStrip.addView(scrollView)
        suggestionsStrip.isVisible = true
        updateSplitToolbarState()
    }

    /**
     * ponytail: Shows a download button in the suggestion strip (used in split toolbar mode).
     * @param onClick Callback when the download button is tapped
     * @param isDownloading Whether the dictionary is currently downloading
     */
    fun setEmojiDownloadButton(onClick: java.lang.Runnable, isDownloading: Boolean) {
        if (isVoiceActive) return
        if (!Settings.getValues().mSplitToolbar) return
        isShowingEmojiSuggestions = true
        suggestionsStrip.removeAllViews()

        val btn = android.widget.Button(context)
        btn.text = if (isDownloading) context.getString(R.string.downloading) else context.getString(R.string.download)
        btn.textSize = 12f
        btn.isAllCaps = false
        btn.isEnabled = !isDownloading
        btn.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = android.view.Gravity.CENTER
        }
        btn.setOnClickListener {
            onClick.run()
        }

        // Wrap button in a container that properly constrains its height
        val container = LinearLayout(context)
        container.orientation = LinearLayout.HORIZONTAL
        container.gravity = android.view.Gravity.CENTER
        container.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.MATCH_PARENT
        )
        container.addView(btn)

        suggestionsStrip.addView(container)
        suggestionsStrip.isVisible = true
        updateSplitToolbarState()
    }

    /**
     * Clears emoji suggestions and restores normal suggestion strip state.
     */
    fun clearEmojiSuggestions() {
        if (!isShowingEmojiSuggestions) return
        isShowingEmojiSuggestions = false
        suggestionsStrip.removeAllViews()
        isExternalSuggestionVisible = false
        updateKeys()
        // Update toolbar visibility state
        val settingsValues = Settings.getValues()
        if (settingsValues.mToolbarMode == ToolbarMode.EXPANDABLE && !settingsValues.mSplitToolbar) {
            val shouldShow = when {
                isToolbarManuallyOpen -> true
                settingsValues.mAutoShowToolbarNoSuggestions -> true
                settingsValues.mAutoHideToolbar -> false
                else -> false
            }
            setToolbarVisibility(shouldShow, saveState = false)
        }
        updateSplitToolbarState()
    }

    companion object {
        var DEBUG_SUGGESTIONS = false
        private const val DEBUG_INFO_TEXT_SIZE_IN_DIP = 6.5f
        // Smallest toolbar key in floating mode, so icons stay tappable on a small keyboard
        private const val MIN_FLOATING_TOOLBAR_KEY_DP = 30
        private val TAG = SuggestionStripView::class.java.simpleName
    }
}
