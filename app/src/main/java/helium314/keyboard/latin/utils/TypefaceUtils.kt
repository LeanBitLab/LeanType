/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.latin.utils

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.SparseArray
import java.util.WeakHashMap

object TypefaceUtils {
    private val KEY_LABEL_REFERENCE_CHAR = charArrayOf('M')
    private val KEY_NUMERIC_HINT_LABEL_REFERENCE_CHAR = charArrayOf('8')

    // Cached per font, as fonts of the same text size have different measurements. Weak, so replaced custom fonts can go.
    private val sTextHeightCache = WeakHashMap<Typeface?, SparseArray<Float>>()
    // Working variable for the following method.
    private val sTextHeightBounds = Rect()

    private fun getCharHeight(referenceChar: CharArray, paint: Paint): Float {
        val key = getCharGeometryCacheKey(referenceChar[0], paint)
        synchronized(sTextHeightCache) {
            val cache = sTextHeightCache.getOrPut(paint.typeface) { SparseArray() }
            val cachedValue = cache.get(key)
            if (cachedValue != null) {
                return cachedValue
            }

            paint.getTextBounds(referenceChar, 0, 1, sTextHeightBounds)
            val height = sTextHeightBounds.height().toFloat()
            cache.put(key, height)
            return height
        }
    }

    // Same as above for the text width.
    private val sTextWidthCache = WeakHashMap<Typeface?, SparseArray<Float>>()

    private fun getCharWidth(referenceChar: CharArray, paint: Paint): Float {
        val key = getCharGeometryCacheKey(referenceChar[0], paint)
        synchronized(sTextWidthCache) {
            val cache = sTextWidthCache.getOrPut(paint.typeface) { SparseArray() }
            val cachedValue = cache.get(key)
            if (cachedValue != null) {
                return cachedValue
            }

            val width = paint.measureText(referenceChar, 0, 1)
            cache.put(key, width)
            return width
        }
    }

    private fun getCharGeometryCacheKey(referenceChar: Char, paint: Paint): Int =
        (referenceChar.code shl 15) + paint.textSize.toInt()

    fun getReferenceCharHeight(paint: Paint): Float {
        return getCharHeight(KEY_LABEL_REFERENCE_CHAR, paint)
    }

    fun getReferenceCharWidth(paint: Paint): Float {
        return getCharWidth(KEY_LABEL_REFERENCE_CHAR, paint)
    }

    fun getReferenceDigitWidth(paint: Paint): Float {
        return getCharWidth(KEY_NUMERIC_HINT_LABEL_REFERENCE_CHAR, paint)
    }

    fun getStringWidth(string: String, paint: Paint): Float {
        return paint.measureText(string)
    }
}
