package helium314.keyboard.keyboard

import android.graphics.PorterDuffColorFilter
import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.NinePatchDrawable
import android.os.Build
import android.text.TextUtils
import android.util.AttributeSet
import android.view.View
import android.view.WindowInsets
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.DrawableCompat
import helium314.keyboard.keyboard.emoji.EmojiPageKeyboardView
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.KeyDrawParams
import helium314.keyboard.keyboard.internal.KeyVisualAttributes
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.isEmoji
import helium314.keyboard.latin.common.StringUtils
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.settings.SettingsValues
import helium314.keyboard.latin.suggestions.MoreSuggestions
import helium314.keyboard.latin.suggestions.MoreSuggestionsView
import helium314.keyboard.latin.utils.TypefaceUtils
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

open class KeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = R.attr.keyboardViewStyle
) : View(context, attrs, defStyle) {

    private val mKeyVisualAttributes: KeyVisualAttributes?
    private val mDefaultKeyLabelFlags: Int
    private val mKeyHintLetterPadding: Float
    private val mKeyPopupHintLetter: String
    private val mKeyPopupHintLetterPadding: Float
    private val mKeyShiftedLetterHintPadding: Float
    private val mKeyTextShadowRadius: Float
    val verticalCorrection: Float
    private val mKeyBackground: Drawable
    private val mFunctionalKeyBackground: Drawable
    private val mActionKeyBackground: Drawable
    private val mSpacebarBackground: Drawable
    private val mEditModeKeyBackground: Drawable?
    private val mSpacebarIconWidthRatio: Float
    private val mKeyBackgroundPadding = Rect()
    private val mEditModeKeyBackgroundPadding = Rect()
    private val mColors = Settings.getValues().mColors
    protected var mSettingsValues: SettingsValues? = null
    private var mKeyScaleForText = 0f
    protected var mFontSizeMultiplier = 0f

    @Volatile private var mKeyboard: Keyboard? = null
    open val keyboard: Keyboard? get() = mKeyboard
    open val keyDrawParams: KeyDrawParams = KeyDrawParams()

    private val mKeyCustomBgColors = HashMap<Key, Int>()
    private var mInvalidateAllKeys = false
    private val mInvalidatedKeys = HashSet<Key>()
    private val mClipRect = Rect()
    private var mOffscreenBuffer: Bitmap? = null
    private var mShowsHints = false
    private val mFlickIcons = HashMap<String, FlickIcon?>()

    // The drawable belongs to this view. Reuse its filter until the tint or fade changes.
    private class FlickIcon(private val drawable: Drawable) {
        private var tint: Int? = null

        fun tinted(color: Int): Drawable {
            if (color != tint) {
                drawable.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
                tint = color
            }
            return drawable
        }
    }

    private val mKeyOutline = Outline()
    private var mIconScaleFactor = 1f
    private val mOffscreenCanvas = Canvas()
    private val mPaint = Paint()
    private val mFontMetrics = Paint.FontMetrics()
    protected var mTypeface: Typeface?
    protected val mEmojiTypeface: Typeface?

    private var mCachedHexPathWidth = 0f
    private var mCachedHexPathHeight = 0f
    private var mCachedHexVariant = -1
    private val mCachedHexPath = Path()

    private fun getHexPath(width: Float, height: Float, variant: Int): Path {
        if (width == mCachedHexPathWidth && height == mCachedHexPathHeight && variant == mCachedHexVariant) {
            return mCachedHexPath
        }
        mCachedHexPathWidth = width
        mCachedHexPathHeight = height
        mCachedHexVariant = variant
        mCachedHexPath.reset()

        val pad = resources.displayMetrics.density * 1.0f
        val left = pad
        val right = width - pad
        val top = pad
        val bottom = height - pad
        val hQuarter = (bottom - top) / 4f

        when (variant) {
            HexVariant.HALF_LEFT -> {
                // Flat left edge, pointy right vertices (Shift)
                mCachedHexPath.moveTo(left, top)
                mCachedHexPath.lineTo(right, top + hQuarter)
                mCachedHexPath.lineTo(right, bottom - hQuarter)
                mCachedHexPath.lineTo(left, bottom)
                mCachedHexPath.close()
            }
            HexVariant.HALF_RIGHT -> {
                // Pointy left vertices, flat right edge (Delete)
                mCachedHexPath.moveTo(right, top)
                mCachedHexPath.lineTo(left, top + hQuarter)
                mCachedHexPath.lineTo(left, bottom - hQuarter)
                mCachedHexPath.lineTo(right, bottom)
                mCachedHexPath.close()
            }
            else -> {
                // Full pointy-topped hexagon
                val cx = width / 2f
                mCachedHexPath.moveTo(cx, top)
                mCachedHexPath.lineTo(right, top + hQuarter)
                mCachedHexPath.lineTo(right, bottom - hQuarter)
                mCachedHexPath.lineTo(cx, bottom)
                mCachedHexPath.lineTo(left, bottom - hQuarter)
                mCachedHexPath.lineTo(left, top + hQuarter)
                mCachedHexPath.close()
            }
        }
        return mCachedHexPath
    }

    init {
        val keyboardViewAttr = context.obtainStyledAttributes(attrs, R.styleable.KeyboardView, defStyle, R.style.KeyboardView)
        mKeyBackground = when {
            this is MoreSuggestionsView -> mColors.selectAndColorDrawable(keyboardViewAttr, ColorType.MORE_SUGGESTIONS_WORD_BACKGROUND)
            this is PopupKeysKeyboardView -> mColors.selectAndColorDrawable(keyboardViewAttr, ColorType.POPUP_KEYS_BACKGROUND)
            else -> mColors.selectAndColorDrawable(keyboardViewAttr, ColorType.KEY_BACKGROUND)
        }
        mKeyBackground.getPadding(mKeyBackgroundPadding)
        mFunctionalKeyBackground = mColors.selectAndColorDrawable(keyboardViewAttr, ColorType.FUNCTIONAL_KEY_BACKGROUND)
        mSpacebarBackground = mColors.selectAndColorDrawable(keyboardViewAttr, ColorType.SPACE_BAR_BACKGROUND)
        mActionKeyBackground = if (this is PopupKeysKeyboardView) {
            mColors.selectAndColorDrawable(keyboardViewAttr, ColorType.ACTION_KEY_POPUP_KEYS_BACKGROUND)
        } else {
            mColors.selectAndColorDrawable(keyboardViewAttr, ColorType.ACTION_KEY_BACKGROUND)
        }

        mSpacebarIconWidthRatio = keyboardViewAttr.getFloat(R.styleable.KeyboardView_spacebarIconWidthRatio, 1.0f)
        mKeyHintLetterPadding = keyboardViewAttr.getDimension(R.styleable.KeyboardView_keyHintLetterPadding, 0.0f)
        mKeyPopupHintLetter = if (Settings.getValues().mShowsPopupHints) keyboardViewAttr.getString(R.styleable.KeyboardView_keyPopupHintLetter) ?: "" else ""
        mKeyPopupHintLetterPadding = keyboardViewAttr.getDimension(R.styleable.KeyboardView_keyPopupHintLetterPadding, 0.0f)
        mKeyShiftedLetterHintPadding = keyboardViewAttr.getDimension(R.styleable.KeyboardView_keyShiftedLetterHintPadding, 0.0f)
        mKeyTextShadowRadius = keyboardViewAttr.getFloat(R.styleable.KeyboardView_keyTextShadowRadius, -1.0f)
        verticalCorrection = keyboardViewAttr.getDimension(R.styleable.KeyboardView_verticalCorrection, 0.0f)
        keyboardViewAttr.recycle()

        val popupAttrs = context.obtainStyledAttributes(attrs, R.styleable.KeyboardView, R.attr.popupKeysKeyboardViewStyle, R.style.PopupKeysKeyboardView)
        // Holo popup keys have no fill, so the tint of the text editor keys would not show and their labels (contrasting to the tint) would sit on the keyboard background
        val editBg = if (mColors.themeStyle == KeyboardTheme.STYLE_HOLO) androidx.core.content.ContextCompat.getDrawable(context, R.drawable.btn_keyboard_key_popup_lxx_base)
            else popupAttrs.getDrawable(R.styleable.KeyboardView_keyBackground)
        mEditModeKeyBackground = editBg?.mutate()
        mEditModeKeyBackground?.getPadding(mEditModeKeyBackgroundPadding)
        popupAttrs.recycle()

        val keyAttr = context.obtainStyledAttributes(attrs, R.styleable.Keyboard_Key, defStyle, R.style.KeyboardView)
        mDefaultKeyLabelFlags = keyAttr.getInt(R.styleable.Keyboard_Key_keyLabelFlags, 0)
        mKeyVisualAttributes = KeyVisualAttributes.newInstance(keyAttr)
        keyAttr.recycle()

        mPaint.isAntiAlias = true
        mTypeface = Settings.getInstance().customTypeface
        mEmojiTypeface = Settings.getInstance().customEmojiTypeface
        fitsSystemWindows = true
    }

    
    open fun setHardwareAcceleratedDrawingEnabled(enabled: Boolean) {
        if (!enabled) return
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    val keyVisualAttribute: KeyVisualAttributes? get() = mKeyVisualAttributes
    protected fun updateKeyDrawParams(keyHeight: Int) { keyDrawParams.updateParams(keyHeight, mKeyVisualAttributes) }

    open fun setKeyboard(keyboard: Keyboard) {
        mFlickIcons.clear()
        mKeyCustomBgColors.clear()
        when (keyboard) {
            is MoreSuggestions -> mColors.setBackground(this, ColorType.MORE_SUGGESTIONS_BACKGROUND)
            is PopupKeysKeyboard -> mColors.setBackground(this, ColorType.POPUP_KEYS_BACKGROUND)
            else -> setBackgroundColor(Color.TRANSPARENT)
        }
        mKeyboard = keyboard
        val sv = Settings.getValues()
        mSettingsValues = sv
        // Compute text scale factor from the keyboard's height scale.
        // The standard Heliboard formula scales text with the square root of height scale
        // so text scales comfortably without blowing up or shrinking too fast.
        val floatingScale = helium314.keyboard.latin.utils.ResourceUtils.getFloatingKeyboardScale()
        val heightScale = sv.mKeyboardHeightScale * (if (floatingScale > 0.0f) floatingScale else 1.0f)
        mKeyScaleForText = sqrt(1f / heightScale.toDouble()).toFloat()
        val keyH = (keyboard.mMostCommonKeyHeight - keyboard.mVerticalGap).toFloat()
        val scaledKeyHeight = (keyH * mKeyScaleForText).toInt().coerceAtLeast(1)
        keyDrawParams.updateParams(scaledKeyHeight, mKeyVisualAttributes)
        keyDrawParams.updateParams(scaledKeyHeight, keyboard.mKeyVisualAttributes)
        invalidateAllKeys()
        if (isInLayout) post { requestLayout() } else requestLayout()
        
        mFontSizeMultiplier = if (keyboard.mId.mElementId == KeyboardId.ELEMENT_EMOJI_CATEGORY10) {
            sv.mFontSizeMultiplierEmoji * 0.55f
        } else {
            if (keyboard.mId.isEmojiKeyboard) (if (sv.mEmojiKeyFit) 1f else sv.mFontSizeMultiplierEmoji) else sv.mFontSizeMultiplier
        }
    }

    private fun isFloatingMode(): Boolean {
        return helium314.keyboard.latin.FloatingKeyboardManager.isFloatingMode(context)
    }

    override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) {
        if (isFloatingMode()) {
            super.setPadding(0, 0, 0, 0)
            return
        }
        super.setPadding(left, top, right, bottom)
    }

    override fun setPaddingRelative(start: Int, top: Int, end: Int, bottom: Int) {
        if (isFloatingMode()) {
            super.setPaddingRelative(0, 0, 0, 0)
            return
        }
        super.setPaddingRelative(start, top, end, bottom)
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (isFloatingMode()) {
            super.setPadding(0, 0, 0, 0)
            return insets
        }
        return super.onApplyWindowInsets(insets)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val kb = keyboard
        if (kb == null) { super.onMeasure(widthMeasureSpec, heightMeasureSpec); return }
        val floating = isFloatingMode()
        val padTop = if (floating) 0 else paddingTop
        val padBottom = if (floating) 0 else paddingBottom
        val padLeft = if (floating) 0 else paddingLeft
        val padRight = if (floating) 0 else paddingRight
        val h = kb.mOccupiedHeight + padTop + padBottom
        val w = kb.mOccupiedWidth + padLeft + padRight
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (canvas.isHardwareAccelerated) { onDrawKeyboard(canvas); return }
        if (mInvalidateAllKeys || mInvalidatedKeys.isNotEmpty() || mOffscreenBuffer == null) {
            if (maybeAllocateOffscreenBuffer()) {
                mInvalidateAllKeys = true
                mOffscreenCanvas.setBitmap(mOffscreenBuffer)
            }
            onDrawKeyboard(mOffscreenCanvas)
        }
        mOffscreenBuffer?.let { canvas.drawBitmap(it, 0f, 0f, null) }
    }

    private fun maybeAllocateOffscreenBuffer(): Boolean {
        val w = width; val h = height
        if (w == 0 || h == 0) return false
        val buffer = mOffscreenBuffer
        if (buffer != null && buffer.width == w && buffer.height == h) return false
        freeOffscreenBuffer()
        mOffscreenBuffer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        return true
    }

    private fun freeOffscreenBuffer() {
        mOffscreenCanvas.setBitmap(null)
        mOffscreenCanvas.setMatrix(null)
        mOffscreenBuffer?.recycle()
        mOffscreenBuffer = null
    }

    private fun onDrawKeyboard(canvas: Canvas) {
        val kb = keyboard ?: return
        val sv = Settings.getValues()
        mSettingsValues = sv
        mShowsHints = sv.mShowsHints
        val scale = sv.mKeyboardHeightScale
        val floatingScale = helium314.keyboard.latin.utils.ResourceUtils.getFloatingKeyboardScale()
        
        if (floatingScale > 0.0f) {
            // Derive icon scale from actual key dimensions instead of comparing widths
            val keyW = kb.mMostCommonKeyWidth.toFloat()
            val keyH = (kb.mMostCommonKeyHeight - kb.mVerticalGap).toFloat()
            val effectiveKeyScale = if (keyH > 0f && keyW > 0f)
                min(scale * floatingScale, keyW / keyH) else scale * floatingScale
            mIconScaleFactor = max(0.4f, min(effectiveKeyScale, 1.5f))
        } else {
            mIconScaleFactor = if (scale < 0.8f) scale + 0.2f else 1f
        }

        val paint = mPaint
        val background = background
        val drawAllKeys = mInvalidateAllKeys || mInvalidatedKeys.isEmpty()
        val isHardwareAccelerated = canvas.isHardwareAccelerated

        if (drawAllKeys || isHardwareAccelerated) {
            if (!isHardwareAccelerated && background != null) {
                canvas.drawColor(Color.BLACK, PorterDuff.Mode.CLEAR)
                background.draw(canvas)
            }
            for (key in kb.sortedKeys) onDrawKey(key, canvas, paint)
        } else {
            for (key in mInvalidatedKeys) {
                if (!kb.hasKey(key)) continue
                if (background != null) {
                    val x = key.x + paddingLeft
                    val y = key.y + paddingTop
                    mClipRect.set(x, y, x + key.width, y + key.height)
                    canvas.save()
                    canvas.clipRect(mClipRect)
                    canvas.drawColor(Color.BLACK, PorterDuff.Mode.CLEAR)
                    background.draw(canvas)
                    canvas.restore()
                }
                onDrawKey(key, canvas, paint)
            }
        }
        mInvalidatedKeys.clear()
        mInvalidateAllKeys = false
    }

    private fun onDrawKey(key: Key, canvas: Canvas, paint: Paint) {
        val keyDrawX = key.drawX + paddingLeft
        val keyDrawY = key.y + paddingTop
        canvas.translate(keyDrawX.toFloat(), keyDrawY.toFloat())

        val attr = key.visualAttributes
        val params = keyDrawParams.mayCloneAndUpdateParams((key.height * mKeyScaleForText).toInt(), attr)
        params.mAnimAlpha = Constants.Color.ALPHA_OPAQUE

        if (!key.isSpacer) {
            val background = key.selectBackgroundDrawable(mKeyBackground, mFunctionalKeyBackground, mSpacebarBackground, mActionKeyBackground)
            onDrawKeyBackground(key, canvas, background)
        }
        onDrawKeyTopVisuals(key, canvas, paint, params)
        canvas.translate(-keyDrawX.toFloat(), -keyDrawY.toFloat())
    }

    protected open fun onDrawKeyBackground(key: Key, canvas: Canvas, background: Drawable) {
        val isHex = keyboard?.isHexagonal == true
        val isWideSpacebar = (key.code == Constants.CODE_SPACE || key.backgroundType == Key.BACKGROUND_TYPE_SPACEBAR) && key.drawWidth > key.height * 1.4f
        val isHexKey = isHex && !key.isSpacer && !isWideSpacebar
        if (isHexKey) {
            val width = key.drawWidth.toFloat()
            val height = key.height.toFloat()
            val hexPath = getHexPath(width, height, key.hexVariant)

            val isActionKey = key.hasActionKeyBackground() || key.code == Constants.CODE_ENTER
            val isSpaceKey = key.code == Constants.CODE_SPACE || key.backgroundType == Key.BACKGROUND_TYPE_SPACEBAR
            val isFunctional = isHexFunctionalKey(key)

            val baseBg = mColors.get(ColorType.KEY_BACKGROUND)

            val bgColor = when {
                key.isPressed -> mColors.getPressedColor(if (isActionKey) ColorType.ACTION_KEY_BACKGROUND else if (isFunctional) ColorType.FUNCTIONAL_KEY_BACKGROUND else ColorType.KEY_BACKGROUND)
                isActionKey -> mColors.get(ColorType.ACTION_KEY_BACKGROUND)
                isSpaceKey -> {
                    val isDarkTheme = ColorUtils.calculateLuminance(baseBg) < 0.5
                    val spaceBlendColor = if (isDarkTheme) Color.WHITE else Color.BLACK
                    val spaceBlendRatio = if (isDarkTheme) 0.12f else 0.08f
                    ColorUtils.blendARGB(baseBg, spaceBlendColor, spaceBlendRatio) // Subtle elevated gray for twin spacebars
                }
                isFunctional -> mColors.get(ColorType.FUNCTIONAL_KEY_BACKGROUND)
                else -> baseBg
            }

            mPaint.color = bgColor
            mPaint.style = Paint.Style.FILL
            canvas.drawPath(hexPath, mPaint)

            if (mColors.hasKeyBorders) {
                val borderColor = ColorUtils.setAlphaComponent(mColors.get(ColorType.KEY_TEXT), 45)
                mPaint.color = borderColor
                mPaint.style = Paint.Style.STROKE
                mPaint.strokeWidth = resources.displayMetrics.density * 1.2f
                canvas.drawPath(hexPath, mPaint)
                mPaint.style = Paint.Style.FILL
            }
            return
        }

        var customColor = 0
        val isTextEditMode = KeyboardActionListenerImpl.sPersistentTextEditModeActive || (keyboard?.mId?.mElementId == KeyboardId.ELEMENT_TEXT_EDIT)
        if (isTextEditMode) {
            customColor = when (key.code) {
                -131, -132, -7, -9 -> mColors.get(ColorType.EDIT_MODE_DELETE_BACKGROUND)
                -35, -34, -306, -32, -31, -33 -> mColors.get(ColorType.EDIT_MODE_FUNC_BACKGROUND)
                -201 -> mColors.get(ColorType.EDIT_MODE_ALPHA_BACKGROUND)
                -23, -24, -21, -22, 32 -> mColors.get(ColorType.EDIT_MODE_NAV_BACKGROUND)
                -25, -26, -27, -28, -10015, -10016 -> mColors.get(ColorType.EDIT_MODE_JUMP_BACKGROUND)
                else -> if (key.hasActionKeyBackground()) mColors.get(ColorType.ACTION_KEY_BACKGROUND) else 0
            }
        } else if (key.hasActionKeyBackground()) {
            customColor = if (key.isPressed) mColors.getPressedColor(ColorType.ACTION_KEY_BACKGROUND) else mColors.get(ColorType.ACTION_KEY_BACKGROUND)
        } else if (this is PopupKeysKeyboardView && key.isPressed) {
            val pressedType = if (key.hasActionKeyBackground()) ColorType.ACTION_KEY_POPUP_KEYS_BACKGROUND else ColorType.POPUP_KEYS_BACKGROUND
            customColor = mColors.getPressedColor(pressedType)
        } else if (key.isPressed) {
            val pressedType = when {
                key.hasFunctionalBackground() -> ColorType.FUNCTIONAL_KEY_BACKGROUND
                key.backgroundType == Key.BACKGROUND_TYPE_SPACEBAR -> ColorType.SPACE_BAR_BACKGROUND
                else -> ColorType.KEY_BACKGROUND
            }
            customColor = mColors.getPressedColor(pressedType)
        }

        val editBg = if (isTextEditMode) mEditModeKeyBackground else null
        val drawBackground = if (customColor != 0 && editBg != null) editBg else background
        val padding = if (customColor != 0 && editBg != null) mEditModeKeyBackgroundPadding else mKeyBackgroundPadding

        val keyWidth = key.drawWidth
        val keyHeight = key.height
        val bgWidth: Int; val bgHeight: Int; val bgX: Int; val bgY: Int
        
        if (key.needsToKeepBackgroundAspectRatio(mDefaultKeyLabelFlags) && !isTextEditMode && !key.hasCustomActionLabel()) {
            bgWidth = (drawBackground.intrinsicWidth * mIconScaleFactor).toInt()
            bgHeight = (drawBackground.intrinsicHeight * mIconScaleFactor).toInt()
            bgX = (keyWidth - bgWidth) / 2
            bgY = (keyHeight - bgHeight) / 2
        } else if (!mColors.hasKeyBorders && key.backgroundType == Key.BACKGROUND_TYPE_SPACEBAR) {
            val verticalInset = (keyHeight * 0.16f).toInt()
            bgWidth = keyWidth + padding.left + padding.right
            bgHeight = max(1, keyHeight + padding.top + padding.bottom - (verticalInset * 2))
            bgY = -padding.top + verticalInset
            bgX = -padding.left
        } else {
            bgWidth = keyWidth + padding.left + padding.right
            bgHeight = keyHeight + padding.top + padding.bottom
            bgY = -padding.top
            bgX = -padding.left
        }
        
        if (mColors.hasKeyBorders) {
            val sv = mSettingsValues ?: Settings.getValues()
            val radiusDp = when {
                key.hasActionKeyBackground() -> sv.mKeyBorderRadiusAction
                key.hasFunctionalBackground() -> sv.mKeyBorderRadiusFunctional
                else -> sv.mKeyBorderRadius
            }
            val isDefault = radiusDp < 0f || when {
                key.hasActionKeyBackground() -> radiusDp == Defaults.PREF_KEY_BORDER_RADIUS_ACTION
                key.hasFunctionalBackground() -> radiusDp == Defaults.PREF_KEY_BORDER_RADIUS_FUNCTIONAL
                else -> radiusDp == Defaults.PREF_KEY_BORDER_RADIUS
            }
            if (!isDefault) {
                val radiusPx = radiusDp * resources.displayMetrics.density
                mColors.applyKeyBorderRadius(drawBackground, radiusPx)
            }
        }

        drawBackground.setBounds(0, 0, bgWidth, bgHeight)
        canvas.translate(bgX.toFloat(), bgY.toFloat())
        
        val isSelected = (key.code == KeyCode.SHIFT && key.isLocked) || (key.code == KeyCode.TOGGLE_SELECTION_MODE && KeyboardActionListenerImpl.sPersistentSelectionModeActive
                && key.iconName != KeyboardIconsSet.NAME_SHIFT_KEY) // a shift icon shows it like the main keyboard does
        var hasCustomTint = false
        
        if (customColor != 0) {
            DrawableCompat.setTint(drawBackground, customColor)
            mKeyCustomBgColors[key] = customColor
            hasCustomTint = true
        }
        if (isSelected) drawBackground.setColorFilter(Color.argb(0x80, 0, 0, 0), PorterDuff.Mode.SRC_ATOP)
        
        drawBackground.draw(canvas)
        
        if (isSelected) drawBackground.clearColorFilter()
        if (hasCustomTint) {
            if (drawBackground === background) {
                val originalType = when {
                    this is MoreSuggestionsView -> ColorType.MORE_SUGGESTIONS_WORD_BACKGROUND
                    this is PopupKeysKeyboardView -> if (key.hasActionKeyBackground()) ColorType.ACTION_KEY_POPUP_KEYS_BACKGROUND else ColorType.POPUP_KEYS_BACKGROUND
                    key.hasActionKeyBackground() -> ColorType.ACTION_KEY_BACKGROUND
                    key.hasFunctionalBackground() -> ColorType.FUNCTIONAL_KEY_BACKGROUND
                    key.backgroundType == Key.BACKGROUND_TYPE_SPACEBAR -> ColorType.SPACE_BAR_BACKGROUND
                    else -> ColorType.KEY_BACKGROUND
                }
                mColors.setColor(background, originalType)
            } else {
                DrawableCompat.setTintList(drawBackground, null)
            }
        }
        canvas.translate(-bgX.toFloat(), -bgY.toFloat())
    }

    protected open fun onDrawKeyTopVisuals(key: Key, canvas: Canvas, paint: Paint, params: KeyDrawParams) {
        paint.style = Paint.Style.FILL
        val keyWidth = key.drawWidth
        val keyHeight = key.height
        val centerX = keyWidth * 0.5f
        val centerY = keyHeight * 0.5f

        val kb = keyboard
        val showShifted = key.code == KeyCode.TOGGLE_SELECTION_MODE && key.iconName == KeyboardIconsSet.NAME_SHIFT_KEY
                && KeyboardActionListenerImpl.sPersistentSelectionModeActive
        val icon = kb?.let {
            if (showShifted) it.mIconsSet.getIconDrawable(KeyboardIconsSet.NAME_SHIFT_KEY_SHIFTED)?.apply { alpha = params.mAnimAlpha }
            else key.getIcon(it.mIconsSet, params.mAnimAlpha)
        }
        var labelX = centerX
        var labelBaseline = centerY
        val isHexSpace = keyboard?.isHexagonal == true && (key.code == Constants.CODE_SPACE || key.backgroundType == Key.BACKGROUND_TYPE_SPACEBAR) && key.drawWidth <= key.height * 1.4f
        val label = if (isHexSpace) null else key.label
        
        if (label != null) {
            val sv = mSettingsValues ?: Settings.getValues()
            val isEmojiKey = isEmoji(label) || (this is EmojiPageKeyboardView && keyboard?.mId?.mElementId != KeyboardId.ELEMENT_EMOJI_CATEGORY10 && keyboard?.mId?.mElementId != KeyboardId.ELEMENT_EMOJI_CATEGORY11)
            val typeface = if (mEmojiTypeface != null && isEmojiKey) mEmojiTypeface else mTypeface
            paint.typeface = typeface ?: key.selectTypeface(params)
            val isEmoticonInEmojiKeyboard = this is EmojiPageKeyboardView && keyboard?.mId?.mElementId == KeyboardId.ELEMENT_EMOJI_CATEGORY10
            val fontMultiplier = if (isEmoticonInEmojiKeyboard) {
                sv.mFontSizeMultiplierEmoji * 0.55f
            } else {
                mFontSizeMultiplier
            }
            paint.textSize = key.selectTextSize(params) * fontMultiplier
            // keep the choices around the letter readable in low rows, e.g. in landscape
            if (key.flicks != null && mShowsHints && label.length == 1) paint.textSize = min(paint.textSize, keyHeight * 0.52f)
            // Floating keyboard only (narrow keys), and only for multi-character labels such as "123".
            // Single-character labels must keep the uniform font size: fitting them per key would make
            // wide glyphs (w, m, ш, щ) smaller than the other letters in the same row.
            if (helium314.keyboard.latin.utils.ResourceUtils.getFloatingKeyboardScale() > 0.0f
                && label.codePointCount(0, label.length) > 1) {
                val maxLabelWidth = if (mShowsHints && key.hintLabel != null) {
                    // Centered label right edge must not cross into the top-right hint area.
                    val estimatedHintWidth = TypefaceUtils.getStringWidth(key.hintLabel!!, paint) * sv.mSecondaryFontScale * 0.55f
                    (keyWidth - 2f * (mKeyHintLetterPadding + estimatedHintWidth)).coerceIn(keyWidth * 0.50f, keyWidth * 0.85f)
                } else {
                    keyWidth * 0.85f
                }
                val textWidth = TypefaceUtils.getStringWidth(label, paint)
                if (textWidth > maxLabelWidth && textWidth > 0f) {
                    paint.textSize = paint.textSize * (maxLabelWidth / textWidth)
                }
            }
            val labelCharHeight = TypefaceUtils.getReferenceCharHeight(paint)
            val labelCharWidth = TypefaceUtils.getReferenceCharWidth(paint)
            labelBaseline = centerY + labelCharHeight / 2.0f

            if (key.isAlignLabelOffCenter() && mShowsHints) {
                labelX = max(0f, centerX + params.mLabelOffCenterRatio * labelCharWidth)
                paint.textAlign = Paint.Align.LEFT
            } else {
                labelX = centerX
                paint.textAlign = Paint.Align.CENTER
            }
            
            // an emoji wider than its key (a joined one that the font splits) must not spill into the next key
            val shrinkEmoji = isEmojiKey && (sv.mEmojiKeyFit || TypefaceUtils.getStringWidth(label, paint) > keyWidth)
            if (key.needsAutoXScale() || shrinkEmoji || isEmoticonInEmojiKeyboard) {
                val width = if (key.needsToKeepBackgroundAspectRatio(mDefaultKeyLabelFlags) && !(KeyboardActionListenerImpl.sPersistentTextEditModeActive || (kb != null && kb.mId.mElementId == KeyboardId.ELEMENT_TEXT_EDIT))) {
                    val bg = key.selectBackgroundDrawable(mKeyBackground, mFunctionalKeyBackground, mSpacebarBackground, mActionKeyBackground)
                    min(bg.bounds.bottom, bg.bounds.right)
                } else keyWidth
                val ratio = min(1.0f, (width * 0.90f) / TypefaceUtils.getStringWidth(label, paint))
                if (key.needsAutoScale() || shrinkEmoji || isEmoticonInEmojiKeyboard) {
                    paint.textSize = paint.textSize * ratio
                } else {
                    paint.textScaleX = ratio
                }
            }

            // Emoji glyphs are taller than the reference char and fitting above is by width only, so a glyph could
            // reach into the next row and get cut when that row's keys are redrawn. Fit and center by real bounds.
            if (isEmojiKey && this is EmojiPageKeyboardView && !isEmoticonInEmojiKeyboard) {
                val bounds = android.graphics.Rect()
                paint.getTextBounds(label, 0, label.length, bounds)
                val maxHeight = keyHeight * 0.9f
                if (bounds.height() > maxHeight) {
                    paint.textSize = paint.textSize * (maxHeight / bounds.height())
                    paint.getTextBounds(label, 0, label.length, bounds)
                }
                if (bounds.height() > 0) labelBaseline = centerY - bounds.exactCenterY()
            }

            if (key.isEnabled) {
                val isTextEditMode = KeyboardActionListenerImpl.sPersistentTextEditModeActive || (keyboard?.mId?.mElementId == KeyboardId.ELEMENT_TEXT_EDIT)
                val customBgColor = mKeyCustomBgColors[key]
                if (customBgColor != null && isTextEditMode) {
                    paint.color = getContrastingColor(customBgColor)
                } else if (isEmoji(label)) {
                    paint.color = key.selectTextColor(params) or 0xFF000000.toInt()
                } else if (key.hasActionKeyBackground() || (keyboard?.isHexagonal == true && key.code == Constants.CODE_ENTER)) {
                    paint.color = mColors.get(ColorType.ACTION_KEY_ICON)
                } else if (this is EmojiPageKeyboardView) {
                    paint.color = mColors.get(ColorType.EMOJI_KEY_TEXT)
                } else if (this is PopupKeysKeyboardView) {
                    if (key.isPressed) {
                        val pressedBgColor = mColors.getPressedColor(if (key.hasActionKeyBackground()) ColorType.ACTION_KEY_POPUP_KEYS_BACKGROUND else ColorType.POPUP_KEYS_BACKGROUND)
                        paint.color = getContrastingColor(pressedBgColor)
                    } else {
                        paint.color = mColors.get(ColorType.POPUP_KEY_TEXT)
                    }
                } else {
                    val textColor = key.selectTextColor(params)
                    val hexBg = getHexFunctionalBgColor(key)
                    paint.color = if (hexBg != null && hasLowContrast(textColor, hexBg)) getContrastingColor(hexBg) else textColor
                }
                if (mKeyTextShadowRadius > 0.0f) paint.setShadowLayer(mKeyTextShadowRadius, 0.0f, 0.0f, params.mTextShadowColor) else paint.clearShadowLayer()
            } else {
                paint.color = Color.TRANSPARENT
                paint.clearShadowLayer()
            }
            blendAlpha(paint, params.mAnimAlpha)
            canvas.drawText(label, 0, label.length, labelX, labelBaseline, paint)
            paint.clearShadowLayer()
            paint.textScaleX = 1.0f
        }

        val flicks = if (key.flicks == null || kb == null) null else KeyFlick.allOf(key, kb)
        val hintLabel = key.hintLabel
        if (hintLabel != null && mShowsHints && flicks == null) {
            val sv = mSettingsValues ?: Settings.getValues()
            paint.textSize = key.selectHintTextSize(params) * sv.mSecondaryFontScale
            if (helium314.keyboard.latin.utils.ResourceUtils.getFloatingKeyboardScale() > 0.0f
                && hintLabel.codePointCount(0, hintLabel.length) > 1) {
                val maxHintWidth = keyWidth * 0.45f
                val hintTextWidth = TypefaceUtils.getStringWidth(hintLabel, paint)
                if (hintTextWidth > maxHintWidth && hintTextWidth > 0f) {
                    paint.textSize = paint.textSize * (maxHintWidth / hintTextWidth)
                }
            }
            paint.color = key.selectHintTextColor(params)
            val typeface = if (mEmojiTypeface != null && isEmoji(hintLabel)) mEmojiTypeface else mTypeface
            paint.typeface = typeface ?: Typeface.DEFAULT_BOLD
            blendAlpha(paint, params.mAnimAlpha)
            val labelCharHeight = TypefaceUtils.getReferenceCharHeight(paint)
            val labelCharWidth = TypefaceUtils.getReferenceCharWidth(paint)
            val isFunctionalKeyAndRoundedStyle = mColors.themeStyle == helium314.keyboard.keyboard.KeyboardTheme.STYLE_ROUNDED && key.hasFunctionalBackground()
            val hintX: Float; val hintBaseline: Float
            
            if (key.hasHintLabel()) {
                hintX = labelX + params.mHintLabelOffCenterRatio * labelCharWidth
                hintBaseline = if (key.isAlignHintLabelToBottom(mDefaultKeyLabelFlags)) labelBaseline else centerY + labelCharHeight / 2.0f
                paint.textAlign = Paint.Align.LEFT
                val ratio = min(1.0f, (keyWidth - hintX) * 0.95f / TypefaceUtils.getStringWidth(hintLabel, paint))
                paint.textSize = paint.textSize * ratio
            } else if (key.hasShiftedLetterHint()) {
                hintX = keyWidth - mKeyShiftedLetterHintPadding - labelCharWidth / 2.0f
                paint.getFontMetrics(mFontMetrics)
                hintBaseline = -mFontMetrics.top
                paint.textAlign = Paint.Align.CENTER
            } else {
                val hintDigitWidth = TypefaceUtils.getReferenceDigitWidth(paint)
                val hintLabelWidth = TypefaceUtils.getStringWidth(hintLabel, paint)
                hintBaseline = -paint.ascent()
                val isPeriodKey = key.code == Constants.CODE_PERIOD || key.label == "."
                hintX = if (isPeriodKey) {
                    centerX
                } else if (isFunctionalKeyAndRoundedStyle) {
                    keyWidth - hintBaseline
                } else {
                    keyWidth - mKeyHintLetterPadding - max(hintDigitWidth, hintLabelWidth) / 2.0f
                }
                paint.textAlign = Paint.Align.CENTER
            }
            val adjustmentY = if (isFunctionalKeyAndRoundedStyle) hintBaseline * 0.5f else params.mHintLabelVerticalAdjustment * labelCharHeight
            canvas.drawText(hintLabel, 0, hintLabel.length, hintX, hintBaseline + adjustmentY, paint)
        }

        if (label == null && icon != null) {
            val iconScale = if (key.flicks == null || !mShowsHints) mIconScaleFactor
                else min(mIconScaleFactor, 0.55f * keyHeight / max(1, icon.intrinsicHeight))
            val iconWidth = if (key.code == Constants.CODE_SPACE && icon is NinePatchDrawable) (keyWidth * mSpacebarIconWidthRatio * iconScale).toInt() else (min(icon.intrinsicWidth, keyWidth) * iconScale).toInt()
            val iconHeight = (icon.intrinsicHeight * iconScale).toInt()
            val iconY = if (key.isAlignIconToBottom()) keyHeight - iconHeight else (keyHeight - iconHeight) / 2
            val iconX = (keyWidth - iconWidth) / 2
            setKeyIconColor(key, icon, kb)
            drawIcon(canvas, icon, iconX, iconY, iconWidth, iconHeight)
        }

        if (flicks != null) {
            if (mShowsHints || key.activeFlick != null) drawFlicks(key, flicks, canvas, paint, params)
        } else if (key.hasPopupHint() && key.popupKeys != null) drawKeyPopupHint(key, canvas, paint, params)
        if (kb?.mId?.mElementId == KeyboardId.ELEMENT_TEXT_EDIT && key.popupKeys != null && this !is PopupKeysKeyboardView
            && context.prefs().getBoolean(Settings.PREF_TOOLBAR_LONG_PRESS_HINT, Defaults.PREF_TOOLBAR_LONG_PRESS_HINT))
            drawLongPressBar(key, canvas, paint)
    }

    /** Draws what the flicks of the key do around its label, the one the finger is making now is larger. */
    private fun drawFlicks(key: Key, flicks: List<KeyFlick?>, canvas: Canvas, paint: Paint, params: KeyDrawParams) {
        val active = key.activeFlick
        val capitalDirection = KeyFlick.capitalDirection((mSettingsValues ?: Settings.getValues()).mFlickDownSymbols)
        val hexBg = getHexFunctionalBgColor(key)
        val baseColor = mColors.get(when {
            key.hasActionKeyBackground() -> ColorType.ACTION_KEY_ICON
            key.hasFunctionalBackground() -> ColorType.FUNCTIONAL_KEY_TEXT
            else -> ColorType.KEY_TEXT
        }).let { if (hexBg != null && hasLowContrast(it, hexBg)) getContrastingColor(hexBg) else it }
        val normalSize = min(params.mHintLetterSize * (mSettingsValues ?: Settings.getValues()).mSecondaryFontScale, min(key.drawWidth, key.height) / 4f)
        val cornerInset = getKeyCornerRadius(key) * 0.3f
        paint.typeface = mTypeface ?: Typeface.DEFAULT_BOLD
        paint.textAlign = Paint.Align.CENTER
        val hints = mColors.flickLabels?.forKey(key.isPressed)
        val hintAlpha = (params.mAnimAlpha * 0.6f).toInt()
        for (i in flicks.indices) {
            val flick = flicks[i] ?: continue
            val direction = FlickDirection.entries[i]
            val isActive = flick == active
            // a capital needs no hint, it is not set by the layout
            if (!isActive && (!mShowsHints || direction == capitalDirection && key.flicks?.get(i) == null)) continue
            val size = if (isActive) normalSize * 1.25f else normalSize
            val label = flick.label
            val tint = if (isActive) null else hints?.color(label)
            val alpha = when {
                isActive -> params.mAnimAlpha
                tint != null -> Color.alpha(tint) * params.mAnimAlpha / Constants.Color.ALPHA_OPAQUE
                else -> hintAlpha
            }
            paint.color = ColorUtils.setAlphaComponent(tint ?: baseColor, alpha)
            var halfWidth = size / 2f
            if (label != null) {
                paint.textSize = size
                paint.textSize = size * min(0.9f, key.drawWidth * 0.28f / TypefaceUtils.getStringWidth(label, paint))
                halfWidth = TypefaceUtils.getStringWidth(label, paint) / 2f
            }
            val inset = size * 0.15f + if (direction.dx != 0f && direction.dy != 0f) cornerInset else 0f
            val x = key.drawWidth / 2f + direction.dx.compareTo(0f) * (key.drawWidth / 2f - halfWidth - inset)
            val y = key.height / 2f + direction.dy.compareTo(0f) * (key.height / 2f - size / 2f - inset)
            if (label != null) {
                canvas.drawText(label, x, y - (paint.ascent() + paint.descent()) / 2f, paint)
            } else {
                val name = flick.icon ?: continue
                val icon = mFlickIcons.getOrPut(name) { newFlickIcon(name)?.let(::FlickIcon) } ?: continue
                drawIcon(canvas, icon.tinted(paint.color), (x - size / 2f).toInt(), (y - size / 2f).toInt(),
                    size.toInt(), size.toInt())
            }
        }
    }

    /** The radius the background of the [key] was just drawn with, including the one set by the user. */
    private fun getKeyCornerRadius(key: Key): Float {
        val max = min(key.drawWidth, key.height) / 2f
        val isFunctional = key.hasFunctionalBackground() || key.hasActionKeyBackground()
        if (keyboard?.isHexagonal == true) return max
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N)
            return if (isFunctional && mColors.themeStyle == KeyboardTheme.STYLE_ROUNDED) max else 0f
        mKeyOutline.setEmpty()
        key.selectBackgroundDrawable(mKeyBackground, mFunctionalKeyBackground, mSpacebarBackground, mActionKeyBackground).getOutline(mKeyOutline)
        return mKeyOutline.radius.coerceIn(0f, max)
    }

    /** A copy, because the icon set is shared with popups and other keys that color their icons differently. */
    protected fun newFlickIcon(name: String?): Drawable? {
        val icon = keyboard?.mIconsSet?.getIconDrawable(name) ?: return null
        return icon.constantState?.newDrawable(resources)?.mutate()?.apply { bounds = icon.copyBounds() }
    }

    /** The long-press bar of the toolbar keys, at the bottom of the key */
    private fun drawLongPressBar(key: Key, canvas: Canvas, paint: Paint) {
        val density = resources.displayMetrics.density
        val width = 14 * density
        val height = 2.5f * density
        val left = (key.drawWidth - width) / 2
        val bottom = key.height - 6 * density
        // the toolbar's accent color does not show on a functional key, which may have that color
        val color = mColors.get(if (key.hasFunctionalBackground()) ColorType.KEY_BACKGROUND else ColorType.CLIPBOARD_PIN)
        paint.color = (color and 0x00FFFFFF) or ((Color.alpha(color) / 3) shl 24)
        canvas.drawRoundRect(left, bottom - height, left + width, bottom, height / 2, height / 2, paint)
    }

    protected open fun drawKeyPopupHint(key: Key, canvas: Canvas, paint: Paint, params: KeyDrawParams) {
        if (TextUtils.isEmpty(mKeyPopupHintLetter)) return
        val keyWidth = key.drawWidth
        val keyHeight = key.height
        val labelCharWidth = TypefaceUtils.getReferenceCharWidth(paint)
        val hintBaseline = paint.ascent()
        paint.typeface = params.mTypeface
        paint.textSize = params.mHintLetterSize.toFloat()
        paint.color = params.mHintLabelColor
        paint.textAlign = Paint.Align.CENTER
        val hintX = if (mColors.themeStyle == helium314.keyboard.keyboard.KeyboardTheme.STYLE_ROUNDED) {
            if (key.backgroundType == Key.BACKGROUND_TYPE_SPACEBAR) keyWidth + hintBaseline + labelCharWidth * 0.1f
            else if (key.hasFunctionalBackground() || key.hasActionKeyBackground()) keyWidth / 2.0f
            else keyWidth - mKeyHintLetterPadding - labelCharWidth / 2.0f
        } else {
            keyWidth - mKeyHintLetterPadding - TypefaceUtils.getReferenceCharWidth(paint) / 2.0f
        }
        val hintY = keyHeight - mKeyPopupHintLetterPadding
        canvas.drawText(mKeyPopupHintLetter, hintX, hintY, paint)
    }

    protected fun drawIcon(canvas: Canvas, icon: Drawable, x: Int, y: Int, width: Int, height: Int) {
        canvas.translate(x.toFloat(), y.toFloat())
        icon.setBounds(0, 0, width, height)
        icon.draw(canvas)
        canvas.translate(-x.toFloat(), -y.toFloat())
    }

    fun newLabelPaint(key: Key?): Paint {
        val paint = Paint()
        paint.isAntiAlias = true
        if (key == null) {
            paint.typeface = keyDrawParams.mTypeface
            paint.textSize = keyDrawParams.mLetterSize.toFloat()
        } else {
            paint.color = key.selectTextColor(keyDrawParams)
            paint.typeface = key.selectTypeface(keyDrawParams)
            paint.textSize = key.selectTextSize(keyDrawParams) * mFontSizeMultiplier
        }
        return paint
    }

    fun invalidateAllKeys() {
        mInvalidatedKeys.clear()
        mInvalidateAllKeys = true
        invalidate()
    }

    fun invalidateKey(key: Key?) {
        if (mInvalidateAllKeys || key == null) return
        mInvalidatedKeys.add(key)
        val x = key.x + paddingLeft
        val y = key.y + paddingTop
        invalidate(x, y, x + key.width, y + key.height)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        freeOffscreenBuffer()
    }

    open fun deallocateMemory() { freeOffscreenBuffer() }

    private fun isHexFunctionalKey(key: Key) =
        key.hasFunctionalBackground() || key.isShift() || key.isModifier() || key.code == KeyCode.DELETE || key.code == KeyCode.SYMBOL_ALPHA

    /** Fill color of a functional hex key, which hex draws even when the theme has no key borders. */
    private fun getHexFunctionalBgColor(key: Key): Int? {
        if (keyboard?.isHexagonal != true || this is PopupKeysKeyboardView) return null
        if (key.hasActionKeyBackground() || key.code == Constants.CODE_ENTER) return null
        if (key.code == Constants.CODE_SPACE || key.backgroundType == Key.BACKGROUND_TYPE_SPACEBAR) return null
        if (!isHexFunctionalKey(key)) return null
        return if (key.isPressed) mColors.getPressedColor(ColorType.FUNCTIONAL_KEY_BACKGROUND)
            else mColors.get(ColorType.FUNCTIONAL_KEY_BACKGROUND)
    }

    private fun hasLowContrast(fgColor: Int, bgColor: Int): Boolean {
        val compositeBg = getCompositeColor(bgColor, mColors.get(ColorType.MAIN_BACKGROUND))
        return ColorUtils.calculateContrast(getCompositeColor(fgColor, compositeBg), compositeBg) < 4.5
    }

    private fun getContrastingColor(bgColor: Int): Int {
        val baseBg = mColors.get(ColorType.MAIN_BACKGROUND)
        val compositeBg = getCompositeColor(bgColor, baseBg)
        val Lbg = ColorUtils.calculateLuminance(compositeBg)
        val Lwhite = 0.95; val Lblack = 0.015
        val ratioWhite = if (Lbg > Lwhite) (Lbg + 0.05) / (Lwhite + 0.05) else (Lwhite + 0.05) / (Lbg + 0.05)
        val ratioBlack = if (Lbg > Lblack) (Lbg + 0.05) / (Lblack + 0.05) else (Lblack + 0.05) / (Lbg + 0.05)
        return if (ratioWhite > ratioBlack) 0xFFFAFAFA.toInt() else 0xFF222222.toInt()
    }

    private fun getCompositeColor(srcColor: Int, dstColor: Int): Int {
        val alpha = (srcColor ushr 24) and 0xFF
        if (alpha == 0xFF) return srcColor
        if (alpha == 0x00) return dstColor or 0xFF000000.toInt() // result is used as an opaque contrast background
        val fAlpha = alpha / 255f
        val srcR = (srcColor ushr 16) and 0xFF; val srcG = (srcColor ushr 8) and 0xFF; val srcB = srcColor and 0xFF
        val dstR = (dstColor ushr 16) and 0xFF; val dstG = (dstColor ushr 8) and 0xFF; val dstB = dstColor and 0xFF
        val r = (srcR * fAlpha + dstR * (1 - fAlpha)).roundToInt()
        val g = (srcG * fAlpha + dstG * (1 - fAlpha)).roundToInt()
        val b = (srcB * fAlpha + dstB * (1 - fAlpha)).roundToInt()
        return 0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
    }

    private fun setKeyIconColor(key: Key, icon: Drawable, keyboard: Keyboard?) {
        val isTextEditMode = KeyboardActionListenerImpl.sPersistentTextEditModeActive || (keyboard?.mId?.mElementId == KeyboardId.ELEMENT_TEXT_EDIT)
        val customBgColor = mKeyCustomBgColors[key]
        val hexBg = getHexFunctionalBgColor(key)
        if (customBgColor != null && isTextEditMode) {
            DrawableCompat.setTintList(icon, null)
            icon.setColorFilter(getContrastingColor(customBgColor), PorterDuff.Mode.SRC_IN)
        } else if (key.hasActionKeyBackground() || (keyboard?.isHexagonal == true && key.code == Constants.CODE_ENTER)) {
            mColors.setColor(icon, ColorType.ACTION_KEY_ICON)
        } else if (hexBg != null && hasLowContrast(mColors.get(ColorType.KEY_ICON), hexBg)) {
            DrawableCompat.setTintList(icon, null)
            icon.setColorFilter(getContrastingColor(hexBg), PorterDuff.Mode.SRC_IN)
        } else if (key.isShift() && keyboard != null) {
            if (keyboard.mId.mElementId == KeyboardId.ELEMENT_ALPHABET_MANUAL_SHIFTED || keyboard.mId.mElementId == KeyboardId.ELEMENT_ALPHABET_SHIFT_LOCKED || keyboard.mId.mElementId == KeyboardId.ELEMENT_ALPHABET_AUTOMATIC_SHIFTED || keyboard.mId.mElementId == KeyboardId.ELEMENT_ALPHABET_SHIFT_LOCK_SHIFTED)
                mColors.setColor(icon, ColorType.SHIFT_KEY_ICON)
            else mColors.setColor(icon, ColorType.KEY_ICON)
        } else if (this is PopupKeysKeyboardView) {
            if (key.isPressed) {
                val pressedBgColor = mColors.getPressedColor(if (key.hasActionKeyBackground()) ColorType.ACTION_KEY_POPUP_KEYS_BACKGROUND else ColorType.POPUP_KEYS_BACKGROUND)
                DrawableCompat.setTintList(icon, null)
                icon.setColorFilter(getContrastingColor(pressedBgColor), PorterDuff.Mode.SRC_IN)
            } else {
                mColors.setColor(icon, ColorType.POPUP_KEY_ICON)
            }
        } else if (key.backgroundType != Key.BACKGROUND_TYPE_NORMAL) {
            mColors.setColor(icon, ColorType.KEY_ICON)
        } else if (key.code == Constants.CODE_SPACE || key.code == KeyCode.ZWNJ) {
            mColors.setColor(icon, ColorType.KEY_ICON)
        } else {
            mColors.setColor(icon, ColorType.KEY_TEXT)
        }
    }

    companion object {
        private fun blendAlpha(paint: Paint, alpha: Int) {
            val color = paint.color
            paint.setARGB((paint.alpha * alpha) / Constants.Color.ALPHA_OPAQUE, Color.red(color), Color.green(color), Color.blue(color))
        }
    }
}
