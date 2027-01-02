/*
 * Copyright (C) 2010 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.keyboard

import android.util.SparseArray
import com.android.inputmethod.keyboard.ProximityInfo
import helium314.keyboard.keyboard.internal.KeyVisualAttributes
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.KeyboardParams
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.CoordinateUtils
import java.util.Collections
import helium314.keyboard.latin.settings.Settings
import java.util.IdentityHashMap

/**
 * Loads an XML description of a keyboard and stores the attributes of the keys. A keyboard
 * consists of rows of keys.
 */
open class Keyboard {
    val mId: KeyboardId
    val isHexagonal: Boolean
    val mThemeId: Int

    /** Total height of the keyboard, including the padding and keys */
    val mOccupiedHeight: Int
    /** Total width of the keyboard, including the padding and keys */
    var mOccupiedWidth: Int

    /** Base height of the keyboard, used to calculate rows' height */
    val mBaseHeight: Int
    /** Base width of the keyboard, used to calculate keys' width */
    var mBaseWidth: Int

    /** The padding above the keyboard */
    val mTopPadding: Int
    /** Default gap between rows */
    val mVerticalGap: Int

    /** Per keyboard key visual parameters */
    val mKeyVisualAttributes: KeyVisualAttributes?

    val mMostCommonKeyHeight: Int
    val mMostCommonKeyWidth: Int

    /** Popup keys keyboard template */
    val mPopupKeysTemplate: Int

    /** Maximum column for popup keys keyboard */
    val mMaxPopupKeysKeyboardColumn: Int

    /** List of keys in this keyboard */
    private val mSortedKeys: List<Key>
    val mShiftKeys: List<Key>
    val mAltCodeKeysWhileTyping: List<Key>
    val mIconsSet: KeyboardIconsSet

    // Preview and touch handling must share the same generated actions for each key.
    private val letterFlicks by lazy(LazyThreadSafetyMode.NONE) { IdentityHashMap<Key, List<KeyFlick?>>() }

    private var downSymbols = false

    internal fun letterFlicksFor(key: Key): List<KeyFlick?> {
        val swap = Settings.getValues().mFlickDownSymbols
        if (downSymbols != swap) {
            letterFlicks.clear()
            downSymbols = swap
        }
        return letterFlicks.getOrPut(key) { KeyFlick.letterFlicks(key, mId.locale, swap) }
    }

    private val mKeyCache = SparseArray<Key?>()

    private val mProximityInfo: ProximityInfo

    private val mProximityCharsCorrectionEnabled: Boolean

    constructor(params: KeyboardParams) {
        mId = params.mId
        isHexagonal = params.isHexagonal
        mThemeId = params.mThemeId
        mOccupiedHeight = params.mOccupiedHeight
        mOccupiedWidth = params.mOccupiedWidth
        mBaseHeight = params.mBaseHeight
        mBaseWidth = params.mBaseWidth
        mMostCommonKeyHeight = params.mMostCommonKeyHeight
        mMostCommonKeyWidth = params.mMostCommonKeyWidth
        mPopupKeysTemplate = params.mPopupKeysTemplate
        mMaxPopupKeysKeyboardColumn = params.mMaxPopupKeysKeyboardColumn
        mKeyVisualAttributes = params.mKeyVisualAttributes
        mTopPadding = params.mTopPadding
        mVerticalGap = params.mVerticalGap

        mSortedKeys = Collections.unmodifiableList(ArrayList(params.mSortedKeys))
        mShiftKeys = Collections.unmodifiableList(params.mShiftKeys)
        mAltCodeKeysWhileTyping = Collections.unmodifiableList(params.mAltCodeKeysWhileTyping)
        mIconsSet = params.mIconsSet

        mProximityInfo = ProximityInfo(
            params.GRID_WIDTH, params.GRID_HEIGHT,
            mOccupiedWidth, mOccupiedHeight, mMostCommonKeyWidth, mMostCommonKeyHeight,
            mSortedKeys, params.mTouchPositionCorrection
        )
        mProximityCharsCorrectionEnabled = params.mProximityCharsCorrectionEnabled
    }

    protected constructor(keyboard: Keyboard) {
        mId = keyboard.mId
        isHexagonal = keyboard.isHexagonal
        mThemeId = keyboard.mThemeId
        mOccupiedHeight = keyboard.mOccupiedHeight
        mOccupiedWidth = keyboard.mOccupiedWidth
        mBaseHeight = keyboard.mBaseHeight
        mBaseWidth = keyboard.mBaseWidth
        mMostCommonKeyHeight = keyboard.mMostCommonKeyHeight
        mMostCommonKeyWidth = keyboard.mMostCommonKeyWidth
        mPopupKeysTemplate = keyboard.mPopupKeysTemplate
        mMaxPopupKeysKeyboardColumn = keyboard.mMaxPopupKeysKeyboardColumn
        mKeyVisualAttributes = keyboard.mKeyVisualAttributes
        mTopPadding = keyboard.mTopPadding
        mVerticalGap = keyboard.mVerticalGap

        mSortedKeys = keyboard.mSortedKeys
        mShiftKeys = keyboard.mShiftKeys
        mAltCodeKeysWhileTyping = keyboard.mAltCodeKeysWhileTyping
        mIconsSet = keyboard.mIconsSet

        mProximityInfo = keyboard.mProximityInfo
        mProximityCharsCorrectionEnabled = keyboard.mProximityCharsCorrectionEnabled
    }

    // Computed once on first directional use. Ordinary boards never build a slot map.
    // Fold case so a one-shot shift does not invalidate the whole word.
    private var layoutStamp = 0
    internal val directionalLayout: Int
        get() {
            if (layoutStamp != 0) return layoutStamp
            var stamp = mId.mSubtype.hashCode()
            for (key in sortedKeys) {
                val slots = key.layoutFlicks ?: continue
                stamp = 31 * stamp + key.x
                stamp = 31 * stamp + key.y
                stamp = 31 * stamp + key.width
                stamp = 31 * stamp + key.height
                stamp = 31 * stamp + Character.toLowerCase(key.code)
                for (i in slots.indices)
                    stamp = 31 * stamp + Character.toLowerCase(slots[i]?.code ?: 0)
            }
            layoutStamp = if (stamp == 0) 1 else stamp
            return layoutStamp
        }

    fun hasProximityCharsCorrection(code: Int): Boolean {
        if (!mProximityCharsCorrectionEnabled) {
            return false
        }
        val canAssumeNativeHasProximityCharsInfoOfAllKeys = (
                mId.mElementId == KeyboardId.ELEMENT_ALPHABET ||
                mId.mElementId == KeyboardId.ELEMENT_ALPHABET_AUTOMATIC_SHIFTED
        )
        return canAssumeNativeHasProximityCharsInfoOfAllKeys || Character.isLetter(code)
    }

    val proximityInfo: ProximityInfo
        get() = mProximityInfo

    open val sortedKeys: List<Key>
        get() = mSortedKeys

    fun getKey(code: Int): Key? {
        if (code == KeyCode.NOT_SPECIFIED) {
            return null
        }
        synchronized(mKeyCache) {
            val index = mKeyCache.indexOfKey(code)
            if (index >= 0) {
                return mKeyCache.valueAt(index)
            }
            for (key in sortedKeys) {
                if (key.code == code) {
                    mKeyCache.put(code, key)
                    return key
                }
            }
            mKeyCache.put(code, null)
            return null
        }
    }

    fun hasKey(aKey: Key): Boolean {
        synchronized(mKeyCache) {
            if (mKeyCache.indexOfValue(aKey) >= 0) {
                return true
            }
            for (key in sortedKeys) {
                if (key == aKey) {
                    mKeyCache.put(key.code, key)
                    return true
                }
            }
            return false
        }
    }

    override fun toString(): String {
        return mId.toString()
    }

    open fun getNearestKeys(x: Int, y: Int): List<Key> {
        val adjustedX = x.coerceIn(0, mOccupiedWidth - 1)
        val adjustedY = y.coerceIn(0, mOccupiedHeight - 1)
        return mProximityInfo.getNearestKeys(adjustedX, adjustedY)
    }

    fun getCoordinates(codePoints: IntArray): IntArray {
        val length = codePoints.size
        val coordinates = CoordinateUtils.newCoordinateArray(length)
        for (i in 0 until length) {
            val key = getKey(codePoints[i])
            if (key != null) {
                CoordinateUtils.setXYInArray(
                    coordinates, i,
                    key.x + key.width / 2, key.y + key.height / 2
                )
            } else {
                CoordinateUtils.setXYInArray(
                    coordinates, i,
                    Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE
                )
            }
        }
        return coordinates
    }
}
