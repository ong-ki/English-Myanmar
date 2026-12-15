package com.mmeng.slangdictionary.domain.search

import com.mmeng.slangdictionary.domain.SearchSimilarity
import com.mmeng.slangdictionary.domain.model.DictionaryEntry

data class SearchResult(
    val matches: List<DictionaryEntry> = emptyList(),
    /** By entry id: why an entry matched, when its card alone would not show it. */
    val sources: Map<Int, MatchSource> = emptyMap(),
    /** How well the dictionary answered; below [MatchLevel.FOUND] the word itself is missing. */
    val level: MatchLevel = MatchLevel.NONE,
    /** Close spellings, only filled in when the word itself was not found. */
    val similar: List<DictionaryEntry> = emptyList(),
    /** The Unicode text that was searched for, when the query was typed in Zawgyi. */
    val convertedQuery: String? = null
)

enum class MatchLevel {
    /** Nothing at all. */
    NONE,

    /** Only words that start the same or mention the query somewhere. */
    RELATED,

    /** An entry contains the searched word among others: brother -> Older brother. */
    FOUND,

    /** An entry for exactly this word, possibly in another form: eating -> Eat. */
    EXACT
}

/** Precomputed search keys for one entry. Only real content is included, never storage field names. */
internal class IndexedEntry(val entry: DictionaryEntry) {
    val headword = BurmeseText.key(entry.burmeseWord)
    val headwordStems = BurmeseText.headwordStems(headword)
    val romanization = latinKey(entry.romanization).replace(" ", "")
    val english = entry.englishWord.replace(NOTE_IN_BRACKETS, "").split('/', ',').map(::latinKey).filter { it.isNotEmpty() }
    val slang = entry.localSlang.map { latinKey(it.term) }
    val paddedEnglish = english.map(::padded)
    val paddedSlang = slang.map(::padded)
    val looseRomanization = looseSound(entry.romanization)
    val englishPhrases = english.map(::Phrase)
    val slangPhrases = slang.map(::Phrase)
    val isVerbOrAdjective = entry.partOfSpeech == "Verb" || entry.partOfSpeech == "Adjective"
    val isAdjective = entry.partOfSpeech == "Adjective"

    /** Longer texts, which are only searched when nothing on the result card itself matches. */
    val details = buildList {
        for (item in entry.localSlang) {
            add(Detail("slang note", item.context, 45))
            add(Detail("slang note", item.burmeseNote, 45))
        }
        add(Detail("meaning", entry.meaning, 40))
        if (entry.usageNote.isNotBlank()) add(Detail("usage", entry.usageNote, 35))
        for (sentence in entry.exampleSentences) {
            add(Detail("example", sentence.english, 30))
            add(Detail("example", sentence.burmese, 30))
        }
    }

    class Detail(val field: String, val text: String, val score: Int) {
        val burmeseKey = BurmeseText.key(text)
        val paddedLatin = padded(latinKey(text))
        val latinWords by lazy { paddedLatin.trim().split(' ').flatMap(EnglishWords::baseForms).toSet() }
    }
}

/** The meaningful words of an English headword or slang term, each with its base forms. */
internal class Phrase(key: String) {
    private val allWords = key.split(' ')
    val words = EnglishWords.contentWords(allWords).map { Word(it, EnglishWords.baseForms(it)) }

    /** "Go in" is more than "go", although "in" is ignored when comparing. */
    val hasFiller = words.size < allWords.size

    class Word(val text: String, val forms: Set<String>)
}

/** People spell Burmese sounds many ways (deh/tal, b/p, ar/a), so compare only a rough outline. */
internal fun looseSound(text: String): String =
    latinKey(text).replace(" ", "")
        .replace(VERB_ENDING, "T")
        .replace(Regex("[hr]"), "")
        .replace('b', 'p').replace('g', 'k').replace('d', 't').replace('z', 's')
        .replace(Regex("(.)\\1+"), "$1")

private val VERB_ENDING = Regex("(deh|dal|del|tal|tel|teh|dae|tae)$")

private val NOTE_IN_BRACKETS = Regex("\\(.*?\\)")

/** Lowercase words separated by single spaces; apostrophes dropped, other punctuation ignored. */
internal fun latinKey(text: String): String {
    // A plain loop: this runs for every text of the dictionary at startup, where expressions took too long.
    val key = StringBuilder(text.length)
    var isBetweenWords = false
    for (ch in text.lowercase()) {
        when (ch) {
            in 'a'..'z', in '0'..'9' -> {
                if (isBetweenWords && key.isNotEmpty()) key.append(' ')
                isBetweenWords = false
                key.append(ch)
            }
            '\'', '’', '‘' -> Unit
            else -> isBetweenWords = true
        }
    }
    return key.toString()
}

/** The text between spaces, in which whole words can be found without copying it for every search. */
internal fun padded(latinKey: String) = " $latinKey "

/** How well an entry matches, and where if that is not visible on its card. */
private class Match(val score: Int, val source: MatchSource? = null)

/**
 * In-memory dictionary search over Burmese (Unicode or Zawgyi), romanization, English, slang and
 * example sentences. Plain Kotlin with no Android dependencies, so it is covered by unit tests.
 */
class DictionarySearch(val entries: List<DictionaryEntry>) {

    private val index = entries.map(::IndexedEntry)

    /** Words of the English texts, to tell "let" apart from a romanized လက် (let). */
    private val englishWords = entries.flatMap { entry ->
        (entry.exampleSentences.map { it.english } + entry.meaning).flatMap { latinKey(it).split(' ') }
    }.toSet()
    private val knownStems = index.flatMap { it.headwordStems }.toSet()

    /** Searches this dictionary together with the [extended] word list. */
    fun search(query: String, extended: ExtendedWords = ExtendedWords.Empty): SearchResult {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return SearchResult(matches = entries)

        val readings = zawgyiConverter.readingsOf(trimmed)
        val best = readings
            .map { it to rank(it.text, extended) }
            .filter { (reading, matches) ->
                matches.isNotEmpty() && (!reading.isUnlikely || matches.first().second.score >= PARTIAL_HEADWORD)
            }
            .maxByOrNull { (_, matches) -> matches.first().second.score }
        if (best != null) {
            val (reading, matches) = best
            return SearchResult(
                matches = matches.map { it.first },
                level = levelOf(matches.first().second.score),
                similar = if (matches.first().second.score < WHOLE_WORD) similarTo(readings, extended) else emptyList(),
                sources = matches.mapNotNull { (entry, match) -> match.source?.let { entry.id to it } }.toMap(),
                convertedQuery = reading.convertedText()
            )
        }
        return SearchResult(similar = similarTo(readings, extended), convertedQuery = readings.first().convertedText())
    }

    private fun similarTo(readings: List<QueryReading>, extended: ExtendedWords): List<DictionaryEntry> =
        readings.filterNot { it.isUnlikely }
            .map { SearchSimilarity.findSimilarEntries(index, it.text, others = extended.similarTo(it.text)) }
            .firstOrNull { it.isNotEmpty() }.orEmpty()

    private fun levelOf(score: Int) = when {
        score >= EXACT_WORD -> MatchLevel.EXACT
        score >= WHOLE_WORD -> MatchLevel.FOUND
        else -> MatchLevel.RELATED
    }

    private fun QueryReading.convertedText() = text.takeIf { isConverted }

    private fun rank(query: String, extended: ExtendedWords): List<Pair<DictionaryEntry, Match>> {
        val matcher = if (BurmeseText.containsBurmese(query)) burmeseMatcher(query) else latinMatcher(query)
        return index
            .mapNotNull { item -> matcher(item)?.let { item.entry to it } }
            .plus(extended.search(query).map { it.entry to Match(it.score) })
            .sortedWith(compareByDescending<Pair<DictionaryEntry, Match>> { it.second.score }.thenBy { it.first.id })
    }

    /** The most relevant longer text that contains [term]. */
    private fun IndexedEntry.matchInDetails(term: String, contains: (IndexedEntry.Detail) -> Boolean): Match? =
        details.filter(contains).maxByOrNull { it.score }
            ?.let { Match(it.score, MatchSource(it.field, it.text, term)) }

    private fun burmeseMatcher(query: String): (IndexedEntry) -> Match? {
        val key = BurmeseText.key(query)
        if (key.isEmpty()) return { null }

        // Use the least altered form that is a known word, so a real word is never over-stripped.
        val stem = firstKnownStem(BurmeseText.stemsOf(key))
            ?: firstKnownStem(BurmeseText.stemsIgnoringPartialEnding(key))

        // သွား is both "tooth" and the stem of "go": သွားမယ် means going, သွားတွေ means teeth.
        val isVerbForm = stem != null && stem != key && NOUN_ENDINGS.none(key::endsWith)

        // A single leftover syllable (စား from စားတယ်) appears inside many unrelated words, so
        // sentences are only searched for what was typed, or for stems of two syllables or more.
        // A lone letter or ending is in nearly every sentence, so it is not searched for at all.
        val forms = BurmeseText.endingsRemoved(key)
        val textTerm = forms.last().takeIf {
            it.length > 1 && !BurmeseText.isOnlyAnEnding(it) &&
                (forms.size == 1 || BurmeseText.syllableCount(it) >= 2)
        }

        // ထမင်းစားတယ် is not an entry, but ထမင်း and စားတယ် are.
        val parts = if (stem == null) knownParts(forms.last()) else emptySet()

        return { item ->
            when {
                item.headword == key -> Match(100)
                stem != null && stem in item.headwordStems -> Match(if (isVerbForm && item.isVerbOrAdjective) 96 else 95)
                // Still being typed, or the shorter word is missing: not counted as finding the word.
                item.headword.startsWith(key) ->
                    Match(if (BurmeseText.syllableCount(key) >= 2) WHOLE_WORD else PARTIAL_HEADWORD)
                textTerm != null && item.headwordStems.any { BurmeseText.containsWholeSyllables(it, textTerm) } -> Match(65)
                item.headwordStems.any { it in parts } -> Match(50 + item.headword.length.coerceAtMost(14))
                textTerm == null -> null
                else -> item.matchInDetails(textTerm) { BurmeseText.containsWholeSyllables(it.burmeseKey, textTerm) }
            }
        }
    }

    /** Dictionary words inside [key], taking the longest ones first and never overlapping. */
    private fun knownParts(key: String): Set<String> {
        val found = mutableSetOf<String>()
        var rest = key
        for (part in BurmeseText.partsOf(key)) {
            if (part.isEmpty() || part !in knownStems || BurmeseText.isOnlyAnEnding(part)) continue
            if (!BurmeseText.containsWholeSyllables(rest, part)) continue
            found += part
            rest = rest.replaceFirst(part, " ")
        }
        // A lone syllable is often just a piece of a longer unknown word, unless everything is explained.
        return if (rest.isBlank()) found else found.filter { BurmeseText.syllableCount(it) >= 2 }.toSet()
    }

    private fun firstKnownStem(stems: List<String>): String? =
        stems.firstOrNull { it in knownStems }

    private fun latinMatcher(query: String): (IndexedEntry) -> Match? {
        val key = latinKey(query)
        if (key.isEmpty()) return { null }
        val compact = key.replace(" ", "")
        val loose = looseSound(query)
        val words = EnglishWords.contentWords(key.split(' ')).map(::QueryWord)
        val longest = words.maxBy { it.text.length }.text
        val romanizationScore = if (key in englishWords) PARTIAL_HEADWORD else 88
        val wholeWord = padded(key)
        val wordStart = " $key"
        val longForms = words.singleOrNull()?.forms.orEmpty().filter { it.length > 2 }.map { it to padded(it) }
        val mayBeScattered = words.size > 1 && words.none { EnglishWords.isFiller(it.text) }

        return { item ->
            val english = item.englishPhrases.maxOfOrNull { phraseScore(words, it, item.isAdjective) } ?: 0
            when {
                key in item.english -> Match(90)
                key in item.slang -> Match(87)
                english >= WHOLE_WORD -> Match(english)
                compact == item.romanization -> Match(romanizationScore, item.pronunciation())
                item.slangPhrases.any { phraseScore(words, it, false) >= EXACT_WORD } -> Match(EXACT_WORD)
                (loose.length >= 4 || (loose.length == 3 && loose.endsWith("T"))) && loose == item.looseRomanization -> Match(EXACT_WORD, item.pronunciation())
                key.length >= 2 && item.english.any { it.startsWith(key) } -> Match(68)
                compact.length >= 2 && item.romanization.startsWith(compact) -> Match(66, item.pronunciation())
                key.length < 2 -> null
                item.slang.any { it.startsWith(key) } -> Match(64)
                item.paddedSlang.any { it.contains(wordStart) } -> Match(60)
                item.paddedEnglish.any { it.contains(wordStart) } -> Match(55)
                english > 0 -> Match(english)
                else -> item.matchInDetails(key) { it.paddedLatin.contains(wholeWord) }
                    ?: item.matchInDetails(key) { key.length >= 4 && it.paddedLatin.contains(wordStart) }?.lowered()
                    ?: words.singleOrNull()?.let {
                        longForms.firstNotNullOfOrNull { (form, wholeForm) ->
                            item.matchInDetails(form) { it.paddedLatin.contains(wholeForm) }?.lowered()
                        }
                    }
                    ?: longest.takeIf { mayBeScattered }?.let { term ->
                        item.matchInDetails(term) { text -> words.all { it.forms.any(text.latinWords::contains) } }?.lowered()
                    }
            }
        }
    }

    private class QueryWord(val text: String) {
        val forms = EnglishWords.baseForms(text)
        val adjectives = EnglishWords.adjectiveBases(text)
        val synonyms = EnglishWords.synonymsOf(text)
    }

    /** Compares the meaningful words of the query with those of a headword; 0 when none are shared. */
    private fun phraseScore(query: List<QueryWord>, phrase: Phrase, isAdjective: Boolean): Int {
        var penalty = 0
        val shared = query.count { word ->
            val cost = phrase.words.minOf { target ->
                when {
                    word.text == target.text -> 0
                    target.text in word.forms -> 1
                    isAdjective && target.text in word.adjectives -> 2
                    word.forms.any(target.forms::contains) -> 3
                    target.text in word.synonyms -> 4
                    else -> NO_MATCH
                }
            }
            if (cost < NO_MATCH) penalty += cost
            cost < NO_MATCH
        }
        val extraWords = (phrase.words.size - shared).coerceIn(0, 3)
        return when {
            shared == 0 -> 0
            shared == query.size && extraWords == 0 && !(phrase.hasFiller && query.size == 1) -> 86 - penalty.coerceAtMost(6)
            shared == query.size -> 78 - extraWords - penalty.coerceAtMost(3)
            // Only part of the query is an entry: "chicken rice" -> Chicken, Rice.
            extraWords == 0 -> 50 + shared
            else -> 0
        }
    }

    private fun Match.lowered() = Match(score - 20, source)

    /** Cards do not show the romanization, so a match there has to be explained. */
    private fun IndexedEntry.pronunciation() =
        MatchSource("pronunciation", entry.romanization, latinKey(entry.romanization))

    companion object {
        private const val EXACT_WORD = 80
        private const val WHOLE_WORD = 72
        private const val PARTIAL_HEADWORD = 70
        private const val NO_MATCH = 99

        /** Plurals and case markers, in the simplified spelling of [BurmeseText.key]. */
        private val NOUN_ENDINGS = listOf("တွေ", "များ", "လေး", "ကို", "က", "မှာ").map(BurmeseText::key)

        /** Loading the detection model is slow enough to do only once. */
        private val zawgyiConverter by lazy { ZawgyiConverter() }

        /** Loads the detection model ahead of time, so that the first search does not wait for it. */
        fun prepare() {
            zawgyiConverter
        }
    }
}
