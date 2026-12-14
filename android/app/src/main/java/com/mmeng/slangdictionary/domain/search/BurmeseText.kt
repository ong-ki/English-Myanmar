package com.mmeng.slangdictionary.domain.search

import java.text.Normalizer

/**
 * Turns Burmese (Unicode) text into comparable keys, and reduces inflected forms to their stem:
 * ပျင်းနေတယ်, ပျင်းတာ and ပျင်းတယ် all share the stem ပျင်း.
 */
internal object BurmeseText {

    private const val ASAT = '်'
    private const val VIRAMA = '္'
    private const val DOT_BELOW = '့'

    /** Endings that only carry grammar, so they say nothing about which word was meant. */
    private val GRAMMATICAL_ENDINGS = listOf(
        "တယ်", "သည်", "တာ", "မယ်", "မည်", "ပြီ", "ပြီး", "ဘူး", "နဲ့", "ပါ", "တော့", "သေး",
        "လား", "လဲ", "တဲ့", "ရင်", "လို့", "နော်", "ကွာ",
        "မလား", "မလဲ", "သလား", "သလဲ", "ရဲ့လား", "ချင်", "ရမယ်", "ရတယ်", "ရအောင်", "အောင်", "စို့", "ဦး", "ဖူး", "ကြ",
        "နိုင်", "တတ်", "သင့်", "စရာ", "စရာကောင်း", "ပေါ့", "လေ", "လည်း", "ပဲ", "မှာ", "ကို", "က", "ရဲ့", "မှ", "တွေ", "များ", "လေး"
    ).map(::key)

    /** Helper verbs that often follow the main verb, but are also verbs in their own right. */
    private val HELPER_VERBS = listOf("နေ", "ခဲ့", "သွား", "လာ", "လိုက်", "ပေး", "ထား", "ကြည့်").map(::key)

    private val ENDINGS = (GRAMMATICAL_ENDINGS + HELPER_VERBS).sortedByDescending { it.length }
    private val NEGATIVE_ENDINGS = listOf("ဘူး", "နဲ့").map(::key)
    private val HEADWORD_ENDINGS = listOf("ပါတယ်", "တယ်", "ဘူး", "ပါ", "လဲ", "လား").map(::key)
    private val INTENSIFIERS = listOf("အရမ်း", "တော်တော်", "သိပ်", "တအား", "နည်းနည်း").map(::key)
    private val BARE_PREFIXES = setOf("မ", "အ")

    /** Canonical typing order for signs that look the same on screen in any order. */
    private const val SIGN_ORDER =
        "ျြွှေိီဲုူံ့"

    fun containsBurmese(text: String): Boolean = text.any(::isBurmeseLetter)

    /**
     * Normalized form used for every comparison: no spaces, invisible characters or punctuation,
     * signs in canonical order, and common look-alike characters unified.
     */
    fun key(text: String): String {
        if (!containsBurmese(text)) return ""
        val out = StringBuilder(text.length)
        for (ch in Normalizer.normalize(text, Normalizer.Form.NFC)) {
            when {
                ch.isWhitespace() || ch == '\u00A0' || ch in '\u200B'..'\u200D' || ch == '\u2060' || ch == '\uFEFF' -> Unit
                ch == '၀' -> out.append('ဝ') // digit zero typed for the letter wa
                ch == '၇' -> out.append('ရ') // digit seven typed for the letter ra
                isBurmeseLetter(ch) -> out.append(ch)
                // Keep a break so that text on either side of punctuation never joins into a word.
                out.isNotEmpty() && out.last() != ' ' -> out.append(' ')
            }
        }
        val ordered = sortSigns(out.toString().trim())
        return Normalizer.normalize(ordered, Normalizer.Form.NFC)
            .replace("ဥ်", "ဉ်") // independent u typed for nya
            .replace("စျ", "ဈ") // two letters typed for zha, as in စျေး
    }

    private fun sortSigns(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            if (text[i] !in SIGN_ORDER) {
                out.append(text[i++])
                continue
            }
            val start = i
            while (i < text.length && text[i] in SIGN_ORDER) i++
            if (isInSignOrder(text, start, i)) {
                out.append(text, start, i)
            } else {
                text.substring(start, i).toSet().sortedBy { SIGN_ORDER.indexOf(it) }.forEach(out::append)
            }
        }
        return out.toString()
    }

    /** Nearly all text is, and then nothing has to be sorted. */
    private fun isInSignOrder(text: String, start: Int, end: Int): Boolean =
        (start + 1 until end).all { SIGN_ORDER.indexOf(text[it - 1]) < SIGN_ORDER.indexOf(text[it]) }

    /**
     * [key] followed by shorter and shorter forms with endings removed, e.g.
     * ပျင်းနေတယ် -> [ပျင်းနေတယ်, ပျင်းနေ, ပျင်း]. The least altered form comes first.
     */
    fun stemsOf(key: String): List<String> {
        val stems = endingsRemoved(key).toMutableList()
        if (NEGATIVE_ENDINGS.any { key.endsWith(it) }) {
            stems += stems.drop(1).filter { it.startsWith("မ") && canStandAlone(it.drop(1)) }.map { it.drop(1) }
        }
        stems += stems.mapNotNull(::withoutIntensifier)
        return stems.distinct()
    }

    fun endingsRemoved(key: String): List<String> {
        val forms = mutableListOf(key)
        while (true) {
            val current = forms.last()
            val ending = ENDINGS.firstOrNull { current.endsWith(it) && canStandAlone(current.removeSuffix(it)) }
                ?: return forms
            forms += current.removeSuffix(ending)
        }
    }

    /** Stems for a query whose last ending is still being typed, e.g. ပျင်းန on the way to ပျင်းနေတယ်. */
    fun stemsIgnoringPartialEnding(key: String): List<String> =
        ENDINGS.asSequence()
            .flatMap { ending -> (1 until ending.length).asSequence().map { ending.take(it) } }
            .distinct()
            .filter { key.endsWith(it) && canStandAlone(key.removeSuffix(it)) }
            .flatMap { stemsOf(key.removeSuffix(it)) }
            .distinct()
            .toList()

    /** Dictionary headwords carry at most one ending, so strip only that. */
    fun headwordStems(key: String): List<String> {
        val ending = HEADWORD_ENDINGS.firstOrNull { key.endsWith(it) && canStandAlone(key.removeSuffix(it)) }
        val stem = if (ending != null) key.removeSuffix(ending) else key
        return listOfNotNull(stem, withoutIntensifier(stem))
    }

    fun isOnlyAnEnding(key: String): Boolean = key in ENDINGS

    /** Every run of whole syllables inside [key], longest first. */
    fun partsOf(key: String): List<String> {
        val cuts = key.indices.filter { startsSyllable(key, it) } + key.length
        return buildList {
            for (from in cuts.indices) for (to in from + 1 until cuts.size) add(key.substring(cuts[from], cuts[to]).trim())
        }.distinct().sortedByDescending { it.length }
    }

    private fun withoutIntensifier(key: String): String? =
        INTENSIFIERS.firstOrNull { key.startsWith(it) && canStandAlone(key.removePrefix(it)) }
            ?.let(key::removePrefix)

    private fun canStandAlone(stem: String): Boolean =
        stem !in BARE_PREFIXES && !stem.endsWith(VIRAMA) && isLetter(stem.firstOrNull()) && syllableCount(stem) > 0

    fun syllableCount(key: String): Int = key.indices.count { isLetter(key[it]) && !isFinalConsonant(key, it) }

    /** True where a new syllable begins, so the text can be cut there without breaking a letter. */
    fun startsSyllable(text: String, index: Int): Boolean =
        isLetter(text.getOrNull(index)) && !isFinalConsonant(text, index) && text.getOrNull(index - 1) != VIRAMA

    /** Like [String.contains], but never matches only part of a syllable (တ does not match တယ်). */
    fun containsWholeSyllables(text: String, part: String): Boolean {
        if (part.isEmpty()) return false
        var at = text.indexOf(part)
        while (at >= 0) {
            val end = at + part.length
            val startsCleanly = at == 0 || text[at - 1] != VIRAMA
            val endsCleanly = end == text.length || text[end] == ' ' ||
                (isLetter(text[end]) && !isFinalConsonant(text, end))
            if (startsCleanly && endsCleanly) return true
            at = text.indexOf(part, at + 1)
        }
        return false
    }

    /** True for a consonant that closes the syllable before it, such as the second ယ in တယ်. */
    private fun isFinalConsonant(text: String, index: Int): Boolean {
        var next = index + 1
        if (text.getOrNull(next) == DOT_BELOW) next++
        return text.getOrNull(next) == ASAT || text.getOrNull(index + 1) == VIRAMA
    }

    /** Consonants and independent vowels, as opposed to signs attached to them. */
    fun isLetter(ch: Char?): Boolean = ch != null && (ch in 'က'..'ဪ' || ch == 'ဿ' || ch == '၎')

    private fun isBurmeseLetter(ch: Char): Boolean =
        ch in 'က'..'၉' || ch in '၌'..'႟' || ch in 'ꩠ'..'ꩿ'
}
