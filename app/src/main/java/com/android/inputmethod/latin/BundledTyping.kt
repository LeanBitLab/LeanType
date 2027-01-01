// SPDX-License-Identifier: GPL-3.0-only
package com.android.inputmethod.latin

/**
 * When an imported glide library owns the regular JNI entry points, the bundled
 * decoder binds just these lookups here. Each library owns its own native handles.
 */
internal object BundledTyping {
    @JvmStatic external fun registerNatives(flickOnly: Boolean): Boolean

    @JvmStatic external fun openNative(path: String, offset: Long, size: Long, isUpdatable: Boolean): Long
    @JvmStatic external fun closeNative(dict: Long)

    @JvmStatic external fun setDicTraverseSessionNative(locale: String, size: Long): Long
    @JvmStatic external fun initDicTraverseSessionNative(session: Long, dict: Long, previous: IntArray?, length: Int)
    @JvmStatic external fun releaseDicTraverseSessionNative(session: Long)

    @JvmStatic external fun setProximityInfoNative(
        displayWidth: Int, displayHeight: Int, gridWidth: Int, gridHeight: Int,
        keyWidth: Int, keyHeight: Int, neighbors: IntArray, keyCount: Int,
        keyXs: IntArray, keyYs: IntArray, widths: IntArray, heights: IntArray, keyCodes: IntArray,
        centerXs: FloatArray?, centerYs: FloatArray?, radii: FloatArray?
    ): Long
    @JvmStatic external fun releaseProximityInfoNative(proximityInfo: Long)

    @JvmStatic external fun getSuggestionsNative(
        dict: Long, proximityInfo: Long, session: Long, xs: IntArray, ys: IntArray,
        times: IntArray, pointerIds: IntArray, codePoints: IntArray, inputSize: Int, options: IntArray,
        previous: Array<IntArray?>, beginningOfSentence: BooleanArray, previousCount: Int,
        count: IntArray, words: IntArray, scores: IntArray, indices: IntArray, types: IntArray,
        confidence: IntArray, weight: FloatArray
    )
}
