// SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only

package helium314.keyboard.latin.common

import helium314.keyboard.keyboard.SwipeTypingProximity
import helium314.keyboard.latin.define.DecoderSpecificConstants.DICTIONARY_MAX_WORD_LENGTH

class NativeSuggestOptions {
    companion object {
        // Need to update suggest_options.h when you add, remove or reorder options.
        private const val IS_GESTURE = 0
        private const val USE_FULL_EDIT_DISTANCE = 1
        private const val BLOCK_OFFENSIVE_WORDS = 2
        private const val SPACE_AWARE_GESTURE_ENABLED = 3
        private const val WEIGHT_FOR_LOCALE_IN_THOUSANDS = 4
        private const val OPTIONS_SIZE = 5
    }

    private val mOptions = IntArray(OPTIONS_SIZE)
    private var extended: IntArray? = null

    // Reuse per dictionary session, under BinaryDictionary's session lock. No extra JNI call.
    internal fun forTyping(directions: IntArray?, inputSize: Int): IntArray {
        if (directions == null || inputSize !in 1..DICTIONARY_MAX_WORD_LENGTH) return mOptions
        val length = inputSize * SwipeTypingProximity.STRIDE
        if (directions.size < length) return mOptions
        val buffer = extended ?: IntArray(OPTIONS_SIZE + DICTIONARY_MAX_WORD_LENGTH * SwipeTypingProximity.STRIDE)
            .also { extended = it }
        mOptions.copyInto(buffer)
        directions.copyInto(buffer, OPTIONS_SIZE, endIndex = length)
        return buffer
    }

    fun setIsGesture(value: Boolean) {
        setBooleanOption(IS_GESTURE, value)
    }

    fun setIsSpaceAwareGesture(value: Boolean) {
        setBooleanOption(SPACE_AWARE_GESTURE_ENABLED, value)
    }

    fun setUseFullEditDistance(value: Boolean) {
        setBooleanOption(USE_FULL_EDIT_DISTANCE, value)
    }

    fun setBlockOffensiveWords(value: Boolean) {
        setBooleanOption(BLOCK_OFFENSIVE_WORDS, value)
    }

    fun setWeightForLocale(value: Float) {
        // We're passing this option as a fixed point value, in thousands. This is decoded in
        // native code by SuggestOptions#weightForLocale().
        setIntegerOption(WEIGHT_FOR_LOCALE_IN_THOUSANDS, (value * 1000).toInt())
    }

    private fun setBooleanOption(key: Int, value: Boolean) {
        mOptions[key] = if (value) 1 else 0
    }

    private fun setIntegerOption(key: Int, value: Int) {
        mOptions[key] = value
    }
}
