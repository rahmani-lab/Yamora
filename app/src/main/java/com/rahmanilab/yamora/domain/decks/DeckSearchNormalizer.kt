package com.rahmanilab.yamora.domain.decks

import java.text.Normalizer

/**
 * Text normalization for deck search (B2.4a, `B2.4_RECURSIVE_DECKS_PROPOSAL.md` §7).
 *
 * * Letter case is ignored (locale-independent lower case).
 * * Arabic yeh and kaf (ي, ى, ك) match their Persian forms (ی, ک).
 * * The zero-width non-joiner, the tatweel, Arabic diacritics (harakat, superscript alef) and combining marks
 *   (accents after canonical decomposition) are ignored.
 *
 * The original text is never changed: [Normalized.origin] maps every normalized character back to the index of the
 * original character it came from, so a match is highlighted on the name exactly as it is displayed ([originalRange]).
 */
object DeckSearchNormalizer {

    class Normalized(
        /** The normalized text. */
        val text: String,
        /** For each character of [text], the index of the original character it came from. */
        val origin: IntArray
    ) {
        /**
         * The range in the **original** text covered by `text[start until end]` (end exclusive). It always covers whole
         * original characters, including a base letter's ignored marks that follow it inside the match.
         */
        fun originalRange(start: Int, end: Int, originalLength: Int): IntRange {
            require(start in 0 until end && end <= text.length) { "bad range $start..$end of ${text.length}" }
            val from = origin[start]
            val to = if (end < origin.size) origin[end] else originalLength
            return from until maxOf(to, origin[end - 1] + 1)
        }
    }

    /**
     * Normalizes [original], keeping the mapping back to it. Linear in its length.
     *
     * B2.4d (decision S-5): the same rules, faster. ASCII characters, by far the most common, are handled inline (an ASCII
     * character is never ignored or decomposed; it only changes case). Every other character is normalized **on its own**
     * (mapped, decomposed, marks dropped, lower-cased), so its result depends on that character alone and is computed
     * once and cached. The output is identical to the per-character computation of B2.4a (DeckSearchEquivalenceTest).
     */
    fun normalize(original: String): Normalized {
        val out = StringBuilder(original.length)
        val origin = IntArray(original.length * 2 + 4)
        var n = 0
        var i = 0
        while (i < original.length) {
            val ch = original[i]
            if (ch.code < 0x80) {
                if (n == origin.size) return normalizeSlow(original)
                out.append(if (ch in 'A'..'Z') ch + 32 else ch)
                origin[n++] = i
                i++
                continue
            }
            val piece = pieceOf(ch)
            for (p in piece) {
                if (n == origin.size) return normalizeSlow(original)
                out.append(p)
                origin[n++] = i
            }
            i++
        }
        return Normalized(out.toString(), origin.copyOf(n))
    }

    /** One non-ASCII character's normalized text (possibly empty), computed once per distinct character. */
    private fun pieceOf(ch: Char): String = pieces.getOrPut(ch) { computePiece(ch) }

    private val pieces = java.util.concurrent.ConcurrentHashMap<Char, String>()

    /** The B2.4a per-character rule: ignored characters dropped, Arabic forms mapped, NFD, marks dropped, lower case. */
    private fun computePiece(ch: Char): String {
        if (isIgnored(ch)) return ""
        val mapped = when (ch) {
            'ي', 'ى' -> 'ی' // Arabic yeh, alef maksura -> Persian yeh
            'ك' -> 'ک'           // Arabic kaf -> Persian keheh
            else -> ch
        }
        val decomposed = if (mapped.code < 0x80) mapped.toString() else Normalizer.normalize(mapped.toString(), Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        for (p in decomposed) {
            if (Character.getType(p) == Character.NON_SPACING_MARK.toInt() || isIgnored(p)) continue
            sb.append(p.lowercaseChar())
        }
        return sb.toString()
    }

    /** Normalizes a query (no mapping needed): the same rules, terms split on white space, empty terms dropped. */
    fun terms(query: String): List<String> =
        normalize(query).text.split(WHITESPACE).filter { it.isNotEmpty() }.distinct()

    private val WHITESPACE = Regex("\\s+")

    private fun isIgnored(ch: Char): Boolean =
        ch == '‌' ||                  // zero-width non-joiner
            ch == 'ـ' ||              // tatweel
            ch in 'ً'..'ٟ' ||    // Arabic harakat and related marks
            ch == 'ٰ'                 // superscript alef

    /** Fallback for pathological expansions (never expected: NFD of one char yields a few chars at most). */
    private fun normalizeSlow(original: String): Normalized {
        val out = StringBuilder()
        val origin = ArrayList<Int>()
        for ((i, ch) in original.withIndex()) {
            if (isIgnored(ch)) continue
            val mapped = when (ch) { 'ي', 'ى' -> 'ی'; 'ك' -> 'ک'; else -> ch }
            for (p in Normalizer.normalize(mapped.toString(), Normalizer.Form.NFD)) {
                if (Character.getType(p) == Character.NON_SPACING_MARK.toInt() || isIgnored(p)) continue
                out.append(p.lowercaseChar())
                origin += i
            }
        }
        return Normalized(out.toString(), origin.toIntArray())
    }
}
