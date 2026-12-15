package com.mmeng.slangdictionary.domain.search

import com.mmeng.slangdictionary.domain.model.DictionaryEntry

/** The time groups shown in the Related section of a word's detail page. */
enum class RelatedTime(val title: String) {
    PRESENT("Present"),
    PAST("Past"),
    FUTURE("Future"),
    /** Forms such as "-ing", comparatives and phrases, where a time cannot be said confidently. */
    OTHER("Other forms")
}

data class RelatedGroup(val time: RelatedTime, val entries: List<DictionaryEntry>)

/**
 * Finds dictionary entries close to [entry] and sorts them by time.
 *
 * Pure Kotlin: no Android or Compose dependency, so it is unit tested like the rest of the search code.
 * The candidate words come from the same search index the app uses, and a word is only kept when it is
 * actually a form or a phrase of the headword, so unrelated matches never reach the screen.
 */
object RelatedWords {

    private const val MAX_PER_GROUP = 6
    private const val MAX_MATCHES_PER_QUERY = 12

    /** Irregular forms that are plurals or comparisons, not tenses: children, feet, better. */
    private val NOT_A_TENSE = setOf(
        "children", "men", "women", "feet", "teeth", "mice", "wives", "knives", "lives", "leaves", "people",
        "tomatoes", "potatoes", "better", "best", "worse", "worst"
    )
    private val PRESENT_FORMS = setOf("is", "am", "are", "has", "does", "goes")
    private val PAST_ENDING_IN_S = setOf("was")

    fun groups(
        entry: DictionaryEntry,
        search: DictionarySearch,
        extended: ExtendedWords = ExtendedWords.Empty
    ): List<RelatedGroup> {
        // A phrase has no tenses of its own, and its words would bring in unrelated entries.
        val headword = alternatives(entry.englishWord).firstOrNull { ' ' !in it } ?: return emptyList()

        val found = LinkedHashMap<Int, DictionaryEntry>()
        fun collect(query: String) {
            for (candidate in search.search(query, extended).matches.take(MAX_MATCHES_PER_QUERY)) {
                if (candidate.id != entry.id) found.putIfAbsent(candidate.id, candidate)
            }
        }

        collect(headword)
        val base = baseOf(headword, found.values.flatMapTo(HashSet()) { alternatives(it.englishWord) })
        for (query in queries(headword, base)) collect(query)

        // Each entry with the alternative of its headword that is related: "Bake / Roast" is here as "bake".
        val grouped = RelatedTime.entries.associateWith { mutableListOf<Pair<String, DictionaryEntry>>() }
        for (candidate in found.values) {
            val keys = alternatives(candidate.englishWord)
            if (headword in keys) continue
            val key = keys.firstOrNull { isRelated(it, base) } ?: continue
            grouped.getValue(timeOf(key, candidate, base)) += key to candidate
        }
        return RelatedTime.entries.mapNotNull { time ->
            // Single words first ("eating"), then phrases ("eat humble pie"), each in the order they were found.
            val entries = grouped.getValue(time)
                .sortedBy { (key, _) -> ' ' in key }
                .map { (_, candidate) -> candidate }
                .take(MAX_PER_GROUP)
            if (entries.isEmpty()) null else RelatedGroup(time, entries)
        }
    }

    /**
     * The plain word [headword] is a form of. Regular endings only give guesses ("baked" may be "bak" or
     * "bake"), so a guess is only taken when the dictionary has it as a headword.
     */
    private fun baseOf(headword: String, knownHeadwords: Set<String>): String =
        EnglishWords.irregularBaseOf(headword)
            ?: EnglishWords.baseForms(headword).filter { it != headword && it in knownHeadwords }.minByOrNull(String::length)
            ?: headword

    /**
     * The dictionary base, every form of it, and a future with "will". Each form is searched on its own:
     * a search for "eat" is led by idioms ("eat humble pie"), so "eats" would not be among its first matches.
     */
    private fun queries(headword: String, base: String): List<String> =
        (listOf(base) + EnglishWords.formsOf(base) + "will $base")
            .filter { it != headword }
            .distinct()

    /** "Be / Happen" -> [be, happen]: a third of the headwords give alternatives like this. Notes in brackets are dropped. */
    private fun alternatives(text: String): List<String> =
        text.replace(BRACKETED_NOTE, " ").split('/', ',').map { latinKey(it).trim() }.filter(String::isNotEmpty)

    private val BRACKETED_NOTE = Regex("\\(.*?\\)")

    /** A match is related only when one of its words is the base, a form of it, or a hyphenated variant. */
    private fun isRelated(key: String, base: String): Boolean = key.split(' ').any { word ->
        word == base || word.startsWith("$base-") || word.endsWith("-$base") || isFormOf(word, base) ||
            EnglishWords.adjectiveBases(word).contains(base)
    }

    private fun isFormOf(word: String, base: String) = word != base && EnglishWords.baseForms(word).contains(base)

    private fun timeOf(key: String, candidate: DictionaryEntry, base: String): RelatedTime {
        val words = key.split(' ')
        if (words.first() in setOf("will", "shall") || key.startsWith("going to ")) return RelatedTime.FUTURE

        // The dictionary writes "Past tense" and "Past participle" as labels above the meanings.
        val labels = candidate.meaning.lineSequence().map(String::trim).filter { it.isNotEmpty() && !it.startsWith("• ") }
        if (labels.any { it == "Past tense" || it == "Past participle" }) return RelatedTime.PAST

        // The verb "eat" itself is the present. The noun "child", and a phrase that only uses the base
        // ("eat out"), are listed with the other forms.
        val isVerb = candidate.partOfSpeech.equals("Verb", ignoreCase = true)
        val form = words.firstOrNull { isFormOf(it, base) }
            ?: return if (key == base && isVerb) RelatedTime.PRESENT else RelatedTime.OTHER
        return when {
            form in NOT_A_TENSE -> RelatedTime.OTHER
            form in PRESENT_FORMS -> RelatedTime.PRESENT
            form in PAST_ENDING_IN_S -> RelatedTime.PAST
            form.endsWith("ing") -> RelatedTime.OTHER
            // "eats" is present, but "cars" is a plural: only a verb's -s form says something about time.
            form.endsWith("s") && !form.endsWith("ss") -> if (isVerb) RelatedTime.PRESENT else RelatedTime.OTHER
            else -> RelatedTime.PAST
        }
    }
}
