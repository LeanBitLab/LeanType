/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.latin.suggestions

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.text.Spannable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.CharacterStyle
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import helium314.keyboard.accessibility.AccessibilityUtils
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.PhysicalKeyChoices
import helium314.keyboard.latin.PunctuationSuggestions
import helium314.keyboard.latin.R
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.isEmoji
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.TextExpanderImageUtils
import helium314.keyboard.latin.utils.ViewLayoutUtils
import helium314.keyboard.latin.utils.dpToPx
import java.util.WeakHashMap
import kotlin.math.ceil

internal class SuggestionStripLayoutHelper(
    context: Context,
    attrs: AttributeSet?,
    defStyle: Int,
    wordViews: ArrayList<TextView>,
    dividerViews: ArrayList<View>,
    debugInfoViews: ArrayList<TextView>
) {
    val mPadding: Int
    val mDividerWidth: Int
    val mSuggestionsStripHeight: Int
    private var mSuggestionsCountInStrip: Int
    /** the share of the strip each word gets if they don't fit into the usual shares, only used in auto mode */
    private var mWeightsByTextWidth: List<Float>? = null
    /** visible height of text expander chips, set by the strip view as it depends on the toolbar key size */
    var chipHeight = 0
    val mMoreSuggestionsRowHeight: Int
    private var mMaxMoreSuggestionsRow: Int
    val mMinMoreSuggestionsWidth: Float
    val mMoreSuggestionsBottomGap: Int
    private var mMoreSuggestionsAvailable: Boolean = false

    private val mWordViews: ArrayList<TextView> = wordViews
    private val mDividerViews: ArrayList<View> = dividerViews
    private val mDebugInfoViews: ArrayList<TextView> = debugInfoViews
    private val mPendingImageKeys = WeakHashMap<TextView, String>()

    private val mColorValidTypedWord: Int
    private val mColorTypedWord: Int
    private val mColorAutoCorrect: Int
    private val mColorSuggested: Int
    private val mAlphaObsoleted: Float
    private var mCenterSuggestionWeight: Float
    private val mOriginalCenterSuggestionWeight: Float
    private var mCenterPositionInStrip: Int
    private var mTypedWordPositionWhenAutocorrect: Int
    // whether the typed word takes the center position for the suggestions currently laid out,
    // see Settings.PREF_CENTER_TYPED_WORD
    private var mCenterTypedWord = false
    private val mMoreSuggestionsHint: Drawable
    private val mDefaultHorizontalPadding: Int
    private val mDefaultWordBackgrounds: List<Drawable?>

    private val mSuggestionStripOptions: Int

    init {
        val wordView = wordViews[0]
        val dividerView = dividerViews[0]
        mDefaultHorizontalPadding = wordView.paddingLeft
        mDefaultWordBackgrounds = wordViews.map { it.background?.constantState?.newDrawable() ?: it.background }
        mPadding = wordView.compoundPaddingLeft + wordView.compoundPaddingRight
        dividerView.measure(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        mDividerWidth = dividerView.measuredWidth

        val res = wordView.resources
        mSuggestionsStripHeight = ResourceUtils.getSuggestionsStripHeight(res)

        val a = context.obtainStyledAttributes(
            attrs,
            R.styleable.SuggestionStripView, defStyle, R.style.SuggestionStripView
        )
        mSuggestionStripOptions = a.getInt(R.styleable.SuggestionStripView_suggestionStripOptions, 0)
        mAlphaObsoleted = ResourceUtils.getFraction(a, R.styleable.SuggestionStripView_alphaObsoleted, 1.0f)

        val colors = Settings.getValues().mColors
        mColorValidTypedWord = colors.get(ColorType.SUGGESTION_VALID_WORD)
        mColorTypedWord = colors.get(ColorType.SUGGESTION_TYPED_WORD)
        mColorAutoCorrect = colors.get(ColorType.SUGGESTION_AUTO_CORRECT)
        mColorSuggested = colors.get(ColorType.SUGGESTED_WORD)
        val colorMoreSuggestionsHint = colors.get(ColorType.MORE_SUGGESTIONS_HINT)

        mSuggestionsCountInStrip = a.getInt(
            R.styleable.SuggestionStripView_suggestionsCountInStrip,
            DEFAULT_SUGGESTIONS_COUNT_IN_STRIP
        )
        mCenterSuggestionWeight = ResourceUtils.getFraction(
            a,
            R.styleable.SuggestionStripView_centerSuggestionPercentile,
            DEFAULT_CENTER_SUGGESTION_PERCENTILE
        )
        mMaxMoreSuggestionsRow = a.getInt(
            R.styleable.SuggestionStripView_maxMoreSuggestionsRow,
            DEFAULT_MAX_MORE_SUGGESTIONS_ROW
        )
        mMinMoreSuggestionsWidth = ResourceUtils.getFraction(
            a,
            R.styleable.SuggestionStripView_minMoreSuggestionsWidth, 1.0f
        )
        a.recycle()

        mMoreSuggestionsHint = getMoreSuggestionsHint(
            res,
            res.getDimension(R.dimen.config_more_suggestions_hint_text_size),
            colorMoreSuggestionsHint,
            OutlinedTextView.outlineColor(colors)
        )
        mOriginalCenterSuggestionWeight = mCenterSuggestionWeight
        mCenterPositionInStrip = mSuggestionsCountInStrip / 2
        mTypedWordPositionWhenAutocorrect = mCenterPositionInStrip - 1
        mMoreSuggestionsBottomGap = res.getDimensionPixelOffset(
            R.dimen.config_more_suggestions_bottom_gap
        )
        mMoreSuggestionsRowHeight = res.getDimensionPixelSize(
            R.dimen.config_more_suggestions_row_height
        )
    }

    fun setSuggestionsCountInStrip(count: Int) {
        mSuggestionsCountInStrip = count.coerceAtLeast(1)
        mWeightsByTextWidth = null
        if (mSuggestionsCountInStrip > 3) {
            mCenterSuggestionWeight = 1.0f / mSuggestionsCountInStrip
        } else if (mSuggestionsCountInStrip == 2) {
            mCenterSuggestionWeight = 0.5f
        } else {
            mCenterSuggestionWeight = mOriginalCenterSuggestionWeight
        }
        mCenterPositionInStrip = mSuggestionsCountInStrip / 2
        mTypedWordPositionWhenAutocorrect = (mCenterPositionInStrip - 1).coerceAtLeast(0)
    }

    val maxMoreSuggestionsRow: Int
        get() = mMaxMoreSuggestionsRow

    private fun getMoreSuggestionsHeight(): Int {
        return mMaxMoreSuggestionsRow * mMoreSuggestionsRowHeight + mMoreSuggestionsBottomGap
    }

    fun setMoreSuggestionsHeight(remainingHeight: Int) {
        val currentHeight = getMoreSuggestionsHeight()
        if (currentHeight <= remainingHeight) {
            return
        }
        mMaxMoreSuggestionsRow = (remainingHeight - mMoreSuggestionsBottomGap) / mMoreSuggestionsRowHeight
    }

    private fun getStyledSuggestedWord(suggestedWords: SuggestedWords, indexInSuggestedWords: Int): CharSequence? {
        if (indexInSuggestedWords >= suggestedWords.size()) {
            return null
        }
        val word = suggestedWords.getLabel(indexInSuggestedWords)
        val isAutoCorrection = suggestedWords.mWillAutoCorrect &&
                indexInSuggestedWords == SuggestedWords.INDEX_OF_AUTO_CORRECTION
        val isTypedWordValid = suggestedWords.mTypedWordValid &&
                indexInSuggestedWords == SuggestedWords.INDEX_OF_TYPED_WORD
        if (!isAutoCorrection && !isTypedWordValid) {
            return word
        }

        val spannedWord: Spannable = SpannableString(word)
        val options = mSuggestionStripOptions
        if ((isAutoCorrection && (options and AUTO_CORRECT_BOLD) != 0) ||
            (isTypedWordValid && (options and VALID_TYPED_WORD_BOLD) != 0)
        ) {
            addStyleSpan(spannedWord, BOLD_SPAN)
        }
        if (isAutoCorrection && (options and AUTO_CORRECT_UNDERLINE) != 0) {
            addStyleSpan(spannedWord, UNDERLINE_SPAN)
        }
        return spannedWord
    }

    private fun getPositionInSuggestionStrip(indexInSuggestedWords: Int, suggestedWords: SuggestedWords): Int {
        val settingsValues = Settings.getValues()
        val shouldOmitTypedWord = shouldOmitTypedWord(
            suggestedWords.mInputStyle,
            settingsValues.mGestureFloatingPreviewTextEnabled, true
        )
        return getPositionInSuggestionStrip(
            indexInSuggestedWords, suggestedWords.mWillAutoCorrect,
            shouldOmitTypedWord, mCenterPositionInStrip, mTypedWordPositionWhenAutocorrect, mCenterTypedWord
        )
    }

    /**
     *  Whether the typed word should be shown in the center although it will be auto-corrected.
     *  Requires the typed word to be in the list a second time, right after the auto-correction (done in Suggest).
     */
    private fun shouldCenterTypedWord(suggestedWords: SuggestedWords): Boolean {
        if (!Settings.getValues().mCenterTypedWord || !suggestedWords.mWillAutoCorrect) return false
        // with a single suggestion in the strip there is no room for both typed word and auto-correction
        if (mTypedWordPositionWhenAutocorrect == mCenterPositionInStrip) return false
        return suggestedWords.size() > INDEX_OF_TYPED_WORD_WHEN_AUTOCORRECT
                && suggestedWords.getWord(INDEX_OF_TYPED_WORD_WHEN_AUTOCORRECT) ==
                    suggestedWords.getWord(SuggestedWords.INDEX_OF_TYPED_WORD)
    }

    private fun getSuggestionTextColor(suggestedWords: SuggestedWords, indexInSuggestedWords: Int): Int {
        val isTypedWord = suggestedWords.getInfo(indexInSuggestedWords)
            .isKindOf(SuggestedWordInfo.KIND_TYPED)

        val color: Int = when {
            indexInSuggestedWords == SuggestedWords.INDEX_OF_AUTO_CORRECTION && suggestedWords.mWillAutoCorrect -> mColorAutoCorrect
            suggestedWords.isPrediction && indexInSuggestedWords == 0 -> mColorAutoCorrect
            isTypedWord && suggestedWords.mTypedWordValid -> mColorValidTypedWord
            isTypedWord -> mColorTypedWord
            else -> mColorSuggested
        }
        if (suggestedWords.mIsObsoleteSuggestions && !isTypedWord) {
            return applyAlpha(color, mAlphaObsoleted)
        }
        return color
    }

    private fun layoutDebugInfo(positionInStrip: Int, placerView: ViewGroup, x: Int) {
        val debugInfoView = mDebugInfoViews[positionInStrip]
        val debugInfo = debugInfoView.text
        if (debugInfo == null) {
            return
        }
        placerView.addView(debugInfoView)
        debugInfoView.measure(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        val infoWidth = debugInfoView.measuredWidth
        ViewLayoutUtils.placeViewAt(debugInfoView, x - infoWidth, 0, infoWidth, debugInfoView.measuredHeight)
    }

    private fun getSuggestionWidth(positionInStrip: Int, maxWidth: Int) =
        (getAvailableWidth(maxWidth) * getSuggestionWeight(positionInStrip)).toInt()

    private fun getAvailableWidth(maxWidth: Int): Int {
        val paddings = mPadding * mSuggestionsCountInStrip
        val dividers = mDividerWidth * (mSuggestionsCountInStrip - 1)
        return maxWidth - paddings - dividers
    }

    private fun getSuggestionWeight(positionInStrip: Int): Float {
        if (mSuggestionsCountInStrip <= 1) return 1.0f
        mWeightsByTextWidth?.let { return it[positionInStrip] }
        if (positionInStrip == mCenterPositionInStrip) {
            return mCenterSuggestionWeight
        }
        return (1.0f - mCenterSuggestionWeight) / (mSuggestionsCountInStrip - 1)
    }

    private fun setupWordViewsAndReturnStartIndexOfMoreSuggestions(
        suggestedWords: SuggestedWords, maxSuggestionInStrip: Int
    ): Int {
        for (positionInStrip in mWordViews.indices) {
            val wordView = mWordViews[positionInStrip]
            mPendingImageKeys.remove(wordView)
            wordView.text = null
            wordView.tag = null
            wordView.setCompoundDrawablesWithIntrinsicBounds(null, null, null, null)
            wordView.setPadding(mDefaultHorizontalPadding, 0, mDefaultHorizontalPadding, 0)
            if (positionInStrip < mDefaultWordBackgrounds.size) {
                wordView.background = mDefaultWordBackgrounds[positionInStrip]?.constantState?.newDrawable() ?: mDefaultWordBackgrounds[positionInStrip]
            }
            if (SuggestionStripView.DEBUG_SUGGESTIONS && positionInStrip < mDebugInfoViews.size) {
                mDebugInfoViews[positionInStrip].text = null
            }
        }
        var count = 0
        var indexInSuggestedWords = 0
        val emojiTypeface = Settings.getInstance().customEmojiTypeface
        while (indexInSuggestedWords < suggestedWords.size() && count < maxSuggestionInStrip) {
            val positionInStrip = getPositionInSuggestionStrip(indexInSuggestedWords, suggestedWords)
            if (positionInStrip >= 0) {
                val wordView = mWordViews[positionInStrip]
                wordView.tag = indexInSuggestedWords
                var label: CharSequence? = getStyledSuggestedWord(suggestedWords, indexInSuggestedWords)
                val showShortcuts = showsNumberHints()
                if (showShortcuts && positionInStrip >= 0 && positionInStrip < SUPERSCRIPT_DIGITS.size && !TextUtils.isEmpty(label)) {
                    label = label.toString() + " " + SUPERSCRIPT_DIGITS[positionInStrip]
                }
                wordView.text = label
                wordView.setTextColor(getSuggestionTextColor(suggestedWords, indexInSuggestedWords))

                if (emojiTypeface != null && isEmoji(wordView.text)) {
                    wordView.typeface = emojiTypeface
                } else {
                    wordView.typeface = getTextTypeface(wordView.text)
                }
                if (SuggestionStripView.DEBUG_SUGGESTIONS) {
                    mDebugInfoViews[positionInStrip].text = suggestedWords.getDebugString(indexInSuggestedWords)
                }
                count++
            }
            indexInSuggestedWords++
        }
        return indexInSuggestedWords
    }

    // shows the entries from left to right, unlike words, which are ordered around the center
    private fun layoutPunctuationsAndReturnStartIndexOfMoreSuggestions(
        punctuationSuggestions: SuggestedWords, stripView: ViewGroup, maxInStrip: Int = PUNCTUATIONS_IN_STRIP
    ): Int {
        val countInStrip = minOf(punctuationSuggestions.size(), maxInStrip)
        for (positionInStrip in 0 until countInStrip) {
            if (positionInStrip != 0) {
                addDivider(stripView, mDividerViews[positionInStrip])
            }

            val wordView = mWordViews[positionInStrip]
            val punctuation = punctuationSuggestions.getLabel(positionInStrip)
            wordView.tag = positionInStrip
            wordView.text = punctuation
            wordView.contentDescription = punctuation
            wordView.textScaleX = 1.0f
            wordView.setCompoundDrawables(null, null, null, null)
            wordView.setPadding(mDefaultHorizontalPadding, 0, mDefaultHorizontalPadding, 0)
            if (positionInStrip < mDefaultWordBackgrounds.size) {
                wordView.background = mDefaultWordBackgrounds[positionInStrip]?.constantState?.newDrawable() ?: mDefaultWordBackgrounds[positionInStrip]
            }
            wordView.setTextColor(mColorAutoCorrect)
            stripView.addView(wordView)
            setLayoutWeight(wordView, 1.0f, ResourceUtils.getSuggestionsStripHeight(wordView.resources))
        }
        mMoreSuggestionsAvailable = punctuationSuggestions.size() > countInStrip
        return countInStrip
    }

    private fun placeWords(count: Int, suggestedWords: SuggestedWords) {
        setSuggestionsCountInStrip(count)
        mCenterTypedWord = shouldCenterTypedWord(suggestedWords)
        setupWordViewsAndReturnStartIndexOfMoreSuggestions(suggestedWords, count)
    }

    /** Whether [count] words fit if a long word may take room from a short one. If so, the strip is set up for it. */
    private fun fitByTextWidth(count: Int, suggestedWords: SuggestedWords, stripWidth: Int): Boolean {
        placeWords(count, suggestedWords)
        val textWidths = mWordViews.take(count).map {
            it.paint.textScaleX = 1.0f
            getTextWidth(it.text, it.paint)
        }
        val minSlotWidth = AUTO_MIN_SLOT_WIDTH_DP.dpToPx(mWordViews[0].resources) - mPadding
        mWeightsByTextWidth = weightsByTextWidth(textWidths, getAvailableWidth(stripWidth), minSlotWidth)
        return mWeightsByTextWidth != null
    }

    /** Whether a strip with [count] words shows all of them without cutting any */
    private fun allWordsFit(count: Int, suggestedWords: SuggestedWords, stripWidth: Int): Boolean {
        placeWords(count, suggestedWords)
        return (0 until count).all {
            val wordView = mWordViews[it]
            getTextScaleX(wordView.text, getSuggestionWidth(it, stripWidth), wordView.paint) >= MIN_TEXT_XSCALE
        }
    }

    fun layoutAndReturnStartIndexOfMoreSuggestions(
        context: Context,
        suggestedWords: SuggestedWords,
        stripView: ViewGroup,
        placerView: ViewGroup,
        promptView: View? = null
    ): Int {
        if (suggestedWords.isPunctuationSuggestions) {
            return layoutPunctuationsAndReturnStartIndexOfMoreSuggestions(
                suggestedWords as PunctuationSuggestions, stripView
            )
        }

        if (suggestedWords is PhysicalKeyChoices) {
            return layoutPunctuationsAndReturnStartIndexOfMoreSuggestions(suggestedWords, stripView, mSuggestionsCountInStrip)
        }

        val wordCountToShow = suggestedWords.getWordCountToShow()

        if (promptView != null && wordCountToShow == 0) {
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply {
                gravity = Gravity.CENTER
                val marginV = 5.dpToPx(context.resources)
                setMargins(0, marginV, 0, marginV)
            }
            promptView.layoutParams = lp
            stripView.addView(promptView)
            return 0
        }

        var onlyCenterFits = false
        if (Settings.getValues().mAutoSuggestionCount && promptView == null && stripView.width > 0) {
            val maxSlots = (stripView.width / AUTO_MIN_SLOT_WIDTH_DP.dpToPx(context.resources)).coerceAtMost(mWordViews.size)
            // with a text preview every word is placed, as that layout decides itself how many fit
            val count = if (!showsNumberHints() && (0 until suggestedWords.size()).any { isTextPreview(suggestedWords.getInfo(it)) })
                (maxSlots - 1) or 1
            else
                autoSuggestionCount(maxSlots, wordCountToShow) { allWordsFit(it, suggestedWords, stripView.width) }
            // rather than a single word, show 3 or 2 with a width that depends on their length
            if (count > 1 || (minOf(3, wordCountToShow) downTo 2).none { fitByTextWidth(it, suggestedWords, stripView.width) }) {
                onlyCenterFits = count == 1
                setSuggestionsCountInStrip(maxOf(count, 3)) // a single word is shown in the center of 3
            }
        }
        val maxSuggestions = if (promptView != null) maxOf(1, mSuggestionsCountInStrip - 1) else mSuggestionsCountInStrip
        mCenterTypedWord = shouldCenterTypedWord(suggestedWords)
        var startIndexOfMoreSuggestions = setupWordViewsAndReturnStartIndexOfMoreSuggestions(
            suggestedWords, maxSuggestions
        )
        val centerWordView = mWordViews[mCenterPositionInStrip]
        val stripWidth = stripView.width

        if (promptView != null) {
            val promptLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply {
                gravity = Gravity.CENTER_VERTICAL
                val marginV = 5.dpToPx(context.resources)
                val marginH = 4.dpToPx(context.resources)
                setMargins(marginH, marginV, marginH, marginV)
            }
            promptView.layoutParams = promptLp

            if (wordCountToShow <= 1) {
                mMoreSuggestionsAvailable = false
                val availableWidth = (stripWidth - mPadding - mDividerWidth) / 2
                layoutWord(context, mCenterPositionInStrip, availableWidth, suggestedWords)
                stripView.addView(centerWordView)
                setLayoutWeight(centerWordView, 1.0f, ViewGroup.LayoutParams.MATCH_PARENT)
                val divider = mDividerViews[0]
                addDivider(stripView, divider)
                stripView.addView(promptView)
                if (SuggestionStripView.DEBUG_SUGGESTIONS) {
                    layoutDebugInfo(mCenterPositionInStrip, placerView, stripWidth)
                }
                val lastIndex = centerWordView.tag as? Int
                return (lastIndex ?: 0) + 1
            } else {
                // words are placed around the center, so with few of them the outer positions are empty
                val positions = mWordViews.indices.filter { mWordViews[it].tag != null }
                val countInStrip = positions.size
                mMoreSuggestionsAvailable = wordCountToShow > countInStrip
                var x = 0
                val availableWordWidth = (stripWidth - mPadding - (mDividerWidth * countInStrip)) / (countInStrip + 1)
                positions.forEachIndexed { i, positionInStrip ->
                    if (i != 0) {
                        val divider = mDividerViews[i]
                        addDivider(stripView, divider)
                        x += divider.measuredWidth
                    }
                    val wordView = layoutWord(context, positionInStrip, availableWordWidth, suggestedWords)
                    stripView.addView(wordView)
                    setLayoutWeight(wordView, 1.0f, ViewGroup.LayoutParams.MATCH_PARENT)
                    x += wordView.measuredWidth

                    if (SuggestionStripView.DEBUG_SUGGESTIONS) {
                        layoutDebugInfo(positionInStrip, placerView, stripView.x.toInt() + x)
                    }
                }
                val divider = mDividerViews[countInStrip]
                addDivider(stripView, divider)
                stripView.addView(promptView)
                return startIndexOfMoreSuggestions
            }
        }

        // the text previews among the placed words, at most two, as more would be too narrow to read
        val textPreviews = (0 until suggestedWords.size()).filter { index ->
            isTextPreview(suggestedWords.getInfo(index)) && mWordViews.any { it.tag == index }
        }.take(2)
        // number hints of a physical keyboard go by position, which only the normal layout keeps in order
        if (textPreviews.isNotEmpty() && !showsNumberHints()) {
            return layoutExpanderPreviews(context, suggestedWords, textPreviews, stripView, stripWidth)
        }

        val centerWidth = getSuggestionWidth(mCenterPositionInStrip, stripWidth)
        if (mCenterTypedWord && getTextScaleX(centerWordView.text, centerWidth, centerWordView.paint) < MIN_TEXT_XSCALE) {
            // The typed word is too long for the center, so only a single word will be shown. This must be
            // the auto-correction, as otherwise the user can't see what will be entered: use the default order.
            mCenterTypedWord = false
            startIndexOfMoreSuggestions = setupWordViewsAndReturnStartIndexOfMoreSuggestions(
                suggestedWords, maxSuggestions
            )
        }
        val centerInfo = (centerWordView.tag as? Int)?.let { suggestedWords.getInfo(it) }
        if (wordCountToShow == 1 || onlyCenterFits || (!isExpanderPreview(centerInfo)
                    && getTextScaleX(centerWordView.text, centerWidth, centerWordView.paint) < MIN_TEXT_XSCALE)) {
            val countInStrip = 1
            mMoreSuggestionsAvailable = wordCountToShow > countInStrip
            layoutWord(context, mCenterPositionInStrip, stripWidth - mPadding, suggestedWords)
            stripView.addView(centerWordView)
            setLayoutWeight(centerWordView, 1.0f, ViewGroup.LayoutParams.MATCH_PARENT)
            if (SuggestionStripView.DEBUG_SUGGESTIONS) {
                layoutDebugInfo(mCenterPositionInStrip, placerView, stripWidth)
            }
            val lastIndex = centerWordView.tag as? Int
            return (lastIndex ?: 0) + 1
        }

        val countInStrip = mSuggestionsCountInStrip
        mMoreSuggestionsAvailable = wordCountToShow > countInStrip
        var x = 0
        for (positionInStrip in 0 until countInStrip) {
            if (positionInStrip != 0) {
                val divider = mDividerViews[positionInStrip]
                addDivider(stripView, divider)
                x += divider.measuredWidth
            }

            val width = getSuggestionWidth(positionInStrip, stripWidth)
            val wordView = layoutWord(context, positionInStrip, width, suggestedWords)
            stripView.addView(wordView)
            setLayoutWeight(wordView, getSuggestionWeight(positionInStrip), ViewGroup.LayoutParams.MATCH_PARENT)
            x += wordView.measuredWidth

            if (SuggestionStripView.DEBUG_SUGGESTIONS) {
                layoutDebugInfo(positionInStrip, placerView, stripView.x.toInt() + x)
            }
        }
        return startIndexOfMoreSuggestions
    }

    private fun applyImageChipBackground(
        context: Context,
        wordView: TextView,
        width: Int,
        thumb: Drawable?,
        thumbW: Int,
        thumbH: Int
    ) {
        val chipBg = SuggestionChip.background(context, chipHeight)
        if (thumb != null && chipBg != null) {
            val layerDrawable = LayerDrawable(arrayOf(chipBg, thumb)).apply {
                setLayerGravity(1, Gravity.CENTER)
                setLayerSize(1, thumbW, thumbH)
            }
            wordView.background = layerDrawable
        } else if (thumb != null) {
            wordView.background = thumb
        }
    }

    // an image with a label is shown as text too, without one it's a thumbnail
    private fun showsNumberHints(): Boolean {
        val switcher = KeyboardSwitcher.getInstance()
        return switcher.isImeSuppressedByHardwareKeyboard(Settings.getValues(), switcher.keyboardSwitchState) &&
                Settings.getValues().mPhysicalKeyboardSuggestionShortcuts != "disabled"
    }

    private fun isTextPreview(info: SuggestedWords.SuggestedWordInfo) =
        (isExpanderPreview(info) || info.mImageUri != null) && !info.mDisplayLabel.isNullOrEmpty()

    // Expansions are long, so the text previews get the width their text needs before the other words are
    // spread out. Whatever comes after the last preview is in more suggestions.
    private fun layoutExpanderPreviews(
        context: Context, suggestedWords: SuggestedWords, previews: List<Int>, stripView: ViewGroup, stripWidth: Int
    ): Int {
        // thumbnails ranked after the last text preview are kept too, they need little room
        var last = previews.last()
        while (last + 1 < suggestedWords.size() && suggestedWords.getInfo(last + 1).let { it.mImageUri != null && !isTextPreview(it) }) last++
        mMoreSuggestionsAvailable = suggestedWords.getWordCountToShow() > last + 1
        // the typed word may be left out of the strip
        val shown = (0..last).mapNotNull { index ->
            val position = mWordViews.indexOfFirst { it.tag == index }
            if (position < 0) null else index to position
        }.toMutableList()
        var remainingWidth = stripWidth - mPadding - mDividerWidth * (shown.size - 1)
        // a thumbnail is the background of its view, so it needs a set width instead of the content's
        val thumbnailWidth = stripWidth / 5
        fun isThumbnail(index: Int) = index !in previews && suggestedWords.getInfo(index).mImageUri != null
        shown.filter { it.first !in previews }.forEach { (index, position) ->
            if (isThumbnail(index)) {
                layoutWord(context, position, thumbnailWidth, suggestedWords)
                remainingWidth -= thumbnailWidth
            } else {
                val wordView = layoutWord(context, position, stripWidth / 4, suggestedWords)
                wordView.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
                remainingWidth -= wordView.measuredWidth
            }
        }
        // a chip is as wide as its text needs. The shortest go first, so a longer one can use what they leave.
        shown.filter { it.first in previews }
            .sortedBy { suggestedWords.getInfo(it.first).mDisplayLabel?.length }
            .forEachIndexed { done, (_, position) ->
                val wordView = layoutWord(context, position, remainingWidth / (previews.size - done), suggestedWords)
                wordView.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
                remainingWidth -= wordView.measuredWidth
            }
        // the words after the previews follow as long as they fit
        while (last + 1 < suggestedWords.size()) {
            val position = mWordViews.indexOfFirst { it.tag == last + 1 }
            if (position < 0 || suggestedWords.getInfo(last + 1).mImageUri != null) break
            val wordView = layoutWord(context, position, stripWidth / 4, suggestedWords)
            wordView.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            if (wordView.measuredWidth + mDividerWidth > remainingWidth) break
            remainingWidth -= wordView.measuredWidth + mDividerWidth
            shown.add(++last to position)
        }
        mMoreSuggestionsAvailable = suggestedWords.getWordCountToShow() > last + 1
        if (!mMoreSuggestionsAvailable) // a word laid out before the last ones fit may have got the hint
            shown.filter { it.first !in previews }.forEach {
                mWordViews[it.second].setCompoundDrawablesWithIntrinsicBounds(null, null, null, null)
            }
        // spare width goes to the plain words, or to the chips if there are none
        val hasWords = shown.any { it.first !in previews && !isThumbnail(it.first) }
        shown.forEachIndexed { i, (index, position) ->
            if (i > 0) addDivider(stripView, mDividerViews[i - 1])
            val wordView = mWordViews[position]
            stripView.addView(wordView)
            val grows = !isThumbnail(index) && (index in previews) != hasWords
            setLayoutWeight(wordView, if (grows) 1f else 0f, ViewGroup.LayoutParams.MATCH_PARENT)
            wordView.layoutParams.width =
                if (isThumbnail(index)) thumbnailWidth else ViewGroup.LayoutParams.WRAP_CONTENT
        }
        return last + 1
    }

    private fun layoutWord(context: Context, positionInStrip: Int, width: Int, suggestedWords: SuggestedWords): TextView {
        val wordView = mWordViews[positionInStrip]
        val word = wordView.text
        val tagIndex = wordView.tag as? Int
        val wordInfo = if (tagIndex != null && tagIndex < suggestedWords.size()) suggestedWords.getInfo(tagIndex) else null
        val isImage = wordInfo?.mImageUri != null
        val hasLabel = !word.isNullOrBlank()

        if (isImage && !hasLabel) {
            val imageRef = wordInfo.mImageUri!!
            val (thumbW, thumbH) = SuggestionChip.imageSize(width, chipHeight, context.resources)
            wordView.setPadding(0, 0, 0, 0)
            wordView.setCompoundDrawablesWithIntrinsicBounds(null, null, null, null)
            wordView.compoundDrawablePadding = 0
            wordView.text = ""

            val cachedThumb = TextExpanderImageUtils.getCachedThumbnailDrawable(context, imageRef, thumbW, thumbH)
            if (cachedThumb != null) {
                mPendingImageKeys.remove(wordView)
                applyImageChipBackground(context, wordView, width, cachedThumb, thumbW, thumbH)
            } else {
                val requestKey = "${imageRef}_${thumbW}x${thumbH}"
                mPendingImageKeys[wordView] = requestKey
                val placeholder = TextExpanderImageUtils.getPlaceholderDrawable(context, thumbH, thumbH)
                applyImageChipBackground(context, wordView, width, placeholder, thumbH, thumbH) // an icon, not stretched
                TextExpanderImageUtils.preloadThumbnailAsync(context, imageRef, thumbW, thumbH) { loaded ->
                    if (loaded != null && mPendingImageKeys[wordView] == requestKey) {
                        applyImageChipBackground(context, wordView, width, loaded, thumbW, thumbH)
                    }
                }
            }

            wordView.contentDescription = wordInfo.mWord.ifEmpty {
                context.resources.getString(R.string.text_expander_image_shortcut_badge)
            }
            wordView.isEnabled = true
            return wordView
        } else if ((isImage || isExpanderPreview(wordInfo)) && hasLabel) {
            val padH = 10.dpToPx(context.resources)
            wordView.background = SuggestionChip.background(context, chipHeight)
            // set after the background, which would otherwise define the padding
            wordView.setPadding(padH, 0, padH, 0)
            if (positionInStrip == mCenterPositionInStrip && mMoreSuggestionsAvailable) {
                wordView.setCompoundDrawablesWithIntrinsicBounds(null, null, null, mMoreSuggestionsHint)
                wordView.compoundDrawablePadding = -mMoreSuggestionsHint.intrinsicHeight
            } else {
                wordView.setCompoundDrawablesWithIntrinsicBounds(null, null, null, null)
                wordView.compoundDrawablePadding = 0
            }

            val textWidth = (width - 2 * padH).coerceAtLeast(10)
            // a preview is recognized by its beginning, and may already end in an ellipsis
            val text = getEllipsizedTextWithSettingScaleX(word, textWidth, wordView.paint, TextUtils.TruncateAt.END)
            val scaleX = wordView.textScaleX
            wordView.text = text
            wordView.textScaleX = scaleX
            wordView.contentDescription = word.toString()
            wordView.isEnabled = true
            return wordView
        } else if (positionInStrip == mCenterPositionInStrip && mMoreSuggestionsAvailable) {
            wordView.setPadding(mDefaultHorizontalPadding, 0, mDefaultHorizontalPadding, 0)
            wordView.setCompoundDrawablesWithIntrinsicBounds(null, null, null, mMoreSuggestionsHint)
            wordView.compoundDrawablePadding = -mMoreSuggestionsHint.intrinsicHeight
            if (positionInStrip < mDefaultWordBackgrounds.size) {
                wordView.background = mDefaultWordBackgrounds[positionInStrip]?.constantState?.newDrawable() ?: mDefaultWordBackgrounds[positionInStrip]
            }
        } else {
            wordView.setPadding(mDefaultHorizontalPadding, 0, mDefaultHorizontalPadding, 0)
            wordView.setCompoundDrawablesWithIntrinsicBounds(null, null, null, null)
            wordView.compoundDrawablePadding = 0
            if (positionInStrip < mDefaultWordBackgrounds.size) {
                wordView.background = mDefaultWordBackgrounds[positionInStrip]?.constantState?.newDrawable() ?: mDefaultWordBackgrounds[positionInStrip]
            }
        }
        wordView.contentDescription = if (TextUtils.isEmpty(word))
            context.resources.getString(R.string.spoken_empty_suggestion)
        else
            word.toString()
        val text = getEllipsizedTextWithSettingScaleX(word, width, wordView.paint)
        val scaleX = wordView.textScaleX
        wordView.text = text
        wordView.textScaleX = scaleX
        wordView.isEnabled = !TextUtils.isEmpty(word) ||
                AccessibilityUtils.instance.isTouchExplorationEnabled
        return wordView
    }

    companion object {
        private const val DEFAULT_SUGGESTIONS_COUNT_IN_STRIP = 3
        // when there is an auto-correction, Suggest puts the typed word right after it
        private const val INDEX_OF_TYPED_WORD_WHEN_AUTOCORRECT = SuggestedWords.INDEX_OF_AUTO_CORRECTION + 1
        private const val DEFAULT_CENTER_SUGGESTION_PERCENTILE = 0.40f
        private const val DEFAULT_MAX_MORE_SUGGESTIONS_ROW = 2
        private const val PUNCTUATIONS_IN_STRIP = 5
        private const val MIN_TEXT_XSCALE = 0.70f
        private const val AUTO_MIN_SLOT_WIDTH_DP = 64 // narrower slots are hard to tap

        /**
         * The highest odd number of words, so the middle one stays in the middle, for which [fits] is true.
         * Not more than [maxSlots], or than needed for [wordCount] words. 1 if not even 3 fit.
         */
        fun autoSuggestionCount(maxSlots: Int, wordCount: Int, fits: (Int) -> Boolean): Int {
            val needed = maxOf(3, wordCount or 1)
            var count = (minOf(maxSlots, needed) - 1) or 1
            while (count > 1 && !fits(count)) count -= 2
            return count.coerceAtLeast(1)
        }

        /** The share of [available] for each word so that none is cut, or null if they need more room. */
        fun weightsByTextWidth(textWidths: List<Int>, available: Int, minWidth: Int): List<Float>? {
            // 1 more, as the final width is rounded down
            val needed = textWidths.map { maxOf(ceil(it * MIN_TEXT_XSCALE) + 1, minWidth.toFloat()) }
            val sum = needed.sum()
            return if (sum > available) null else needed.map { it / sum }
        }

        private const val MORE_SUGGESTIONS_HINT = "…"

        private val BOLD_SPAN: CharacterStyle = StyleSpan(Typeface.BOLD)
        private val UNDERLINE_SPAN: CharacterStyle = UnderlineSpan()

        private const val AUTO_CORRECT_BOLD = 0x01
        private const val AUTO_CORRECT_UNDERLINE = 0x02
        private const val VALID_TYPED_WORD_BOLD = 0x04
        private val SUPERSCRIPT_DIGITS = arrayOf("¹", "²", "³", "⁴", "⁵", "⁶", "⁷", "⁸", "⁹")

        private fun getMoreSuggestionsHint(res: Resources, textSize: Float, color: Int, outlineColor: Int?): Drawable {
            val paint = Paint()
            paint.isAntiAlias = true
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = textSize
            paint.color = color
            val bounds = Rect()
            paint.getTextBounds(MORE_SUGGESTIONS_HINT, 0, MORE_SUGGESTIONS_HINT.length, bounds)
            val stroke = if (outlineColor == null) 0f else OutlinedTextView.strokeWidth(res)
            val width = Math.round(bounds.width() + stroke + 0.5f)
            val height = Math.round(bounds.height() + 0.5f)
            val buffer = Bitmap.createBitmap(width, height * 3 / 2, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(buffer)
            if (outlineColor != null) {
                val outline = Paint(paint)
                outline.style = Paint.Style.STROKE
                outline.strokeWidth = stroke
                outline.color = outlineColor
                canvas.drawText(MORE_SUGGESTIONS_HINT, (width / 2).toFloat(), height.toFloat(), outline)
            }
            canvas.drawText(MORE_SUGGESTIONS_HINT, (width / 2).toFloat(), height.toFloat(), paint)
            val bitmapDrawable = BitmapDrawable(res, buffer)
            bitmapDrawable.setTargetDensity(canvas)
            return bitmapDrawable
        }

        // Text expander previews may be ellipsized, so a long one must not hide the other suggestions.
        // Dictionary shortcuts have no display label: they are committed as shown and need to be readable.
        fun isExpanderPreview(info: SuggestedWords.SuggestedWordInfo?): Boolean =
            info != null && info.isKindOf(SuggestedWords.SuggestedWordInfo.KIND_SHORTCUT) && info.mDisplayLabel != null

        fun shouldOmitTypedWord(
            inputStyle: Int,
            gestureFloatingPreviewTextEnabled: Boolean,
            shouldShowUiToAcceptTypedWord: Boolean
        ): Boolean {
            val omitTypedWord = (inputStyle == SuggestedWords.INPUT_STYLE_TYPING) ||
                    (inputStyle == SuggestedWords.INPUT_STYLE_TAIL_BATCH) ||
                    (inputStyle == SuggestedWords.INPUT_STYLE_UPDATE_BATCH && gestureFloatingPreviewTextEnabled)
            return shouldShowUiToAcceptTypedWord && omitTypedWord
        }

        fun getPositionInSuggestionStrip(
            indexInSuggestedWords: Int,
            willAutoCorrect: Boolean, omitTypedWord: Boolean,
            centerPositionInStrip: Int, typedWordPositionWhenAutoCorrect: Int,
            centerTypedWord: Boolean = false
        ): Int {
            if (omitTypedWord) {
                if (indexInSuggestedWords == SuggestedWords.INDEX_OF_TYPED_WORD) {
                    return -1
                }
                if (centerTypedWord && willAutoCorrect) {
                    // swap the positions of auto-correction and typed word, so the typed word stays in the center
                    if (indexInSuggestedWords == INDEX_OF_TYPED_WORD_WHEN_AUTOCORRECT) {
                        return centerPositionInStrip
                    }
                    if (indexInSuggestedWords == SuggestedWords.INDEX_OF_AUTO_CORRECTION) {
                        return typedWordPositionWhenAutoCorrect
                    }
                }
                if (indexInSuggestedWords == SuggestedWords.INDEX_OF_AUTO_CORRECTION) {
                    return centerPositionInStrip
                }
                val offsetFromCenter = if ((indexInSuggestedWords % 2) == 0) -(indexInSuggestedWords / 2)
                else (indexInSuggestedWords / 2)
                return centerPositionInStrip + offsetFromCenter
            }
            val indexToDisplayMostImportantSuggestion: Int
            val indexToDisplaySecondMostImportantSuggestion: Int
            if (willAutoCorrect) {
                indexToDisplayMostImportantSuggestion = SuggestedWords.INDEX_OF_AUTO_CORRECTION
                indexToDisplaySecondMostImportantSuggestion = SuggestedWords.INDEX_OF_TYPED_WORD
            } else {
                indexToDisplayMostImportantSuggestion = SuggestedWords.INDEX_OF_TYPED_WORD
                indexToDisplaySecondMostImportantSuggestion = SuggestedWords.INDEX_OF_AUTO_CORRECTION
            }
            if (indexInSuggestedWords == indexToDisplayMostImportantSuggestion) {
                return centerPositionInStrip
            }
            if (indexInSuggestedWords == indexToDisplaySecondMostImportantSuggestion) {
                return typedWordPositionWhenAutoCorrect
            }
            val n = indexInSuggestedWords + 1
            val offsetFromCenter = if ((n % 2) == 0) -(n / 2) else (n / 2)
            return centerPositionInStrip + offsetFromCenter
        }

        private fun applyAlpha(color: Int, alpha: Float): Int {
            val newAlpha = (Color.alpha(color) * alpha).toInt()
            return Color.argb(newAlpha, Color.red(color), Color.green(color), Color.blue(color))
        }

        private fun addDivider(stripView: ViewGroup, dividerView: View) {
            stripView.addView(dividerView)
            val params = dividerView.layoutParams as LinearLayout.LayoutParams
            params.gravity = Gravity.CENTER
        }

        fun setLayoutWeight(v: View, weight: Float, height: Int) {
            val lp = v.layoutParams
            if (lp is LinearLayout.LayoutParams) {
                lp.weight = weight
                lp.width = 0
                lp.height = height
            }
        }

        private fun getTextScaleX(text: CharSequence?, maxWidth: Int, paint: TextPaint): Float {
            paint.textScaleX = 1.0f
            val width = getTextWidth(text, paint)
            if (width <= maxWidth || maxWidth <= 0) {
                return 1.0f
            }
            return maxWidth / width.toFloat()
        }

        private fun getEllipsizedTextWithSettingScaleX(
            text: CharSequence?, maxWidth: Int, paint: TextPaint,
            truncateAt: TextUtils.TruncateAt = TextUtils.TruncateAt.MIDDLE
        ): CharSequence? {
            if (text == null) {
                return null
            }
            val scaleX = getTextScaleX(text, maxWidth, paint)
            if (scaleX >= MIN_TEXT_XSCALE) {
                paint.textScaleX = scaleX
                return text
            }

            paint.textScaleX = MIN_TEXT_XSCALE
            val hasBoldStyle = hasStyleSpan(text, BOLD_SPAN)
            val hasUnderlineStyle = hasStyleSpan(text, UNDERLINE_SPAN)
            val ellipsizedText = TextUtils.ellipsize(text, paint, maxWidth.toFloat(), truncateAt)
            if (!hasBoldStyle && !hasUnderlineStyle) {
                return ellipsizedText
            }
            val spannableText = if (ellipsizedText is Spannable)
                ellipsizedText
            else
                SpannableString(ellipsizedText)
            if (hasBoldStyle) {
                addStyleSpan(spannableText, BOLD_SPAN)
            }
            if (hasUnderlineStyle) {
                addStyleSpan(spannableText, UNDERLINE_SPAN)
            }
            return spannableText
        }

        private fun hasStyleSpan(text: CharSequence?, style: CharacterStyle): Boolean {
            if (text is Spanned) {
                return text.getSpanStart(style) >= 0
            }
            return false
        }

        private fun addStyleSpan(text: Spannable, style: CharacterStyle) {
            text.removeSpan(style)
            text.setSpan(style, 0, text.length, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
        }

        private fun getTextWidth(text: CharSequence?, paint: TextPaint): Int {
            if (text.isNullOrEmpty()) {
                return 0
            }
            val length = text.length
            val widths = FloatArray(length)
            val count: Int
            val savedTypeface = paint.typeface
            try {
                paint.typeface = getTextTypeface(text)
                count = paint.getTextWidths(text, 0, length, widths)
            } finally {
                paint.typeface = savedTypeface
            }
            var width = 0
            for (i in 0 until count) {
                width += Math.round(widths[i] + 0.5f)
            }
            return width
        }

        private fun getTextTypeface(text: CharSequence?): Typeface {
            val customTypeface = Settings.getInstance().customTypeface
            val isBold = hasStyleSpan(text, BOLD_SPAN)
            return if (customTypeface != null) {
                if (isBold) Typeface.create(customTypeface, Typeface.BOLD) else customTypeface
            } else {
                if (isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
        }
    }
}
