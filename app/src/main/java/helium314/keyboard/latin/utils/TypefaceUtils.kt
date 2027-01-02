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
import java.util.WeakHashMap

object TypefaceUtils {
    private val KEY_LABEL_REFERENCE_CHAR = charArrayOf('M')
    private val KEY_NUMERIC_HINT_LABEL_REFERENCE_CHAR = charArrayOf('8')

    private val sTextHeightCache = WeakHashMap<Typeface, SparseArray<Float>>()
    // Working variable for the following method.
    private val sTextHeightBounds = Rect()

    private fun getCharHeight(referenceChar: CharArray, paint: Paint): Float {
        val key = getCharGeometryCacheKey(referenceChar[0], paint)
        synchronized(sTextHeightCache) {
            val sizes = sTextHeightCache.getOrPut(paint.typeface ?: Typeface.DEFAULT) { SparseArray() }
            val cachedValue = sizes.get(key)
            if (cachedValue != null) {
                return cachedValue
            }

            paint.getTextBounds(referenceChar, 0, 1, sTextHeightBounds)
            val height = sTextHeightBounds.height().toFloat()
            sizes.put(key, height)
            return height
        }
    }

    private val sTextWidthCache = WeakHashMap<Typeface, SparseArray<Float>>()

    private fun getCharWidth(referenceChar: CharArray, paint: Paint): Float {
        val key = getCharGeometryCacheKey(referenceChar[0], paint)
        synchronized(sTextWidthCache) {
            val sizes = sTextWidthCache.getOrPut(paint.typeface ?: Typeface.DEFAULT) { SparseArray() }
            val cachedValue = sizes.get(key)
            if (cachedValue != null) {
                return cachedValue
            }

            val width = paint.measureText(referenceChar, 0, 1)
            sizes.put(key, width)
            return width
        }
    }

    // Metrics from one font weight cannot be reused for another at the same size.
    private fun getCharGeometryCacheKey(referenceChar: Char, paint: Paint): Int =
        (referenceChar.code shl 16) or paint.textSize.toInt()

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
