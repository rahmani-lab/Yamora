package com.rahmanilab.yamora.domain.decks.reference

// Frozen copy of the B2.4a implementation (as merged in PR #62, unchanged through B2.4c), kept only as the reference
// for DeckSearchEquivalenceTest: the optimized index (B2.4d, decision S-5) must give identical answers.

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
object ReferenceDeckSearchNormalizer {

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

    /** Normalizes [original], keeping the mapping back to it. Linear in its length. */
    fun normalize(original: String): Normalized {
        val out = StringBuilder(original.length)
        val origin = IntArray(original.length * 2 + 4)
        var n = 0
        var i = 0
        while (i < original.length) {
            val ch = original[i]
            if (isIgnored(ch)) {
                i++
                continue
            }
            val mapped = when (ch) {
                'ي', 'ى' -> 'ی' // Arabic yeh, alef maksura -> Persian yeh
                'ك' -> 'ک'           // Arabic kaf -> Persian keheh
                else -> ch
            }
            val piece = if (mapped.code < 0x80) mapped.toString() else Normalizer.normalize(mapped.toString(), Normalizer.Form.NFD)
            for (p in piece) {
                if (Character.getType(p) == Character.NON_SPACING_MARK.toInt() || isIgnored(p)) continue
                val lower = p.lowercaseChar()
                out.append(lower)
                if (n == origin.size) return normalizeSlow(original)
                origin[n++] = i
            }
            i++
        }
        return Normalized(out.toString(), origin.copyOf(n))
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
