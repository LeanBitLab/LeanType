/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.latin.utils

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.util.SparseArray

object TypefaceUtils {
    private val KEY_LABEL_REFERENCE_CHAR = charArrayOf('M')
    private val KEY_NUMERIC_HINT_LABEL_REFERENCE_CHAR = charArrayOf('8')

    // This sparse array caches key label text height in pixel indexed by key label text size.
    private val sTextHeightCache = SparseArray<Float>()
    // Working variable for the following method.
    private val sTextHeightBounds = Rect()

    private fun getCharHeight(referenceChar: CharArray, paint: Paint): Float {
        val key = getCharGeometryCacheKey(referenceChar[0], paint)
        synchronized(sTextHeightCache) {
            val cachedValue = sTextHeightCache.get(key)
            if (cachedValue != null) {
                return cachedValue
            }

            paint.getTextBounds(referenceChar, 0, 1, sTextHeightBounds)
            val height = sTextHeightBounds.height().toFloat()
            sTextHeightCache.put(key, height)
            return height
        }
    }

    // This sparse array caches key label text width in pixel indexed by key label text size.
    private val sTextWidthCache = SparseArray<Float>()

    private fun getCharWidth(referenceChar: CharArray, paint: Paint): Float {
        val key = getCharGeometryCacheKey(referenceChar[0], paint)
        synchronized(sTextWidthCache) {
            val cachedValue = sTextWidthCache.get(key)
            if (cachedValue != null) {
                return cachedValue
            }

            val width = paint.measureText(referenceChar, 0, 1)
            sTextWidthCache.put(key, width)
            return width
        }
    }

    private fun getCharGeometryCacheKey(referenceChar: Char, paint: Paint): Int {
        val labelSize = paint.textSize.toInt()
        val face = paint.typeface
        val codePointOffset = referenceChar.code shl 15
        return when (face) {
            Typeface.DEFAULT -> codePointOffset + labelSize
            Typeface.DEFAULT_BOLD -> codePointOffset + labelSize + 0x1000
            Typeface.MONOSPACE -> codePointOffset + labelSize + 0x2000
            else -> codePointOffset + labelSize
        }
    }

    fun getReferenceCharHeight(paint: Paint): Float {
        return getCharHeight(KEY_LABEL_REFERENCE_CHAR, paint)
    }

    fun getReferenceCharWidth(paint: Paint): Float {
        return getCharWidth(KEY_LABEL_REFERENCE_CHAR, paint)
    }

    fun getReferenceDigitWidth(paint: Paint): Float {
        return getCharWidth(KEY_NUMERIC_HINT_LABEL_REFERENCE_CHAR, paint)
    }

    internal fun withWeight(base: Typeface, weight: Int): Typeface = when {
        weight !in 100..900 -> base
        Build.VERSION.SDK_INT >= 28 -> Typeface.create(base, weight, base.isItalic)
        else -> Typeface.create(base, (base.style and Typeface.ITALIC) or
            (if (weight >= 600) Typeface.BOLD else Typeface.NORMAL))
    }

    fun getStringWidth(string: String, paint: Paint): Float {
        return paint.measureText(string)
    }
}
