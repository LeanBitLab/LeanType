// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.gesture

/**
 * Contract between the keyboard and the swipe plugin. The keyboard keeps its own copy of this file (same package and
 * name): when the plugin is loaded, the keyboard's class wins, and the plugin's entry class implements it.
 */
interface ISwipeEngine {
    /** Version of this contract. The keyboard refuses a plugin that reports a newer one than it knows. */
    fun getInterfaceVersion(): Int = 1

    /**
     * Builds an engine for one keyboard layout and word list and returns its handle, or 0 on failure.
     * [modelPath] is the model file the host copied out of the plugin; empty means shape matching only (no network).
     * [labels] holds one code point per key and [boxes] four floats per key (centre x, centre y, half width, half
     * height, 0..1 of the letter area). [words] is UTF-8 "word<TAB>frequency" lines.
     */
    fun create(modelPath: String, labels: IntArray, boxes: FloatArray, words: ByteArray): Long

    /**
     * Decodes one swipe: [points] is x, y (0..1 of the letter area) and milliseconds per point, [aspect] the height
     * over the width of the letter area. Returns up to [count] words best first, one "word<TAB>score" per line, where
     * the score is relative to the best word in nats (0 or less).
     */
    fun decode(handle: Long, points: FloatArray, aspect: Float, count: Int): ByteArray

    /** Frees an engine made by [create]. */
    fun destroy(handle: Long)
}
