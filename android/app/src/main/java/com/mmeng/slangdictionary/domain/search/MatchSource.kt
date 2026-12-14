package com.mmeng.slangdictionary.domain.search

/** A short excerpt of the matching text; [highlight] marks the searched words inside [text]. */
data class MatchSnippet(val text: String, val highlight: IntRange?)

/**
 * Where a result matched when the reason is not already visible on its card, such as inside an
 * example sentence. [field] names that place and [term] is the normalized text that was found.
 */
data class MatchSource(val field: String, private val text: String, private val term: String) {

    fun snippet(): MatchSnippet {
        val match = (if (BurmeseText.containsBurmese(term)) findBurmese() else findLatin())
            ?: return MatchSnippet(text.take(BEFORE + AFTER).trim() + if (text.length > BEFORE + AFTER) "…" else "", null)

        var from = (match.first - BEFORE).coerceAtLeast(0)
        while (from < match.first && !isBreak(from)) from++
        val matchEnd = match.last + 1
        var to = (matchEnd + AFTER).coerceAtMost(text.length)
        while (to > matchEnd && !isBreak(to)) to--

        val excerpt = text.substring(from, to).trimEnd()
        val lead = if (from > 0) "…" else ""
        val shift = lead.length - from
        return MatchSnippet(
            text = lead + excerpt + if (to < text.length) "…" else "",
            highlight = match.first + shift..match.last + shift
        )
    }

    /** Places the excerpt can be cut without splitting an English word or a Burmese syllable. */
    private fun isBreak(index: Int): Boolean =
        index == 0 || index == text.length || text[index - 1].isWhitespace() ||
            BurmeseText.startsSyllable(text, index)

    private fun findLatin(): IntRange? =
        text.indices.firstNotNullOfOrNull { start ->
            if (!isLatin(text[start]) || (start > 0 && (isLatin(text[start - 1]) || isApostrophe(text[start - 1])))) {
                null
            } else {
                latinMatchEnd(start)?.let { start until it }
            }
        }

    /** Compares from [start] by the same rules as [latinKey]; returns the end of the match, if any. */
    private fun latinMatchEnd(start: Int): Int? {
        var at = start
        for (expected in term) {
            while (at < text.length && isApostrophe(text[at])) at++
            if (expected == ' ') {
                val gapStart = at
                while (at < text.length && !isLatin(text[at])) at++
                if (at == gapStart) return null
            } else {
                if (at >= text.length || text[at].lowercaseChar() != expected) return null
                at++
            }
        }
        return at
    }

    private fun findBurmese(): IntRange? {
        for (start in text.indices) {
            if (!BurmeseText.startsSyllable(text, start)) continue
            for (end in start + 1..text.length) {
                if (end < text.length && !BurmeseText.startsSyllable(text, end) && BurmeseText.containsBurmese(text[end].toString())) continue
                val key = BurmeseText.key(text.substring(start, end))
                if (key == term) return start until end
                if (key.length > term.length) break
            }
        }
        return null
    }

    private fun isLatin(ch: Char) = ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9'
    private fun isApostrophe(ch: Char) = ch == '\'' || ch == '’' || ch == '‘'

    private companion object {
        const val BEFORE = 28
        const val AFTER = 36
    }
}
