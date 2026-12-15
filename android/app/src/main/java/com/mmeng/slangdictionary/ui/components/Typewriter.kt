package com.mmeng.slangdictionary.ui.components

import java.text.BreakIterator

/**
 * The timing and the steps of the search bar's typewriter hint, apart from drawing, so they can be tested.
 * A hint is typed and deleted one user-perceived character at a time, never splitting a Burmese syllable
 * from its marks.
 */
internal object Typewriter {
    /** Per character typed: about 18 characters a second, quick enough to read as one motion. */
    const val TYPE_MILLIS = 55L

    /** Per character deleted, faster than typing, like holding backspace. */
    const val DELETE_MILLIS = 24L

    /** How long a typed hint stays before it is deleted. */
    const val HOLD_MILLIS = 2_300L

    /** The empty moment between deleting one hint and typing the next. */
    const val GAP_MILLIS = 350L

    /** Burmese virama: the consonant before it is stacked on the one after (as in "အင်္ဂ"), so the two go together. */
    private const val VIRAMA = '္'

    /** Zero width joiner: joins the characters on both sides of it, as in emoji sequences. */
    private const val ZWJ = '‍'

    /**
     * Where the text may be cut: the end of each character as a reader sees it, from the first to
     * text.length. "ကို" is one character, not three.
     */
    fun characterEnds(text: String): List<Int> {
        val breaks = BreakIterator.getCharacterInstance().apply { setText(text) }
        val ends = mutableListOf<Int>()
        var end = breaks.next()
        while (end != BreakIterator.DONE) {
            // The rules of grapheme clusters do not join stacked Burmese consonants, and older Java versions
            // split some marks off; neither may be shown on its own, so such breaks are skipped.
            val joined = end < text.length &&
                (text[end - 1] == VIRAMA || text[end - 1] == ZWJ || isMark(text[end]))
            if (!joined) ends += end
            end = breaks.next()
        }
        return ends
    }

    /** The first [count] characters of [text], given its [ends] from [characterEnds]. */
    fun typed(text: String, ends: List<Int>, count: Int): String =
        if (count <= 0 || ends.isEmpty()) "" else text.substring(0, ends[count.coerceAtMost(ends.size) - 1])

    private fun isMark(char: Char): Boolean = when (Character.getType(char).toByte()) {
        Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
        else -> char.isLowSurrogate() || char == ZWJ // the second half of an emoji, or a joiner
    }
}
