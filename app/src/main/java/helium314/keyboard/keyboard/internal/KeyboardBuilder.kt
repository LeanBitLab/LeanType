/*
 * Copyright (C) 2012 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */
package helium314.keyboard.keyboard.internal

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.util.Xml
import androidx.annotation.XmlRes
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.Key.KeyParams
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.KeyboardId
import helium314.keyboard.keyboard.internal.keyboard_parser.EmojiParser
import helium314.keyboard.keyboard.internal.keyboard_parser.KeyboardParser
import helium314.keyboard.keyboard.internal.keyboard_parser.addLocaleKeyTextsToParams
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.sumOf
import org.xmlpull.v1.XmlPullParser

// TODO: Write unit tests for this class.
open class KeyboardBuilder<KP : KeyboardParams>(protected val mContext: Context, val mParams: KP) {
    protected val mResources: Resources
    private var mCurrentY = 0

    private var mLeftEdge = false
    private var mTopEdge = false
    private var mRightEdgeKey: Key? = null
    private lateinit var keysInRows: ArrayList<ArrayList<KeyParams>>

    init {
        mParams.mContext = mContext
        val res = mContext.resources
        mResources = res
        mParams.GRID_WIDTH = res.getInteger(R.integer.config_keyboard_grid_width)
        mParams.GRID_HEIGHT = res.getInteger(R.integer.config_keyboard_grid_height)
    }

    fun load(id: KeyboardId): KeyboardBuilder<KP> {
        mParams.mId = id
        if (id.isEmojiKeyboard) {
            mParams.mAllowRedundantPopupKeys = true
            readAttributes(R.xml.kbd_emoji)
            keysInRows = EmojiParser(mParams, mContext).parse()
        } else {
            try {
                setupParams()
                keysInRows = KeyboardParser(mParams, mContext).parseLayout()
                // Parsing also identifies hex layouts. Asking earlier would open the main layout twice.
                mParams.mProximityCharsCorrectionEnabled = !mParams.isHexagonal && (
                    id.mElementId == KeyboardId.ELEMENT_ALPHABET
                        || (id.isAlphabetKeyboard && !id.mSubtype.hasExtraValue(Constants.Subtype.ExtraValue.NO_SHIFT_PROXIMITY_CORRECTION))
                )
                if (keysInRows.size != 4) // that was effectively the default for OpenBoard
                    mParams.mTouchPositionCorrection.load(mContext.resources.getStringArray(R.array.touch_position_correction_data_default))
                determineAbsoluteValues()
            } catch (e: Exception) {
                Log.e(TAG, "error parsing layout $id ${id.mElementId}", e)
                throw e
            }
        }
        return this
    }

    private fun setupParams() {
        val sv = Settings.getValues()
        mParams.mAllowRedundantPopupKeys = !sv.mRemoveRedundantPopups
        addLocaleKeyTextsToParams(mContext, mParams, sv.mShowMorePopupKeys)
        mParams.mPopupKeyTypes.addAll(sv.mPopupKeyTypes)
        // add label source only if popup key type enabled
        sv.mPopupKeyLabelSources.forEach { if (it in sv.mPopupKeyTypes) mParams.mPopupKeyLabelSources.add(it) }
    }

    // todo: remnant of old parser, replace it if reasonably simple
    protected fun readAttributes(@XmlRes xmlId: Int) {
        val parser = mResources.getXml(xmlId)
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            val event = parser.next()
            if (event == XmlPullParser.START_TAG) {
                val tag = parser.name
                if ("Keyboard" == tag) {
                    mParams.readAttributes(mContext, Xml.asAttributeSet(parser))
                    return
                }
            }
        }
        mParams.readAttributes(mContext, null)
    }

    fun disableTouchPositionCorrectionDataForTest() {
        mParams.mTouchPositionCorrection.setEnabled(false)
    }

    fun setProximityCharsCorrectionEnabled(enabled: Boolean) {
        mParams.mProximityCharsCorrectionEnabled = enabled
    }

    open fun build(): Keyboard {
        val id = mParams.mId
        val split = id.isSplit
        if (split || (id.mIsSplitLayout && id.isNumberLayout)) {
            val hasCenterKeys = keysInRows.any { row -> row.any { it.duplicateOnSplit } }
            // A mirrored number pad can split too. A single compact half must stay together.
            val shouldSplit = if (hasCenterKeys) !id.isCompactLayout else split
            if (shouldSplit) addSplit(hasCenterKeys)
        }
        addKeysToParams()
        return Keyboard(mParams)
    }

    // determine key size and positions using relative width and height
    private fun determineAbsoluteValues() {
        val yPitchFactor = if (mParams.isHexagonal) 0.75f else 1.0f
        val isLandscapeHex = mParams.isHexagonal && mContext.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val hexSplitShift = if (isLandscapeHex) {
            ((mParams.mOccupiedWidth - mParams.mLeftPadding - mParams.mRightPadding) - mParams.mBaseWidth).toFloat()
        } else {
            0f
        }

        var currentY = mParams.mTopPadding.toFloat()
        for (row in keysInRows) {
            if (row.isEmpty()) continue
            var currentX = mParams.mLeftPadding.toFloat()
            val splitIndex = if (isLandscapeHex) findHexRowSplitIndex(row) else -1
            row.forEachIndexed { index, it ->
                var xPos = currentX
                if (isLandscapeHex && index >= splitIndex) {
                    xPos += hexSplitShift
                }
                it.setAbsoluteDimensions(xPos, currentY)
                currentX += it.mAbsoluteWidth
            }
            currentY += row.first().mAbsoluteHeight * yPitchFactor
        }
    }

    private fun findHexRowSplitIndex(row: ArrayList<KeyParams>): Int {
        if (row.size % 2 == 0) return row.size / 2
        val mid = row.size / 2
        val midLabel = row.getOrNull(mid)?.mLabel?.lowercase()
        return when (midLabel) {
            "g" -> mid + 1
            "n" -> mid
            else -> (row.size + 1) / 2
        }
    }

    private fun addSplit(hasCenterKeys: Boolean) {
        val spacerRelativeWidth = Settings.getValues().mSplitKeyboardSpacerRelativeWidth
        // adjust gaps for the whole keyboard, so it's the same for all rows
        mParams.mRelativeHorizontalGap *= 1f / (1f + spacerRelativeWidth)
        mParams.mHorizontalGap = (mParams.mRelativeHorizontalGap * mParams.mId.mWidth).toInt()
        var maxWidthBeforeSpacer = 0f
        var maxWidthAfterSpacer = 0f
        var splitColumnWidth = 0f
        for (row in keysInRows) {
            val y = row.firstOrNull()?.yPos ?: continue
            val relativeWidthSum = row.sumOf { it.mWidth } // sum up relative widths
            val spacer = KeyParams.newSpacer(mParams, spacerRelativeWidth)
            val center = if (hasCenterKeys) row.indexOfFirst { it.duplicateOnSplit && !it.isSpacer } else -1
            val indexOfProperSpace = if (center < 0) findWideSpace(row, hasCenterKeys) else -1
            if (indexOfProperSpace >= 0) {
                val spaceLeft = row[indexOfProperSpace]
                reduceSymbolAndActionKeyWidth(row)
                val insertIndex = indexOfProperSpace + 1
                if (splitColumnWidth > 0f) {
                    for (i in row.indices) {
                        if (i != indexOfProperSpace) row[i].mWidth = splitColumnWidth
                    }
                }
                val widthBeforeSpace = row.subList(0, insertIndex - 1).sumOf { it.mWidth }
                val widthAfterSpace = row.subList(insertIndex, row.size).sumOf { it.mWidth }
                val spaceLeftWidth = (maxWidthBeforeSpacer - widthBeforeSpace).coerceAtLeast(mParams.mDefaultKeyWidth)
                val spaceRightWidth = (maxWidthAfterSpacer - widthAfterSpace).coerceAtLeast(mParams.mDefaultKeyWidth)
                val spacerWidth = spaceLeft.mWidth + spacerRelativeWidth - spaceLeftWidth - spaceRightWidth
                val keepSpaceWhole = Settings.getValues().mSplitKeepSpaceWhole
                if (spacerWidth > 0.05f && !keepSpaceWhole) {
                    // only insert if the spacer has a reasonable width
                    val spaceRight = KeyParams(spaceLeft)
                    spaceLeft.mWidth = spaceLeftWidth
                    spaceRight.mWidth = spaceRightWidth
                    spacer.mWidth = spacerWidth
                    row.add(insertIndex, spaceRight)
                    row.add(insertIndex, spacer)
                } else {
                    // otherwise let space span the gap, so other keys are resized properly
                    // a whole space bar is as wide as both halves and the gap, so the other keys stay the same as in a split row
                    spaceLeft.mWidth += if (keepSpaceWhole) spacerRelativeWidth else spacerWidth
                }
            } else {
                val insertIndex = if (center >= 0) {
                    row.add(center + 1, KeyParams(row[center]))
                    center + 1
                } else {
                    // Insert before the first key to the right of centre, allowing for the gap.
                    row.indexOfFirst { it.xPos + it.mAbsoluteWidth / 3 > mParams.mOccupiedWidth / 2 }
                        .takeIf { it >= 0 } ?: (row.size / 2)
                }
                // Measure both halves at the same scale as the bottom row's split space bar.
                val scale = if (center < 0) 1f else
                    relativeWidthSum * (1f + spacerRelativeWidth) / (relativeWidthSum + row[center].mWidth + spacer.mWidth)
                val left = row.subList(0, insertIndex).sumOf { it.mWidth } * scale
                val right = row.subList(insertIndex, row.size).sumOf { it.mWidth } * scale
                maxWidthBeforeSpacer = maxOf(maxWidthBeforeSpacer, left)
                maxWidthAfterSpacer = maxOf(maxWidthAfterSpacer, right)
                if (center >= 0) splitColumnWidth = maxOf(splitColumnWidth, row[center].mWidth * scale)
                row.add(insertIndex, spacer)
            }
            // re-calculate relative widths
            val relativeWidthSumNew = row.sumOf { it.mWidth }
            val widthFactor = relativeWidthSum / relativeWidthSumNew
            // re-calculate absolute sizes and positions
            var currentX = mParams.mLeftPadding.toFloat()
            row.forEach {
                it.mWidth *= widthFactor
                it.setAbsoluteDimensions(currentX, y)
                currentX += it.mAbsoluteWidth
            }
        }
    }

    private fun findWideSpace(row: List<KeyParams>, hasCenterKeys: Boolean): Int {
        val normal = row.firstOrNull { !it.isSpacer && it.mCode != Constants.CODE_SPACE } ?: return -1
        var space = -1
        for (i in row.indices) {
            if (row[i].mCode != Constants.CODE_SPACE || row[i].mWidth <= normal.mWidth * 1.5f) continue
            if (!hasCenterKeys) return i
            if (space >= 0) return -1 // Each half already has a space bar.
            space = i
        }
        return space
    }

    // reduce width of symbol and action key if in the row, and add this width to space to keep other key size constant
    // todo: this assumes fixed layout for symbols keys, which will change soon!
    private fun reduceSymbolAndActionKeyWidth(row: ArrayList<KeyParams>) {
        val spaceKey = row.first { it.mCode == Constants.CODE_SPACE }
        val symbolKey = row.firstOrNull { it.mCode == KeyCode.SYMBOL_ALPHA }
        if (symbolKey != null && symbolKey.mWidth > mParams.mDefaultKeyWidth) {
            val widthToChange = symbolKey.mWidth - mParams.mDefaultKeyWidth
            symbolKey.mWidth -= widthToChange
            spaceKey.mWidth += widthToChange
        }
        val actionKey = row.firstOrNull { it.mBackgroundType == Key.BACKGROUND_TYPE_ACTION }
        if (actionKey != null && actionKey.mWidth > mParams.mDefaultKeyWidth * 1.1f) { // allow it to stay a little wider
            val widthToChange = actionKey.mWidth - mParams.mDefaultKeyWidth * 1.1f
            actionKey.mWidth -= widthToChange
            spaceKey.mWidth += widthToChange
        }
    }

    private fun startKeyboard() {
        mCurrentY += mParams.mTopPadding
        mTopEdge = true
    }

    private fun startRow() {
        mLeftEdge = true
        mRightEdgeKey = null
    }

    private fun endRow() {
        val rightEdgeKey = mRightEdgeKey
        if (rightEdgeKey != null) {
            rightEdgeKey.markAsRightEdge(mParams)
            mCurrentY += rightEdgeKey.height + rightEdgeKey.verticalGap
            mRightEdgeKey = null
        }
        mLeftEdge = false
        mTopEdge = false
    }

    private fun endKey(key: Key) {
        mParams.onAddKey(key)
        if (mLeftEdge && !key.isSpacer) {
            key.markAsLeftEdge(mParams)
            mLeftEdge = false
        }
        if (mTopEdge) {
            key.markAsTopEdge(mParams)
        }
        if (!key.isSpacer) {
            mRightEdgeKey = key
        }
    }

    private fun endKeyboard() {
        mParams.removeRedundantPopupKeys()
        // {@link #parseGridRows(XmlPullParser,boolean)} may populate keyboard rows higher than
        // previously expected.
        // todo (low priority): mCurrentY may end up too high with the new parser and 4 row keyboards in landscape mode
        //  -> why is this happening?
        // but anyway, since the height is resized correctly already, we don't need to adjust the
        // occupied height, except for the scrollable emoji keyoards
        if (!mParams.mId.isEmojiKeyboard) return
        val actualHeight = mCurrentY - mParams.mVerticalGap + mParams.mBottomPadding
        mParams.mOccupiedHeight = mParams.mOccupiedHeight.coerceAtLeast(actualHeight)
    }

    private fun addKeysToParams() {
        // need to reset it, we need to sum it up to get the height nicely
        // (though in the end we could just not touch it at all, final used value is the same as the one before resetting)
        mCurrentY = 0
        startKeyboard()
        for (row in keysInRows) {
            startRow()
            for (keyParams in row) {
                endKey(keyParams.createKey())
            }
            endRow()
        }
        endKeyboard()
    }

    companion object {
        private const val TAG = "Keyboard.Builder"
    }
}
