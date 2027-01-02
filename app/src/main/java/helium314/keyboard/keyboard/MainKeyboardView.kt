package helium314.keyboard.keyboard

import android.animation.AnimatorInflater
import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import helium314.keyboard.accessibility.AccessibilityUtils
import helium314.keyboard.accessibility.MainKeyboardAccessibilityDelegate
import helium314.keyboard.compat.locale
import helium314.keyboard.keyboard.internal.*
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodSubtype
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.CoordinateUtils
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.handwriting.HandwritingLoader
import helium314.keyboard.latin.settings.DebugSettings
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsValues
import helium314.keyboard.latin.utils.*
import java.util.WeakHashMap

class MainKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = R.attr.mainKeyboardViewStyle
) : KeyboardView(context, attrs, defStyle), DrawingProxy, PopupKeysPanel.Controller {

    private var mKeyboardActionListener: KeyboardActionListener = KeyboardActionListener.EMPTY_LISTENER
    private var mSpaceKey: Key? = null
    private val mLanguageOnSpacebarFinalAlpha: Int
    private val mLanguageOnSpacebarFadeoutAnimator: ObjectAnimator?
    private var mLanguageOnSpacebarFormatType = 0
    private var mHasMultipleEnabledIMEsOrSubtypes = false
    private var mLanguageOnSpacebarAnimAlpha = Constants.Color.ALPHA_OPAQUE
    private val spacebarTypeface: Typeface
    private var spacebarLabel: SpacebarLabel? = null
    private val mLanguageOnSpacebarTextRatio: Float
    private var mLanguageOnSpacebarTextSize = 0f
    private val mLanguageOnSpacebarTextColor: Int
    private val mLanguageOnSpacebarTextShadowRadius: Float
    private val mLanguageOnSpacebarTextShadowColor: Int
    private val mIncognitoIcon: Drawable?

    private val mAltCodeKeyWhileTypingFadeoutAnimator: ObjectAnimator?
    private val mAltCodeKeyWhileTypingFadeinAnimator: ObjectAnimator?

    private val mDrawingPreviewPlacerView: DrawingPreviewPlacerView
    val drawingPreviewPlacerView: ViewGroup get() = mDrawingPreviewPlacerView
    private val mOriginCoords = CoordinateUtils.newInstance()
    private val mGestureFloatingTextDrawingPreview: GestureFloatingTextDrawingPreview
    private val mGestureTrailsDrawingPreview: GestureTrailsDrawingPreview
    private val mSlidingKeyInputDrawingPreview: SlidingKeyInputDrawingPreview

    private val mKeyPreviewDrawParams: KeyPreviewDrawParams
    private val mKeyPreviewChoreographer: KeyPreviewChoreographer

    private val mPopupKeysKeyboardContainer: View
    private val mPopupKeysKeyboardForActionContainer: View
    private val mPopupKeysKeyboardView: PopupKeysKeyboardView
    private val mPopupKeysKeyboardForActionView: PopupKeysKeyboardView
    private val mPopupKeysKeyboardCache = WeakHashMap<Key, Keyboard>()
    private val mConfigShowPopupKeysKeyboardAtTouchedPoint: Boolean
    private var mPopupKeysPanel: PopupKeysPanel? = null

    private val mGestureFloatingPreviewTextLingerTimeout: Int
    private lateinit var mKeyDetector: KeyDetector
    private val mNonDistinctMultitouchHelper: NonDistinctMultitouchHelper?
    private val mTimerHandler: TimerHandler
    private val mLanguageOnSpacebarHorizontalMargin: Int
    private var mAccessibilityDelegate: MainKeyboardAccessibilityDelegate? = null

    init {
        val drawingPreviewPlacerView = DrawingPreviewPlacerView(ContextThemeWrapper(context, R.style.platformActivityTheme), attrs)
        val mainKeyboardViewAttr = context.obtainStyledAttributes(attrs, R.styleable.MainKeyboardView, defStyle, R.style.MainKeyboardView)
        
        mTimerHandler = TimerHandler(this, mainKeyboardViewAttr.getInt(R.styleable.MainKeyboardView_ignoreAltCodeKeyTimeout, 0), mainKeyboardViewAttr.getInt(R.styleable.MainKeyboardView_gestureRecognitionUpdateTime, 0))
        mKeyDetector = HexKeyDetector(mainKeyboardViewAttr.getDimension(R.styleable.MainKeyboardView_keyHysteresisDistance, 0.0f), mainKeyboardViewAttr.getDimension(R.styleable.MainKeyboardView_keyHysteresisDistanceForSlidingModifier, 0.0f))
        
        PointerTracker.init(mainKeyboardViewAttr, mTimerHandler, this)
        
        val prefs = context.prefs()
        val forceNonDistinctMultitouch = prefs.getBoolean(DebugSettings.PREF_FORCE_NON_DISTINCT_MULTITOUCH, Defaults.PREF_FORCE_NON_DISTINCT_MULTITOUCH)
        val hasDistinctMultitouch = context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH_DISTINCT) && !forceNonDistinctMultitouch
        mNonDistinctMultitouchHelper = if (hasDistinctMultitouch) null else NonDistinctMultitouchHelper()

        val spacebarScale = prefs.getFloat(Settings.PREF_SPACEBAR_FONT_SCALE, Settings.getValues().mFontSizeMultiplier)
        mLanguageOnSpacebarTextRatio = mainKeyboardViewAttr.getFraction(
            R.styleable.MainKeyboardView_languageOnSpacebarTextRatio, 1, 1, 1.0f) * spacebarScale
        spacebarTypeface = TypefaceUtils.withWeight(
            Settings.spacebarTypeface(context) ?: mTypeface ?: Typeface.DEFAULT,
            prefs.getInt(Settings.PREF_SPACEBAR_FONT_WEIGHT, Defaults.PREF_KEY_FONT_WEIGHT)
        )
        val colors = Settings.getValues().mColors
        mLanguageOnSpacebarTextColor = colors.get(ColorType.SPACE_BAR_TEXT)
        mLanguageOnSpacebarTextShadowRadius = mainKeyboardViewAttr.getFloat(R.styleable.MainKeyboardView_languageOnSpacebarTextShadowRadius, -1.0f)
        mLanguageOnSpacebarTextShadowColor = mainKeyboardViewAttr.getColor(R.styleable.MainKeyboardView_languageOnSpacebarTextShadowColor, 0)
        mLanguageOnSpacebarFinalAlpha = Color.alpha(mLanguageOnSpacebarTextColor)
        
        mKeyPreviewDrawParams = KeyPreviewDrawParams(mainKeyboardViewAttr)
        mKeyPreviewChoreographer = KeyPreviewChoreographer(mKeyPreviewDrawParams)

        val popupKeysKeyboardLayoutId = mainKeyboardViewAttr.getResourceId(R.styleable.MainKeyboardView_popupKeysKeyboardLayout, 0)
        val popupKeysKeyboardForActionLayoutId = mainKeyboardViewAttr.getResourceId(R.styleable.MainKeyboardView_popupKeysKeyboardForActionLayout, popupKeysKeyboardLayoutId)
        mConfigShowPopupKeysKeyboardAtTouchedPoint = mainKeyboardViewAttr.getBoolean(R.styleable.MainKeyboardView_showPopupKeysKeyboardAtTouchedPoint, false)

        mGestureFloatingPreviewTextLingerTimeout = Settings.getValues().mGestureTrailFadeoutDuration / 4

        mGestureFloatingTextDrawingPreview = GestureFloatingTextDrawingPreview(mainKeyboardViewAttr).apply { setDrawingView(drawingPreviewPlacerView) }
        mGestureTrailsDrawingPreview = GestureTrailsDrawingPreview(mainKeyboardViewAttr).apply { setDrawingView(drawingPreviewPlacerView) }
        mSlidingKeyInputDrawingPreview = SlidingKeyInputDrawingPreview(mainKeyboardViewAttr).apply { setDrawingView(drawingPreviewPlacerView) }

        val languageOnSpacebarFadeoutAnimatorResId = mainKeyboardViewAttr.getResourceId(R.styleable.MainKeyboardView_languageOnSpacebarFadeoutAnimator, 0)
        val altCodeKeyWhileTypingFadeoutAnimatorResId = mainKeyboardViewAttr.getResourceId(R.styleable.MainKeyboardView_altCodeKeyWhileTypingFadeoutAnimator, 0)
        val altCodeKeyWhileTypingFadeinAnimatorResId = mainKeyboardViewAttr.getResourceId(R.styleable.MainKeyboardView_altCodeKeyWhileTypingFadeinAnimator, 0)
        mainKeyboardViewAttr.recycle()

        mDrawingPreviewPlacerView = drawingPreviewPlacerView
        val inflater = LayoutInflater.from(context)
        mPopupKeysKeyboardContainer = inflater.inflate(popupKeysKeyboardLayoutId, null)
        mPopupKeysKeyboardForActionContainer = inflater.inflate(popupKeysKeyboardForActionLayoutId, null)
        mPopupKeysKeyboardView = mPopupKeysKeyboardContainer.findViewById(R.id.popup_keys_keyboard_view)
        mPopupKeysKeyboardForActionView = mPopupKeysKeyboardForActionContainer.findViewById(R.id.popup_keys_keyboard_view)
        
        mLanguageOnSpacebarFadeoutAnimator = loadObjectAnimator(languageOnSpacebarFadeoutAnimatorResId, this)?.apply { setIntValues(255, mLanguageOnSpacebarFinalAlpha) }
        mAltCodeKeyWhileTypingFadeoutAnimator = loadObjectAnimator(altCodeKeyWhileTypingFadeoutAnimatorResId, this)
        mAltCodeKeyWhileTypingFadeinAnimator = loadObjectAnimator(altCodeKeyWhileTypingFadeinAnimatorResId, this)

        mLanguageOnSpacebarHorizontalMargin = resources.getDimension(R.dimen.config_language_on_spacebar_horizontal_margin).toInt()
        mIncognitoIcon = KeyboardIconsSet.instance.getNewDrawable(ToolbarKey.INCOGNITO.name, context)?.apply { colors.setColor(this, ColorType.SPACE_BAR_TEXT) }
    }

    override fun setHardwareAcceleratedDrawingEnabled(enabled: Boolean) {
        super.setHardwareAcceleratedDrawingEnabled(enabled)
        mDrawingPreviewPlacerView.setHardwareAcceleratedDrawingEnabled(enabled)
    }

    private fun loadObjectAnimator(resId: Int, target: Any): ObjectAnimator? {
        if (resId == 0) return null
        val animator = AnimatorInflater.loadAnimator(context, resId) as? ObjectAnimator
        animator?.setTarget(target)
        return animator
    }

    override fun startWhileTypingAnimation(fadeInOrOut: Int) {
        when (fadeInOrOut) {
            DrawingProxy.FADE_IN -> cancelAndStartAnimators(mAltCodeKeyWhileTypingFadeoutAnimator, mAltCodeKeyWhileTypingFadeinAnimator)
            DrawingProxy.FADE_OUT -> cancelAndStartAnimators(mAltCodeKeyWhileTypingFadeinAnimator, mAltCodeKeyWhileTypingFadeoutAnimator)
        }
    }

    fun setLanguageOnSpacebarAnimAlpha(alpha: Int) { mLanguageOnSpacebarAnimAlpha = alpha; invalidateKey(mSpaceKey) }
    val keyboardActionListener: KeyboardActionListener get() = mKeyboardActionListener
    val keyDetector: KeyDetector get() = mKeyDetector
    fun setKeyboardActionListener(listener: KeyboardActionListener?) {
        val nonNullListener = listener ?: KeyboardActionListener.EMPTY_LISTENER
        mKeyboardActionListener = nonNullListener
        PointerTracker.setKeyboardActionListener(nonNullListener)
    }
    fun getKeyX(x: Int): Int = if (Constants.isValidCoordinate(x)) mKeyDetector.getTouchX(x) else x
    fun getKeyY(y: Int): Int = if (Constants.isValidCoordinate(y)) mKeyDetector.getTouchY(y) else y

    private fun updateKeyDetectorCorrections() {
        if (::mKeyDetector.isInitialized) {
            mKeyDetector.setCoordinatesCorrection(-paddingLeft.toFloat(), -paddingTop.toFloat() + verticalCorrection)
        }
    }

    override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) {
        super.setPadding(left, top, right, bottom)
        updateKeyDetectorCorrections()
    }

    override fun setPaddingRelative(start: Int, top: Int, end: Int, bottom: Int) {
        super.setPaddingRelative(start, top, end, bottom)
        updateKeyDetectorCorrections()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        updateKeyDetectorCorrections()
    }

    override fun setKeyboard(keyboard: Keyboard) {
        dismissAllKeyPreviews()
        mTimerHandler.cancelLongPressTimers()
        super.setKeyboard(keyboard)
        mKeyDetector.setKeyboard(keyboard, -paddingLeft.toFloat(), -paddingTop.toFloat() + verticalCorrection)
        PointerTracker.setKeyDetector(mKeyDetector)
        mPopupKeysKeyboardCache.clear()
        mSpaceKey = keyboard.getKey(Constants.CODE_SPACE)
        spacebarLabel = null
        // clipboard and emoji bottom rows are not set up by KeyboardSwitcher (which calls startDisplayLanguageOnSpacebar for the main view)
        mLanguageOnSpacebarFormatType = if (mLanguageOnSpacebarFadeoutAnimator == null) LanguageOnSpacebarUtils.FORMAT_TYPE_NONE
            else LanguageOnSpacebarUtils.getLanguageOnSpacebarFormatType(keyboard.mId.mSubtype)
        if (mLanguageOnSpacebarFadeoutAnimator?.isStarted != true) mLanguageOnSpacebarAnimAlpha = mLanguageOnSpacebarFinalAlpha
        mLanguageOnSpacebarTextSize = (keyboard.mMostCommonKeyHeight - keyboard.mVerticalGap) * mLanguageOnSpacebarTextRatio
        val sv = Settings.getValues()
        val isAlpha = keyboard.mId.isAlphabetKeyboard
        // the switch to this keyboard can change it, without a new input
        PointerTracker.setGestureHandlingEnabledByUser(sv.mGestureInputEnabled)
        setGesturePreviewMode(
            isAlpha && sv.mGestureInputEnabled && sv.mGestureTrailEnabled,
            isAlpha && sv.mGestureInputEnabled && sv.mGestureFloatingPreviewTextEnabled
        )

        if (AccessibilityUtils.instance.isAccessibilityEnabled) {
            if (mAccessibilityDelegate == null) mAccessibilityDelegate = MainKeyboardAccessibilityDelegate(this, mKeyDetector)
            mAccessibilityDelegate?.keyboard = keyboard
        } else {
            mAccessibilityDelegate = null
        }
    }

    fun setKeyPreviewPopupEnabled(previewEnabled: Boolean) { mKeyPreviewDrawParams.setPopupEnabled(previewEnabled) }
    
    private fun locatePreviewPlacerView() {
        installPreviewPlacerView()
        getLocationInWindow(mOriginCoords)
        mDrawingPreviewPlacerView.setKeyboardViewGeometry(mOriginCoords, width, height)
    }

    private fun installPreviewPlacerView() {
        val rootView = rootView ?: return
        val windowContentView = rootView.findViewById<ViewGroup>(android.R.id.content) ?: (rootView as? ViewGroup) ?: return
        if (mDrawingPreviewPlacerView.parent == null) {
            val layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            windowContentView.addView(mDrawingPreviewPlacerView, layoutParams)
        }
        mDrawingPreviewPlacerView.bringToFront()
    }

    override fun onKeyPressed(key: Key, withPreview: Boolean) {
        key.onPressed()
        invalidateKey(key)
        val kb = keyboard ?: return
        mKeyPreviewDrawParams.setVisibleOffset(-kb.mVerticalGap)
        if (withPreview && key.hasPreview() && mKeyPreviewDrawParams.isPopupEnabled()) showKeyPreview(key)
    }

    private fun showKeyPreview(key: Key) {
        val kbd = keyboard ?: return
        locatePreviewPlacerView()
        getLocationInWindow(mOriginCoords)
        val fullWidth = KeyboardSwitcher.getInstance().wrapperView?.width ?: width
        mKeyPreviewChoreographer.placeAndShowKeyPreview(key, kbd.mIconsSet, keyDrawParams, fullWidth, mOriginCoords, mDrawingPreviewPlacerView)
    }

    override fun showFlick(key: Key, flick: KeyFlick?) {
        key.activeFlick = flick
        if (key.flicks != null) invalidateKey(key)
        if (key.iconName != null) return // no character preview to change
        val icon = if (flick?.label == null) newFlickIcon(flick?.icon) else null
        icon?.setTint(keyDrawParams.mPreviewTextColor)
        mKeyPreviewChoreographer.showFlick(key, flick, icon)
    }

    private fun dismissKeyPreviewWithoutDelay(key: Key) { mKeyPreviewChoreographer.dismissKeyPreviewWithoutDelay(key); invalidateKey(key) }

    override fun onKeyReleased(key: Key, withAnimation: Boolean) {
        key.onReleased()
        invalidateKey(key)
        if (key.hasPreview()) {
            if (withAnimation) dismissKeyPreview(key) else dismissKeyPreviewWithoutDelay(key)
        }
    }

    private fun dismissKeyPreview(key: Key) {
        if (isHardwareAccelerated) mKeyPreviewChoreographer.dismissKeyPreview(key) else dismissKeyPreviewWithoutDelay(key)
    }

    fun setSlidingKeyInputPreviewEnabled(enabled: Boolean) { mSlidingKeyInputDrawingPreview.setPreviewEnabled(enabled) }

    override fun showSlidingKeyInputPreview(tracker: PointerTracker?) {
        locatePreviewPlacerView()
        if (tracker != null) mSlidingKeyInputDrawingPreview.setPreviewPosition(tracker) else mSlidingKeyInputDrawingPreview.dismissSlidingKeyInputPreview()
    }

    private fun setGesturePreviewMode(isGestureTrailEnabled: Boolean, isGestureFloatingPreviewTextEnabled: Boolean) {
        mGestureFloatingTextDrawingPreview.setPreviewEnabled(isGestureFloatingPreviewTextEnabled)
        mGestureTrailsDrawingPreview.setPreviewEnabled(isGestureTrailEnabled)
    }

    fun showGestureFloatingPreviewText(suggestedWords: SuggestedWords, dismissDelayed: Boolean) {
        locatePreviewPlacerView()
        mGestureFloatingTextDrawingPreview.setSuggestedWords(suggestedWords)
        if (dismissDelayed) mTimerHandler.postDismissGestureFloatingPreviewText(mGestureFloatingPreviewTextLingerTimeout.toLong())
    }

    override fun dismissGestureFloatingPreviewTextWithoutDelay() { mGestureFloatingTextDrawingPreview.dismissGestureFloatingPreviewText() }

    override fun showGestureTrail(tracker: PointerTracker, showsFloatingPreviewText: Boolean) {
        locatePreviewPlacerView()
        if (showsFloatingPreviewText) mGestureFloatingTextDrawingPreview.setPreviewPosition(tracker)
        mGestureTrailsDrawingPreview.setPreviewPosition(tracker)
    }

    fun setMainDictionaryAvailability(mainDictionaryAvailable: Boolean) { PointerTracker.setMainDictionaryAvailability(mainDictionaryAvailable) }

    fun setGestureHandlingEnabledByUser(isGestureHandlingEnabledByUser: Boolean, isGestureTrailEnabled: Boolean, isGestureFloatingPreviewTextEnabled: Boolean) {
        PointerTracker.setGestureHandlingEnabledByUser(isGestureHandlingEnabledByUser)
        val isAlpha = keyboard?.mId?.isAlphabetKeyboard ?: true
        setGesturePreviewMode(isAlpha && isGestureHandlingEnabledByUser && isGestureTrailEnabled, isAlpha && isGestureHandlingEnabledByUser && isGestureFloatingPreviewTextEnabled)
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); installPreviewPlacerView() }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); mDrawingPreviewPlacerView.removeAllViews() }

    override fun showPopupKeysKeyboard(key: Key, tracker: PointerTracker): PopupKeysPanel? {
        val popupKeys = key.popupKeys ?: return null
        val kbd = keyboard ?: return null
        var popupKeysKeyboard = mPopupKeysKeyboardCache[key]
        if (popupKeysKeyboard == null) {
            val builder = PopupKeysKeyboard.Builder(context, key, kbd, newLabelPaint(key))
            popupKeysKeyboard = builder.build()
            mPopupKeysKeyboardCache[key] = popupKeysKeyboard
        }

        val isAction = key.hasActionKeyPopups()
        val container = if (isAction) mPopupKeysKeyboardForActionContainer else mPopupKeysKeyboardContainer
        val popupKeysKeyboardView = if (isAction) mPopupKeysKeyboardForActionView else mPopupKeysKeyboardView
        popupKeysKeyboardView.setKeyboard(popupKeysKeyboard)
        container.measure(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        val lastCoords = CoordinateUtils.newInstance()
        tracker.getLastCoordinates(lastCoords)
        val keyPreviewEnabled = mKeyPreviewDrawParams.isPopupEnabled() && key.hasPreview()
        val pointX = if (mConfigShowPopupKeysKeyboardAtTouchedPoint && !keyPreviewEnabled) CoordinateUtils.x(lastCoords) else key.x + key.width / 2
        val pointY = key.y
        popupKeysKeyboardView.showPopupKeysPanel(this, this, pointX, pointY, mKeyboardActionListener)
        return popupKeysKeyboardView
    }

    fun isInDraggingFinger(): Boolean = isShowingPopupKeysPanel() || PointerTracker.isAnyInDraggingFinger()

    override fun onShowPopupKeysPanel(panel: PopupKeysPanel) {
        locatePreviewPlacerView()
        onDismissPopupKeysPanel()
        PointerTracker.setReleasedKeyGraphicsToAllKeys()
        mSlidingKeyInputDrawingPreview.dismissSlidingKeyInputPreview()
        panel.showInParent(mDrawingPreviewPlacerView)
        mPopupKeysPanel = panel
        LatinIME.getInstance()?.requestInsetsUpdate()
    }

    fun isShowingPopupKeysPanel(): Boolean = mPopupKeysPanel?.isShowingInParent == true
    override fun onCancelPopupKeysPanel() {
        PointerTracker.dismissAllPopupKeysPanels()
        onDismissPopupKeysPanel()
    }
    override fun onDismissPopupKeysPanel() {
        val panel = mPopupKeysPanel ?: return
        mPopupKeysPanel = null
        panel.dismissInParent {
            LatinIME.getInstance()?.requestInsetsUpdate()
        }
    }

    fun startDoubleTapShiftKeyTimer() { mTimerHandler.startDoubleTapShiftKeyTimer() }
    fun cancelDoubleTapShiftKeyTimer() { mTimerHandler.cancelDoubleTapShiftKeyTimer() }
    fun isInDoubleTapShiftKeyTimeout(): Boolean = mTimerHandler.isInDoubleTapShiftKeyTimeout()

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (keyboard == null) return false
        if (mNonDistinctMultitouchHelper != null) {
            if (event.pointerCount > 1 && mTimerHandler.isInKeyRepeat()) mTimerHandler.cancelKeyRepeatTimers()
            mNonDistinctMultitouchHelper.processMotionEvent(event, mKeyDetector)
            return true
        }
        return processMotionEvent(event)
    }

    fun processMotionEvent(event: MotionEvent): Boolean {
        val index = event.actionIndex
        val id = event.getPointerId(index)
        val tracker = PointerTracker.getPointerTracker(id)
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            if (isShowingPopupKeysPanel() && !tracker.isShowingPopupKeysPanel()) {
                onCancelPopupKeysPanel()
            }
        }
        tracker.processMotionEvent(event, mKeyDetector)
        return true
    }

    fun dismissAllKeyPreviews() { mKeyPreviewChoreographer.clear(); mDrawingPreviewPlacerView.removeAllViews() }
    fun cancelAllOngoingEvents() {
        mTimerHandler.cancelAllMessages()
        PointerTracker.setReleasedKeyGraphicsToAllKeys()
        keyboard?.sortedKeys?.forEach { key ->
            if (key.isPressed) {
                key.onReleased()
                invalidateKey(key)
            }
        }
        mGestureFloatingTextDrawingPreview.dismissGestureFloatingPreviewText()
        mSlidingKeyInputDrawingPreview.dismissSlidingKeyInputPreview()
        PointerTracker.dismissAllPopupKeysPanels()
        mPopupKeysKeyboardContainer.animate().cancel()
        (mPopupKeysKeyboardContainer.parent as? ViewGroup)?.removeView(mPopupKeysKeyboardContainer)
        mPopupKeysKeyboardForActionContainer.animate().cancel()
        (mPopupKeysKeyboardForActionContainer.parent as? ViewGroup)?.removeView(mPopupKeysKeyboardForActionContainer)
        mPopupKeysPanel?.removeFromParent()
        mPopupKeysPanel = null
        dismissAllKeyPreviews()
        PointerTracker.cancelAllPointerTrackers()
        PointerTracker.releaseAllPointers()
    }

    fun closing() { cancelAllOngoingEvents(); mPopupKeysKeyboardCache.clear() }

    fun onHideWindow() {
        onDismissPopupKeysPanel()
        mAccessibilityDelegate?.let { if (AccessibilityUtils.instance.isAccessibilityEnabled) it.onHideWindow() }
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        mAccessibilityDelegate?.let { if (AccessibilityUtils.instance.isTouchExplorationEnabled) return it.onHoverEvent(event) }
        return super.onHoverEvent(event)
    }

    fun updateShortcutKey(available: Boolean) {
        val kb = keyboard ?: return
        kb.getKey(KeyCode.VOICE_INPUT)?.let { it.isEnabled = available; invalidateKey(it) }
    }

    fun updateLockState(keyCode: Int, locked: Boolean) {
        val kb = keyboard ?: return
        kb.getKey(keyCode)?.let { it.isLocked = locked; invalidateKey(it) }
    }

    fun startDisplayLanguageOnSpacebar(subtypeChanged: Boolean, languageOnSpacebarFormatType: Int, hasMultipleEnabledIMEsOrSubtypes: Boolean) {
        if (subtypeChanged) KeyPreviewView.clearTextCache()
        mLanguageOnSpacebarFormatType = languageOnSpacebarFormatType
        spacebarLabel = null
        mHasMultipleEnabledIMEsOrSubtypes = hasMultipleEnabledIMEsOrSubtypes
        val animator = mLanguageOnSpacebarFadeoutAnimator
        if (animator == null) {
            mLanguageOnSpacebarFormatType = LanguageOnSpacebarUtils.FORMAT_TYPE_NONE
        } else {
            if (subtypeChanged && languageOnSpacebarFormatType != LanguageOnSpacebarUtils.FORMAT_TYPE_NONE) {
                setLanguageOnSpacebarAnimAlpha(Constants.Color.ALPHA_OPAQUE)
                if (animator.isStarted) animator.cancel()
                animator.start()
            } else {
                if (!animator.isStarted) mLanguageOnSpacebarAnimAlpha = mLanguageOnSpacebarFinalAlpha
            }
        }
        invalidateKey(mSpaceKey)
    }

    override fun onDrawKeyTopVisuals(key: Key, canvas: Canvas, paint: Paint, params: KeyDrawParams) {
        if (key.altCodeWhileTyping() && key.isEnabled) params.mAnimAlpha = Constants.Color.ALPHA_OPAQUE
        super.onDrawKeyTopVisuals(key, canvas, paint, params)
        if (key.code == Constants.CODE_SPACE) {
            val settings = mSettingsValues ?: Settings.getValues()
            val isIncognito = settings.mIncognitoModeEnabled && mIncognitoIcon != null
            val showLanguage = mLanguageOnSpacebarFormatType != LanguageOnSpacebarUtils.FORMAT_TYPE_NONE
            // with language text the incognito icon is placed next to it, so the text gets less room
            val iconReserve = if (isIncognito && showLanguage) incognitoIconSize(key) + incognitoIconGap(key) else 0
            val textWidth = if (showLanguage) drawLanguageOnSpacebar(key, canvas, paint, iconReserve, settings) else 0f
            if (isIncognito) drawIncognitoOnSpacebar(key, canvas, textWidth, iconReserve)
            if (key.isLongPressEnabled && mHasMultipleEnabledIMEsOrSubtypes) drawKeyPopupHint(key, canvas, paint, params)
        } else if (key.code == KeyCode.LANGUAGE_SWITCH) {
            drawKeyPopupHint(key, canvas, paint, params)
        }
    }

    private fun fitsTextIntoWidth(width: Int, text: String, paint: Paint): Boolean {
        val maxTextWidth = width - mLanguageOnSpacebarHorizontalMargin * 2
        paint.textScaleX = 1.0f
        val textWidth = TypefaceUtils.getStringWidth(text, paint)
        if (textWidth < width) return true
        val scaleX = maxTextWidth / textWidth
        if (scaleX < 0.8f) return false
        paint.textScaleX = scaleX
        return TypefaceUtils.getStringWidth(text, paint) < maxTextWidth
    }

    private fun layoutLanguageOnSpacebar(paint: Paint, subtype: RichInputMethodSubtype, width: Int): String {
        if (KeyboardSwitcher.getInstance().isHandwritingShowing) {
            val hwName = HandwritingLoader.getEffectiveDisplayName(context, subtype.locale.toLanguageTag())
            if (fitsTextIntoWidth(width, hwName, paint)) return hwName
        }
        val secondaryLocales = Settings.getValues().mSecondaryLocales
        if (secondaryLocales.any { it.language != subtype.locale.language }) {
            val sb = StringBuilder(subtype.middleDisplayName)
            val displayLocale = resources.configuration.locale()
            for (locale in secondaryLocales) { sb.append(" - "); sb.append(locale.getDisplayLanguage(displayLocale)) }
            val full = sb.toString()
            if (fitsTextIntoWidth(width, full, paint)) return full
            sb.setLength(0)
            sb.append(subtype.locale.language.uppercase(displayLocale))
            for (locale in secondaryLocales) { sb.append(" - "); sb.append(locale.language.uppercase(displayLocale)) }
            val middle = sb.toString()
            if (fitsTextIntoWidth(width, middle, paint)) return middle
        }
        if (mLanguageOnSpacebarFormatType == LanguageOnSpacebarUtils.FORMAT_TYPE_FULL_LOCALE) {
            val fullText = subtype.fullDisplayName
            if (fitsTextIntoWidth(width, fullText, paint)) return fullText
        }
        val middleText = subtype.middleDisplayName
        if (fitsTextIntoWidth(width, middleText, paint)) return middleText
        return ""
    }

    // The fade changes alpha every frame. Keep just the current spacebar's fitted text.
    private class SpacebarLabel(
        val settings: SettingsValues, val width: Int, val height: Int, val debugText: String?,
        val text: String, val size: Float, val scale: Float, val baseline: Float, val drawnWidth: Float
    )

    private fun measureSpacebar(
        paint: Paint, width: Int, height: Int, settings: SettingsValues, subtype: RichInputMethodSubtype,
        debugText: String?
    ): SpacebarLabel {
        paint.textScaleX = 1f
        paint.textSize = mLanguageOnSpacebarTextSize
        var descent = paint.descent()
        var textHeight = descent - paint.ascent()
        if (textHeight > height) {
            paint.textSize *= height / textHeight
            descent = paint.descent()
            textHeight = descent - paint.ascent()
        }
        val text = settings.mSpaceBarText.ifEmpty {
            debugText ?: layoutLanguageOnSpacebar(paint, subtype, width)
        }
        var drawnWidth = paint.measureText(text)
        if (drawnWidth >= width && drawnWidth > 0f) {
            paint.textScaleX = (width - mLanguageOnSpacebarHorizontalMargin * 2).coerceAtLeast(0) / drawnWidth
            drawnWidth = paint.measureText(text)
        }
        return SpacebarLabel(settings, width, height, debugText, text, paint.textSize, paint.textScaleX,
            height / 2f + textHeight / 2f - descent, drawnWidth)
    }

    private fun drawLanguageOnSpacebar(
        key: Key, canvas: Canvas, paint: Paint, iconReserve: Int, settings: SettingsValues
    ): Float {
        val kb = keyboard ?: return 0f
        val width = key.width - iconReserve
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = spacebarTypeface
        // Handwriting names and live debug text can change independently of settings.
        val automatic = settings.mSpaceBarText.isEmpty()
        val debugText = if (automatic && DebugFlags.DEBUG_ENABLED) KeyboardSwitcher.getInstance().localeAndConfidenceInfo else null
        val handwriting = automatic && KeyboardSwitcher.getInstance().isHandwritingShowing
        val label = spacebarLabel?.takeIf {
            !handwriting && it.settings === settings && it.width == width && it.height == key.height && it.debugText == debugText
        } ?: measureSpacebar(paint, width, key.height, settings, kb.mId.mSubtype, debugText).also {
            spacebarLabel = if (handwriting) null else it
        }
        paint.textSize = label.size
        paint.textScaleX = label.scale
        if (mLanguageOnSpacebarTextShadowRadius > 0.0f)
            paint.setShadowLayer(mLanguageOnSpacebarTextShadowRadius, 0f, 0f, mLanguageOnSpacebarTextShadowColor)
        paint.color = mLanguageOnSpacebarTextColor
        paint.alpha = mLanguageOnSpacebarAnimAlpha
        canvas.drawText(label.text, (key.width + iconReserve) / 2f, label.baseline, paint)
        paint.clearShadowLayer()
        paint.textScaleX = 1f
        return label.drawnWidth
    }

    private fun incognitoIconSize(key: Key) = (key.height * 0.65f).toInt()
    private fun incognitoIconGap(key: Key) = (incognitoIconSize(key) * 0.25f).toInt()

    private fun drawIncognitoOnSpacebar(key: Key, canvas: Canvas, textWidth: Float, iconReserve: Int) {
        val width = key.width; val height = key.height
        val icon = mIncognitoIcon ?: return
        if (textWidth > 0f) {
            // icon right before the language text, the pair is centered on the key
            val iconSize = incognitoIconSize(key)
            val iconX = ((width - textWidth - iconReserve) / 2f).toInt()
            val iconY = (height - iconSize) / 2
            icon.alpha = 255
            icon.setBounds(iconX, iconY, iconX + iconSize, iconY + iconSize)
        } else {
            // no language text: centered indicator, drawn as strong as the language text would be (the color already carries its alpha)
            val iconSize = incognitoIconSize(key)
            val iconX = (width - iconSize) / 2
            val iconY = (height - iconSize) / 2
            icon.alpha = 255
            icon.setBounds(iconX, iconY, iconX + iconSize, iconY + iconSize)
        }
        icon.draw(canvas)
        icon.alpha = 255
    }

    override fun deallocateMemory() { super.deallocateMemory(); dismissAllKeyPreviews(); mDrawingPreviewPlacerView.deallocateMemory() }

    companion object {
        private fun cancelAndStartAnimators(animatorToCancel: ObjectAnimator?, animatorToStart: ObjectAnimator?) {
            if (animatorToCancel == null || animatorToStart == null) return
            var startFraction = 0.0f
            if (animatorToCancel.isStarted) {
                animatorToCancel.cancel()
                startFraction = 1.0f - animatorToCancel.animatedFraction
            }
            val startTime = (animatorToStart.duration * startFraction).toLong()
            animatorToStart.start()
            animatorToStart.currentPlayTime = startTime
        }
    }
}
