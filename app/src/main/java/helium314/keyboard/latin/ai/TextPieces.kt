// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai

/** Splits a long text for an on-device model, which has little room for input and answer */
object TextPieces {
    /** [text] of all pieces in order is the original; only pieces with [forModel] are sent to the model */
    data class Piece(val text: String, val forModel: Boolean)

    // indentation and list markers are layout, a model could drop them
    private val LINE = Regex("(\\s*(?:(?:[-*•]|\\d{1,3}[.)])[ \\t]+)?)(.*?)([ \\t\\r]*)")
    private val SENTENCE_END = Regex("(?<=[.!?][\"')\\]]?)\\s+|(?<=[。！？])")

    /** roughly the tokens a model needs, in characters of English text */
    fun cost(text: String): Int = text.sumOf { c: Char ->
        when {
            c.code < 0x250 -> 1
            c.code < 0x2E80 -> 2
            else -> 4
        }
    }

    /**
     * With [perLine] every line is a piece of its own, otherwise lines are kept together up to [maxCost].
     * Longer lines are split after sentences, or at spaces.
     */
    fun split(text: String, maxCost: Int, perLine: Boolean): List<Piece> {
        if (!perLine && cost(text) <= maxCost) return listOf(Piece(text, true))
        val pieces = mutableListOf<Piece>()
        fun layout(s: String) { if (s.isNotEmpty()) pieces.add(Piece(s, false)) }
        text.split('\n').forEachIndexed { index, line ->
            if (index > 0) layout("\n")
            val (start, body, end) = LINE.matchEntire(line)?.destructured ?: run {
                layout(line)
                return@forEachIndexed
            }
            layout(start)
            for ((part, space) in splitLong(body, maxCost)) {
                if (part.isNotEmpty()) pieces.add(Piece(part, part.any { it.isLetter() }))
                layout(space)
            }
            layout(end)
        }
        return if (perLine) pieces else join(pieces, maxCost)
    }

    /** parts of at most [maxCost], each with the whitespace that followed it */
    private fun splitLong(line: String, maxCost: Int): List<Pair<String, String>> {
        val parts = mutableListOf<Pair<String, String>>()
        var rest = line
        while (cost(rest) > maxCost) {
            var fits = 0
            var used = 0
            while (fits < rest.length && used + cost(rest[fits].toString()) <= maxCost) used += cost(rest[fits++].toString())
            fits = fits.coerceAtLeast(1)
            val sentence = SENTENCE_END.findAll(rest).takeWhile { it.range.first <= fits }.lastOrNull { it.range.first > 0 }
            val space = rest.lastIndexOf(' ', fits).takeIf { it > 0 }
            val cut = sentence?.range?.first ?: space ?: fits
            val part = rest.substring(0, cut).trimEnd()
            val next = rest.substring(cut).trimStart()
            parts.add(part to rest.substring(part.length, rest.length - next.length))
            rest = next
        }
        parts.add(rest to "")
        return parts
    }

    /** joins neighbours into pieces of at most [maxCost] */
    private fun join(pieces: List<Piece>, maxCost: Int): List<Piece> {
        val result = mutableListOf<Piece>()
        val current = StringBuilder() // starts with a piece for the model
        val between = StringBuilder() // layout after it, part of the piece only if more text follows
        fun finish() {
            if (current.isNotEmpty()) result.add(Piece(current.toString(), true))
            if (between.isNotEmpty()) result.add(Piece(between.toString(), false))
            current.clear()
            between.clear()
        }
        for (piece in pieces) {
            if (!piece.forModel) {
                if (current.isEmpty()) result.add(piece) else between.append(piece.text)
                continue
            }
            if (current.isNotEmpty() && cost(current.toString()) + cost(between.toString()) + cost(piece.text) > maxCost) finish()
            current.append(between).append(piece.text)
            between.clear()
        }
        finish()
        return result
    }
}
