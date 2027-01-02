// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.Context
import android.content.SharedPreferences
import android.util.LruCache
import androidx.core.content.edit
import java.text.Normalizer
import java.util.Locale

/**
 * In-memory short-term cache of recently reverted auto-corrections.
 * When a user reverts an auto-correction via Backspace, this cache remembers
 * the pair (typedWord -> revertedCandidate) to suppress repeating the same
 * auto-correction immediately upon subsequent spaces or separators.
 *
 * Short words that only differ by an accent ("e" and "è", #1074) are often both common, so a reverted swap of those
 * is remembered until the learned words are cleared.
 */
object RevertedCorrectionHistory {
    private const val MAX_SIZE = 30
    private val cache = LruCache<String, Set<String>>(MAX_SIZE)
    private const val PREF_ACCENTS = "rejected_accent_corrections"
    private val combiningMarks = Regex("\\p{Mn}")

    private fun normalize(word: CharSequence?) = word?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()

    // Keep spelling rejections case-insensitive, but distinguish the direction of a case change.
    private fun candidateKey(typed: CharSequence?, candidate: CharSequence?, key: String): String {
        val normalized = normalize(candidate)
        if (normalized != key) return normalized
        val from = typed?.toString()?.trim()
        val to = candidate?.toString()?.trim()
        return if (from == to) key else "$from\u0000$to"
    }

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        prefs = context.prefs()
    }

    private fun withoutAccents(word: String) = Normalizer.normalize(word, Normalizer.Form.NFD).replace(combiningMarks, "")

    /** the stored form of an accent swap between short words, null for other corrections */
    private fun accentSwap(typed: String, candidate: String): String? =
        if (typed.length in 1..2 && typed != candidate &&
            (typed.any { it.code > 127 } || candidate.any { it.code > 127 }) &&
            withoutAccents(typed) == withoutAccents(candidate))
            "$typed $candidate"
        else null

    private fun rejectedAccentSwaps(): Set<String> =
        prefs?.getStringSet(PREF_ACCENTS, null).orEmpty()

    /** [remember] is false where nothing may be stored (incognito) */
    @Synchronized
    fun record(typedWord: CharSequence?, revertedCandidate: CharSequence?, remember: Boolean = true) {
        val key = normalize(typedWord)
        val candidate = candidateKey(typedWord, revertedCandidate, key)
        if (key.isEmpty() || candidate.isEmpty() || key == candidate) return
        cache.put(key, cache.get(key).orEmpty() + candidate)
        val swap = accentSwap(key, candidate)
        if (remember && swap != null)
            prefs?.edit { putStringSet(PREF_ACCENTS, rejectedAccentSwaps() + swap) }
    }

    @Synchronized
    fun isRecentlyReverted(typedWord: CharSequence?, candidateWord: CharSequence?): Boolean {
        val key = normalize(typedWord)
        if (key.isEmpty()) return false
        val rejected = cache.get(key)
        if (rejected == null && key.length > 2) return false
        val candidate = candidateKey(typedWord, candidateWord, key)
        if (rejected?.contains(candidate) == true) return true
        val swap = accentSwap(key, candidate)
        return swap != null && swap in rejectedAccentSwaps()
    }

    /** Allows [candidateWord] again for [typedWord], other rejected corrections stay */
    @Synchronized
    fun remove(typedWord: CharSequence?, candidateWord: CharSequence?) {
        val key = normalize(typedWord)
        if (key.isEmpty()) return
        val rejected = cache.get(key) ?: return
        val remaining = rejected - candidateKey(typedWord, candidateWord, key)
        if (remaining.isEmpty()) cache.remove(key) else cache.put(key, remaining)
    }

    /** with the learned words */
    fun forgetAccentSwaps(context: Context) = context.prefs().edit { remove(PREF_ACCENTS) }

    /** forgets the short-term list only */
    @Synchronized
    fun clear() {
        cache.evictAll()
    }
}
