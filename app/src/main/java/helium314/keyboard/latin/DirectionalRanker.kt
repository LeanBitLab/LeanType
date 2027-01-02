// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.keyboard.SwipeTypingProximity
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.dictionary.Dictionary
import java.util.Locale
import kotlin.math.abs

/** Compare the bounded trie results and the literal using the same evidence at every word length. */
internal object DirectionalRanker {
    const val LIMIT = 24
    private const val FAR = 10_000
    private const val CLEAR_LEAD = 200
    // Require half the native 0..255 language scale to displace a known title.
    private const val TITLE_LANGUAGE_MARGIN = 128
    private const val LONG_WORD = 7
    private const val SUPPORTED_MARGIN = 80

    // Each lookup rewrites the active band. Keep one bounded buffer per suggestion thread.
    private val alignmentRows = object : ThreadLocal<IntArray>() {
        override fun initialValue() = IntArray(3 * (LIMIT + 3))
    }

    // Other dictionaries keep their own correction rules. Physical retrieval is universal.
    fun supports(language: String?) = language == "en" || language == "es" || language == "ru"

    enum class Decision(val requestsCorrection: Boolean = false) {
        KEEP, REPLACE(true), RESTORE(true), REPAIR_DELIMITER(true), DEFAULT
    }

    // Deduplication keeps the first copy of a spelling. A lower-ranked history or
    // next-word result can hide the main entry needed to challenge the leader.
    fun preferMainCorrections(candidates: MutableList<SuggestedWordInfo>): SuggestedWordInfo? {
        var confirmed: SuggestedWordInfo? = null
        for (i in candidates.lastIndex downTo 0) {
            val info = candidates[i]
            val type = info.mSourceDict.mDictType
            // A leading history suggestion already has its own correction policy in rank().
            if (type != Dictionary.TYPE_NGRAM && (type != Dictionary.TYPE_USER_HISTORY || i == 0)) continue
            if (!info.isKindOf(SuggestedWordInfo.KIND_CORRECTION)) continue
            // A language-wide next-word dictionary (en) can accompany a regional main one (en-US).
            val locale = info.mSourceDict.mLocale ?: continue
            val main = candidates.firstOrNull {
                val mainLocale = it.mSourceDict.mLocale
                it.mWord == info.mWord && it.mSourceDict.mDictType == Dictionary.TYPE_MAIN &&
                    it.isKindOf(SuggestedWordInfo.KIND_CORRECTION) &&
                    (locale == mainLocale || type == Dictionary.TYPE_NGRAM && locale.toLanguageTag() == mainLocale?.language)
            } ?: continue
            // A tap-only history lookup can give a low score to a word that
            // leads the main flick search. Preserve that agreement across deduplication.
            if (type == Dictionary.TYPE_USER_HISTORY && info.mScore > 0 && main === candidates.first())
                confirmed = main
            candidates.removeAt(i)
        }
        return confirmed
    }

    /**
     * Restricted Damerau-Levenshtein in a two-column band. Rows are reused for all candidates.
     * Costs are relative penalties in thousandths of the native score scale, not probabilities.
     */
    internal fun cost(typed: String, word: String, data: IntArray, rows: IntArray): Int {
        val n = typed.length
        val m = word.length
        if (abs(m - n) > 2 || m == 0) return FAR
        val width = n + 3
        var prev = 0
        var curr = width
        var older = width * 2
        rows[0] = 0
        for (j in 1..minOf(m, 2)) rows[j] = rows[j - 1] + missing(word[j - 1])
        var previousTyped = Char.MIN_VALUE
        for (i in 1..n) {
            val a = typed[i - 1].lowercaseChar()
            val extra = if (i > 1 && previousTyped == a) 65 else 410
            val primary = data[(i - 1) * SwipeTypingProximity.STRIDE] and SwipeTypingProximity.CODE_MASK
            val start = maxOf(1, i - 2)
            val end = minOf(m, i + 2)
            rows[curr + start - 1] = if (start == 1) rows[prev] + extra else FAR
            if (end == i + 2) rows[prev + end] = FAR
            for (j in start..end) {
                val b = word[j - 1].lowercaseChar()
                val substitution = when {
                    a == b -> 0
                    a == '’' && b == '\'' || b == '’' && a == '\'' -> 5
                    primary != a.code -> 500
                    else -> {
                        val distance = SwipeTypingProximity.costByte(data, i - 1, b.code)
                        if (distance >= 0) 25 + distance * 230 / 255 else 500
                    }
                }
                var best = minOf(rows[prev + j - 1] + substitution, rows[prev + j] + extra,
                    rows[curr + j - 1] + missing(b))
                if (i > 1 && j > 1 && previousTyped == b && word[j - 2].lowercaseChar() == a)
                    best = minOf(best, rows[older + j - 2] + 70)
                rows[curr + j] = best
            }
            previousTyped = a
            val tmp = older
            older = prev
            prev = curr
            curr = tmp
        }
        return rows[prev + m]
    }

    // Bits 8..16 are probability + 1 from SuggestionsOutputUtils. Zero means unavailable.
    private fun SuggestedWordInfo.languageValue() = ((mKindAndFlags ushr 8) and 511) - 1

    // The preset scales whole scores to mix dictionaries. Compare main entries in
    // the original units used for edit costs and the native exact-match bonus.
    private fun SuggestedWordInfo.nativeScore(mainWeight: Float) = (mScore / (1000f * mainWeight)).toInt()

    // Separate relative preference between candidates from the decision to
    // replace the literal. A centered action has fewer plausible alternatives.
    internal enum class Slip(val margin: Int = 0, val confidence: Float = 0f, val single: Boolean = false) {
        OTHER, SWAP(10), SINGLE(0, 1.10965f, true),
        DIRECT(35, 1.10965f + .8f, true), CENTERED(-25, 1.10965f, true),
        SHORT_TAP(10, 1.10965f), UNSUPPORTED(0, 1.10965f - 2f, true),
        PAIR(40, 2f), MIXED_PAIR(0, 2f), CENTERED_PAIR(-25, 1f), UNCERTAIN_PAIR,
    }

    private fun slip(typed: String, word: String, data: IntArray?): Slip {
        if (typed.length != word.length) return Slip.OTHER
        var first = -1
        var second = -1
        for (i in typed.indices) {
            if (typed[i] == word[i]) continue
            if (first < 0) first = i else if (i == first + 1) second = i else return Slip.OTHER
        }
        if (first < 0) return Slip.OTHER
        if (second < 0) {
            if (data == null) return Slip.SINGLE
            val direct = supportsStroke(data, first, typed[first], word[first])
            val clear = centered(data, first)
            return when {
                // A centered down point and a short movement can be an
                // undershot flick. Do not penalize it like a long, aimed flick.
                direct && clear && data[first * SwipeTypingProximity.STRIDE] and
                    SwipeTypingProximity.FLICK == 0 -> Slip.SHORT_TAP
                direct && clear -> Slip.CENTERED
                direct -> Slip.DIRECT
                clear -> Slip.UNSUPPORTED
                else -> Slip.SINGLE
            }
        }
        if (typed[first] == word[second] && typed[second] == word[first]) return Slip.SWAP
        if (data == null || !matches(typed, first, data) || !matches(typed, second, data)) return Slip.OTHER
        val a = centered(data, first)
        val b = centered(data, second)
        if (!hasAlternative(data, first, word[first]) || !hasAlternative(data, second, word[second]))
            return if (!a && !b) Slip.UNCERTAIN_PAIR else Slip.OTHER
        return when {
            a && b -> Slip.CENTERED_PAIR
            a || b -> Slip.MIXED_PAIR
            else -> Slip.PAIR
        }
    }

    // Length-balanced fit with bounded adjustments. See docs/typing-decoder.md for the study.
    internal fun logOdds(typed: String, word: String, cost: Int, gap: Int, native: Int,
                         data: IntArray? = null, prior: Int = -1, alignedSlip: Boolean = false,
                         shape: Slip = slip(typed, word, data)): Float {
        val delta = word.length - typed.length
        val lengthEffect = when (delta) {
            0 -> 0f
            1 -> 1.537208f
            -1 -> -2.370865f
            else -> -1.946155f
        }
        val editEffect = when {
            delta == -1 && cost == 65 -> 2.857234f
            // A bare insertion has no gesture of its own. Require more support
            // for a weak dictionary proposal, but cap the penalty for rare words.
            delta == 1 && cost == 170 -> {
                val weak = if (prior < 0) 0 else (90 - prior).coerceIn(0, 40)
                val contested = (150 - gap).coerceIn(0, 100)
                -0.060846f - weak * contested * .0002f
            }
            // Missing letter plus another edit. Keep low-cost combinations
            // competitive, and resist an expansion with a poor alignment.
            delta == 1 && cost >= 195 && (alignedSlip && gap >= 100 || collapsed(typed, word, data)) -> .5f
            delta == 1 && cost >= 195 -> ((250 - cost) * .025f).coerceIn(-2f, .6f)
            shape == Slip.SWAP && cost == 70 -> 0.415796f
            // Large displacements can exceed the bounded rows. Require two
            // uncertain observations, a longer match and a clear lead.
            shape == Slip.UNCERTAIN_PAIR && typed.length >= 6 && gap > 140 -> 1.5f
            // Downweight a change when two readings are effectively tied.
            shape.single -> shape.confidence - (55 - gap).coerceAtLeast(0) * .012f
            else -> shape.confidence
        }
        return -2.704745f + 0.4210971f * minOf(typed.length, 10) + 0.00761566f * minOf(gap, 400) -
            0.00589935f * minOf(cost, 800) + 0.00118617f * native + lengthEffect + editEffect
    }

    private enum class Expansion { OTHER, SUPPORTED, CENTERED, CENTERED_PAIR }

    // Strip the unchanged ends. With exactly one missing letter and one
    // substitution the remaining letters must match in one of two offsets.
    // Only the first or last unmatched stroke can be the substitution.
    private fun expansion(typed: String, word: String, data: IntArray): Expansion {
        if (word.length != typed.length + 1 || word.any { !it.isLowerCase() }) return Expansion.OTHER
        var left = 0
        var right = typed.lastIndex
        while (left <= right && typed[left] == word[left]) left++
        while (right >= left && typed[right] == word[right + 1]) right--
        if (left > right) return Expansion.OTHER
        if (left == right) return if (centered(data, left)) Expansion.CENTERED_PAIR else Expansion.OTHER

        val span = right - left
        val before = supportsStroke(data, left, typed[left], word[left]) &&
            word.regionMatches(left + 1, typed, left + 1, span)
        val after = supportsStroke(data, right, typed[right], word[right + 1]) &&
            word.regionMatches(left + 1, typed, left, span)
        return when {
            before && !centered(data, left) || after && !centered(data, right) -> Expansion.SUPPORTED
            before || after -> Expansion.CENTERED
            else -> Expansion.OTHER
        }
    }

    // The two letters of a short burst can collapse to one observation.
    // Only allow this when one possible alignment has a directly supported
    // alternative in that uncertain row and the rest of the token matches.
    private fun collapsed(typed: String, word: String, data: IntArray?): Boolean {
        if (data == null || word.length != typed.length + 1) return false
        for (i in typed.indices) {
            if (typed[i] == word[i]) continue
            if (centered(data, i) || !matches(typed, i, data) ||
                !word.regionMatches(i + 2, typed, i + 1, typed.lastIndex - i)) return false
            return hasAlternative(data, i, word[i]) || hasAlternative(data, i, word[i + 1])
        }
        return false
    }

    private fun centered(data: IntArray, index: Int) =
        data[index * SwipeTypingProximity.STRIDE] and SwipeTypingProximity.CENTERED != 0

    private fun matches(typed: String, index: Int, data: IntArray) =
        (data[index * SwipeTypingProximity.STRIDE] and SwipeTypingProximity.CODE_MASK) == typed[index].code

    private fun hasAlternative(data: IntArray, index: Int, letter: Char) =
        SwipeTypingProximity.costByte(data, index, letter.lowercaseChar().code) >= 0

    private fun String.hasInitialApostrophe() = length > 1 && (this[1] == '\'' || this[1] == '’')

    private fun missing(c: Char) = if (c == '\'' || c == '’') 55 else 170

    // Resolve the replacement against the original stroke. Two gestures on
    // the same key can have different alternatives.
    internal fun supportsStroke(data: IntArray, index: Int, from: Char, to: Char): Boolean {
        if (index !in 0 until data.size / SwipeTypingProximity.STRIDE) return false
        val primary = data[index * SwipeTypingProximity.STRIDE] and SwipeTypingProximity.CODE_MASK
        return primary == from.code && hasAlternative(data, index, to)
    }

    // A low alignment cost can also come from insertions and deletions. Check the actual stroke.
    private fun singleFlick(typed: String, word: String, data: IntArray): Boolean {
        if (typed.length != word.length) return false
        var changed = false
        for (i in typed.indices) {
            val from = typed[i].lowercaseChar()
            val to = word[i].lowercaseChar()
            if (from == to) continue
            val header = data[i * SwipeTypingProximity.STRIDE]
            if (changed || header and SwipeTypingProximity.FLICK == 0 || !supportsStroke(data, i, from, to))
                return false
            changed = true
        }
        return changed
    }

    private fun canCorrectTitle(typed: String, literal: SuggestedWordInfo, first: SuggestedWordInfo,
                                data: IntArray): Boolean {
        val dictionary = literal.mSourceDict
        if (dictionary.mDictType != Dictionary.TYPE_MAIN || dictionary.mLocale?.language != Locale.ENGLISH.language ||
            first.mSourceDict !== dictionary || !first.isKindOf(SuggestedWordInfo.KIND_CORRECTION) ||
            !first.isAppropriateForAutoCorrection || literal.languageValue() < 0 ||
            first.languageValue() - literal.languageValue() < TITLE_LANGUAGE_MARGIN ||
            !singleFlick(typed, first.mWord, data)) return false
        return dictionary.getFrequency(typed.lowercase(Locale.ENGLISH)) < 0 &&
            dictionary.getFrequency(first.mWord.lowercase(Locale.ENGLISH)) >= 0
    }

    // An alignment cost alone cannot tell whether every observed action was
    // kept. Count only one-letter insertions that preserve the literal in order.
    internal fun singleGap(typed: String, word: String): Boolean {
        if (word.length != typed.length + 1) return false
        var i = 0
        while (i < typed.length && typed[i] == word[i]) i++
        return word[i].isLowerCase() && word.regionMatches(i + 1, typed, i, typed.length - i)
    }

    // Preserve a well supported swipe, swap, adjacent pair or repeated key.
    private fun protectLeader(typed: String, word: String, edit: Int, shape: Slip): Boolean {
        if (word.length != typed.length)
            return edit == 65 || (word.length > typed.length && edit != 170)
        return when (shape) {
            // Short tokens provide too little context to displace even a centered alternative.
            Slip.CENTERED -> typed.length < 6
            Slip.UNSUPPORTED -> false
            else -> true
        }
    }

    fun rank(typed: String, literal: SuggestedWordInfo?, autoCaps: Boolean, data: IntArray,
             candidates: MutableList<SuggestedWordInfo>, learned: Boolean = false, mainWeight: Float = 1f,
             confirmed: SuggestedWordInfo? = null): Decision {
        val first = candidates.firstOrNull() ?: return Decision.DEFAULT
        if (typed.length !in 2..LIMIT || typed.length * SwipeTypingProximity.STRIDE != data.size ||
            first.isKindOf(SuggestedWordInfo.KIND_SHORTCUT)) return Decision.DEFAULT
        val symbol = typed.indexOfFirst { !SwipeTypingProximity.isWordOutput(it.code) }
        if (symbol >= 0) {
            val code = typed[symbol].code
            if (!SwipeTypingProximity.isFlickDelimiter(code)) return Decision.DEFAULT
            // Only repair the delimiter itself. Never expand or edit surrounding letters.
            val eligible = if (SwipeTypingProximity.isPathSeparator(code)) symbol < typed.lastIndex - 1
                else symbol in 1 until typed.lastIndex
            return if (eligible && literal == null &&
                first.mSourceDict.mDictType == Dictionary.TYPE_MAIN && first.isAppropriateForAutoCorrection &&
                first.mWord.length == typed.length && first.mWord.all { it.isLetter() } &&
                first.mWord[symbol].lowercaseChar().code == SwipeTypingProximity.delimiterAlternative(data, symbol, code) &&
                typed.regionMatches(0, first.mWord, 0, symbol, ignoreCase = true) &&
                typed.regionMatches(symbol + 1, first.mWord, symbol + 1, typed.lastIndex - symbol, ignoreCase = true)
            ) Decision.REPAIR_DELIMITER else Decision.KEEP
        }
        // A title can be a name regardless of who supplied Shift. Check the actual
        // flick before a dictionary shortcut can bypass the normal comparison.
        val title = typed[0].isUpperCase() && (1 until typed.length).none { typed[it].isUpperCase() }
        if (literal != null) {
            if (!title || !canCorrectTitle(typed, literal, first, data)) return Decision.KEEP
        } else {
            if (first.isKindOf(SuggestedWordInfo.KIND_WHITELIST)) return Decision.DEFAULT
            if (title && !autoCaps) return Decision.KEEP
        }
        if (first.mSourceDict.isUserSpecific()) return Decision.DEFAULT
        val language = first.mSourceDict.mLocale?.language
        if (!supports(language) || language == "en" && typed.any { it.code > 127 && it != '’' })
            return Decision.KEEP
        // Automatic titles, short tokens and contractions have little calibration support.
        // Retain the existing policy here and for third-party JNI without language features.
        val calibrated = typed.length >= 4 && !autoCaps && typed.none { it.isUpperCase() || it == '\'' || it == '’' } &&
            first.languageValue() >= 0
        val rows = checkNotNull(alignmentRows.get())
        var best = -FAR
        var second = -FAR
        var leaderScore = -FAR
        var winner = -1
        var winnerShape = Slip.OTHER
        var penalty = FAR
        var gaps = 0
        var gapIndex = -1
        var gapScore = -FAR
        var compound = -1
        var compoundScore = -FAR
        var compoundCost = FAR
        var supportedIndex = -1
        var supportedScore = -FAR
        var supportedCost = FAR
        var supportedShape = Slip.OTHER
        for (i in candidates.indices) {
            val info = candidates[i]
            val word = info.mWord
            if (abs(word.length - typed.length) > 2 || !info.isKindOf(SuggestedWordInfo.KIND_CORRECTION) ||
                info.isEmoji ||
                info.mSourceDict.mDictType != Dictionary.TYPE_MAIN ||
                info.mSourceDict.mLocale?.language != language || calibrated && info.languageValue() < 0 ||
                word.any { it == ' ' || it.isSurrogate() }) continue
            val edit = cost(typed, word, data, rows)
            if (edit >= FAR) continue
            val caseOnly = edit == 0
            if (caseOnly && word.all { it.isUpperCase() }) return Decision.KEEP
            // Undo the native exact-match promotion for title-only names before comparing them
            // with a measured slip. The original entry remains available in the strip.
            val name = word[0].isUpperCase() && typed[0].isLowerCase() && !word.hasInitialApostrophe()
            // Pool two competing whole-word estimates on a common scale. Never treat
            // the native score as an independent language likelihood. It already used
            // proximity in the trie. Only the second estimate uses the alignment above.
            val native = info.nativeScore(mainWeight)
            val shape = if (calibrated && word.length == typed.length) slip(typed, word, data) else Slip.OTHER
            val pooled = if (calibrated) {
                val context = if (info.mKindAndFlags and (1 shl 17) != 0) 80 else 0
                // A simple repeat or omission should compete with a nearby
                // substitution, even when the trie preferred the same length.
                val margin = when {
                    word.length == typed.length - 1 && edit == 65 -> 25
                    word.length == typed.length + 1 && edit == 170 -> 20
                    else -> shape.margin
                }
                (native + info.languageValue() + context - edit) / 2 + margin
            } else native - edit
            val score = pooled - when {
                name && caseOnly -> 1100
                name -> 95
                else -> 0
            }
            if (i == 0) leaderScore = score
            val gap = calibrated && edit == 170 && singleGap(typed, word)
            if (gap) {
                gaps++
                gapIndex = i
                gapScore = score
            }
            // 170 for the missing letter, plus one finite substitution (25..254).
            val aligned = calibrated && word.length == typed.length + 1 && edit in 195..424 &&
                score > compoundScore && info.isAppropriateForAutoCorrection &&
                expansion(typed, word, data) == Expansion.SUPPORTED
            if (aligned) {
                compound = i
                compoundScore = score
                compoundCost = edit
            }
            // Keep one alternative that explains the strokes without assuming
            // several unrelated changes. Only use it against a complex rival.
            if (calibrated && typed.length >= LONG_WORD && score > supportedScore &&
                (shape == Slip.DIRECT || shape == Slip.SHORT_TAP || aligned ||
                    gap && word[0] == typed[0] && !word.startsWith(typed)) &&
                info.isAppropriateForAutoCorrection && word.all { it.isLowerCase() }) {
                supportedIndex = i
                supportedScore = score
                supportedCost = edit
                supportedShape = shape
            }
            if (score > best) {
                second = best
                best = score
                winner = i
                winnerShape = shape
                penalty = edit
            } else if (score > second) second = score
        }
        if (winner < 0) return Decision.KEEP
        // A single insertion between matching letters gets stronger with
        // context. A prefix or suffix can signal ambiguity but cannot earn
        // this bonus. Recompute the top two scores without sorting the list.
        if (gaps == 1 && candidates[gapIndex].mWord[0] == typed[0] &&
            !candidates[gapIndex].mWord.startsWith(typed) &&
            candidates[gapIndex].isAppropriateForAutoCorrection &&
            !protectLeader(typed, candidates[winner].mWord, penalty, winnerShape)) {
            val restored = gapScore + 10 * minOf(typed.length + 2, 12)
            when {
                winner == gapIndex -> best = restored
                restored > best -> {
                    second = best
                    best = restored
                    winner = gapIndex
                    winnerShape = Slip.OTHER
                    penalty = 170
                }
                restored > second -> second = restored
            }
        }
        // Only break a close contest against another complex edit. A simple gap,
        // recognized single slip, adjacent pair, repeat or swap keeps its lead.
        if (compound >= 0 && compound != winner && penalty >= 195 && compoundScore + 40 > best) {
            val leader = candidates[winner].mWord
            if (leader.length > typed.length || leader.length == typed.length &&
                winnerShape == Slip.OTHER) {
                second = best
                best = compoundScore + 40
                winner = compound
                winnerShape = Slip.OTHER
                penalty = compoundCost
            }
        }
        // When an equally long rival needs several edits or moves a centered
        // pair, prefer a close, supported reading. Keep the displaced leader
        // in the margin so this tie break cannot relax the strength check.
        if (supportedIndex >= 0 && supportedIndex != winner && penalty >= 195 &&
            supportedScore + SUPPORTED_MARGIN > best && candidates[winner].mWord.length == typed.length) {
            if (winnerShape == Slip.OTHER || winnerShape == Slip.CENTERED_PAIR || winnerShape == Slip.MIXED_PAIR) {
                second = best
                best = supportedScore + SUPPORTED_MARGIN
                winner = supportedIndex
                winnerShape = supportedShape
                penalty = supportedCost
            }
        }
        // Keep a well-supported native leader in a close contest if history
        // independently returned it. Do not override an exact spelling or a name.
        if (winner > 0 && first === confirmed && literal == null && !learned &&
            leaderScore >= CLEAR_LEAD && best - leaderScore <= SUPPORTED_MARGIN &&
            first.isAppropriateForAutoCorrection && first.mWord.first().isLowerCase() &&
            singleFlick(typed, first.mWord, data)) return Decision.REPLACE
        // Only the original leader passed the title checks. Keep the strip intact on a tie.
        if (literal != null && (winner != 0 || best - second < CLEAR_LEAD)) return Decision.KEEP
        val chosen = candidates[winner]
        if (winner > 0) candidates.add(0, candidates.removeAt(winner))
        if (typed[0].isLowerCase() && chosen.mWord[0].isUpperCase() && !chosen.mWord.hasInitialApostrophe())
            return Decision.KEEP
        if (learned && (best < CLEAR_LEAD || calibrated && best - second < SUPPORTED_MARGIN ||
            !singleFlick(typed, chosen.mWord, data)))
            return Decision.KEEP
        if (penalty == 0) return Decision.DEFAULT
        // Do not expand a complete token just because it is a prefix of a frequent word.
        if (chosen.mWord.startsWith(typed, ignoreCase = true)) return Decision.KEEP
        if (calibrated) return decideReplacement(typed, chosen, data, penalty, best - second,
            gaps, compound == winner, winnerShape, mainWeight)
        // Unknown short tokens need a much stronger advantage over the literal. A native
        // completion, distant replacement or multi-edit path shouldn't win on frequency alone.
        val literalScore = when {
            literal != null -> 210
            typed.length <= 3 -> 120
            typed.length == 4 -> -20
            else -> -170
        }
        val gap = best - maxOf(literalScore, second)
        val minimum = if (typed.length <= 3) 35 else 12
        return if (gap >= minimum && chosen.isAppropriateForAutoCorrection) Decision.REPLACE else Decision.KEEP
    }

    // Ranking can change the first suggestion without authorizing an automatic replacement.
    private fun decideReplacement(typed: String, chosen: SuggestedWordInfo, data: IntArray, penalty: Int,
                                  lead: Int, gaps: Int, supportedExpansion: Boolean, shape: Slip, mainWeight: Float): Decision {
        if (!chosen.isAppropriateForAutoCorrection) return Decision.KEEP
        val native = chosen.nativeScore(mainWeight)
        val alignment = when {
            supportedExpansion -> Expansion.SUPPORTED
            penalty in 195..424 -> expansion(typed, chosen.mWord, data)
            else -> Expansion.OTHER
        }
        val odds = logOdds(typed, chosen.mWord, penalty, lead, native, data,
            chosen.languageValue(), alignedSlip = alignment == Expansion.SUPPORTED, shape = shape)
        val anchored = penalty == 170 && chosen.mWord[0] == typed[0] && singleGap(typed, chosen.mWord)
        val adjustment = if (anchored) {
            // A weak, short expansion is much less convincing when several
            // letters fit. Keep the original threshold for strong proposals.
            val context = .1f * (typed.length - 8).coerceIn(-4, 1)
            val ambiguity = if (gaps > 1) .3f else 0f
            if (native >= 250) 0f else context - ambiguity
        } else when {
            // A centered stroke can still be a close slip. Penalize only a
            // weaker alignment or a short token that splits one such stroke.
            alignment == Expansion.CENTERED && penalty >= 250 && lead < CLEAR_LEAD -> -1.5f
            alignment == Expansion.CENTERED_PAIR && typed.length <= 5 -> -1.5f
            shape == Slip.CENTERED_PAIR && typed.length < LONG_WORD && penalty >= 195 && lead < 150 -> -1.5f
            // A common word can explain a missing letter and an uncertain
            // stroke even when the native score discounts both edits.
            alignment == Expansion.SUPPORTED && typed.length >= 6 && lead >= 60 &&
                penalty <= 350 && chosen.languageValue() >= 100 -> 1.5f
            else -> 0f
        }
        if (odds + adjustment < 0f) return Decision.KEEP
        // The trie can score a rare word poorly even when its alignment wins clearly.
        val simple = typed.length >= LONG_WORD && (shape == Slip.DIRECT || shape == Slip.SHORT_TAP ||
            shape == Slip.PAIR || shape == Slip.SWAP && penalty == 70 ||
            penalty == 65 && chosen.mWord.length == typed.length - 1) && chosen.mWord.all { it.isLowerCase() }
        if (typed.length >= 5 && lead >= CLEAR_LEAD &&
            (simple || anchored && gaps == 1 || alignment == Expansion.SUPPORTED) &&
            typed.indices.all { matches(typed, it, data) }) return Decision.RESTORE
        return Decision.REPLACE
    }
}
