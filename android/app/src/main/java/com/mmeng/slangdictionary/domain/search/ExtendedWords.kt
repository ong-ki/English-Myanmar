package com.mmeng.slangdictionary.domain.search

import com.mmeng.slangdictionary.domain.SearchSimilarity
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.model.ExampleSentence
import com.mmeng.slangdictionary.domain.model.SlangItem

/**
 * The large word list behind the main dictionary: a meaning for most English words, and sentences or
 * phrases for many. It is far bigger, so it is looked up through maps instead of comparing every entry.
 */
class ExtendedWords private constructor(private val items: List<Item>) {

    private class Item(
        /** Without slang and sentences, which only the page of a word needs. */
        val entry: DictionaryEntry,
        val keys: List<String>,
        private val slang: String,
        private val sentences: String,
        /** IPA without the slashes, or empty. */
        val pronunciation: String
    ) {
        val key = keys.first()
        val paddedKey = if (' ' in key) padded(key) else key

        fun fullEntry() = entry.copy(
            pronunciation = pronunciation,
            localSlang = slang.unpack().map { (term, register, context, note, english, burmese, audio) ->
                SlangItem(term, register, context, note, english, burmese, audio.ifEmpty { null })
            },
            exampleSentences = sentences.unpack().map { (english, burmese) -> ExampleSentence(english, burmese) }
        )

        private fun String.unpack() = if (isEmpty()) emptyList() else split('|').map { it.split('~') }
    }

    /** One meaning of [item], as compared with a Burmese query. */
    private class Meaning(val item: Item, val key: String, val stem: String)

    /** An entry and how well it matches, on the scale of [DictionarySearch]. */
    internal class Hit(val entry: DictionaryEntry, val score: Int)

    private val byKey: Map<String, List<Item>> =
        items.flatMap { item -> item.keys.map { it to item } }.groupBy({ it.first }, { it.second })
    private val sorted = items.sortedBy { it.key }
    private val phrases = items.filter { ' ' in it.key }

    private val meanings: List<Meaning> by lazy {
        items.flatMap { item ->
            item.entry.meaning.split('\n').filter(BurmeseText::containsBurmese).map { line ->
                val key = BurmeseText.key(line)
                Meaning(item, key, WRITTEN_ENDINGS.firstOrNull(key::endsWith)?.let(key::removeSuffix) ?: key)
            }
        }
    }

    /** Does the slow part of the first Burmese search ahead of time. */
    fun prepare() {
        meanings.size
    }

    /** How [englishWord] is said, for a word of the main dictionary that has none of its own. */
    fun pronunciationOf(englishWord: String): String =
        byKey[latinKey(englishWord)]?.firstNotNullOfOrNull { it.pronunciation.ifEmpty { null } }.orEmpty()

    /** The whole entry, including the slang and sentences that search results leave out. */
    fun find(id: Int): DictionaryEntry? = items.getOrNull(id - FIRST_ID)?.fullEntry()

    /** Finds an exact extended dictionary entry by its English headword, if present. */
    fun findByEnglishWord(englishWord: String): DictionaryEntry? {
        val key = latinKey(englishWord)
        if (key.isEmpty()) return null
        return byKey[key]?.firstOrNull()?.fullEntry()
    }

    /** Picks a random extended entry not in [excludeWordsLower], using O(1) random probes first. */
    fun randomEntry(
        excludeWordsLower: Set<String> = emptySet(),
        random: kotlin.random.Random = kotlin.random.Random.Default
    ): DictionaryEntry? {
        if (items.isEmpty()) return null
        repeat(24) {
            val candidate = items[random.nextInt(items.size)]
            if (candidate.entry.englishWord.lowercase() !in excludeWordsLower) {
                return candidate.fullEntry()
            }
        }
        val remaining = items.filter { it.entry.englishWord.lowercase() !in excludeWordsLower }
        return if (remaining.isNotEmpty()) {
            remaining[random.nextInt(remaining.size)].fullEntry()
        } else {
            items[random.nextInt(items.size)].fullEntry()
        }
    }

    internal fun search(query: String): List<Hit> {
        if (items.isEmpty()) return emptyList()
        val hits = if (BurmeseText.containsBurmese(query)) searchMeanings(query) else searchHeadwords(query)
        return hits.distinctBy { it.entry.id } // the best one of each entry comes first
    }

    private fun searchHeadwords(query: String): List<Hit> {
        val key = latinKey(query)
        if (key.isEmpty()) return emptyList()
        val words = key.split(' ')
        val rest = words.drop(1).joinToString("") { " $it" }
        val otherForms = (EnglishWords.baseForms(words[0]) + EnglishWords.adjectiveBases(words[0])).map { it + rest }

        val wholeWord = padded(key)

        return buildList {
            byKey[key]?.forEach { add(Hit(it.entry, EXACT)) }
            otherForms.forEach { form -> byKey[form]?.forEach { add(Hit(it.entry, OTHER_FORM)) } }
            if (key.length < 2) return@buildList
            startingWith(key).forEach { add(Hit(it.entry, STARTS_WITH)) }
            phrases.asSequence().filter { it.paddedKey.contains(wholeWord) }.take(LIMIT).forEach { add(Hit(it.entry, IN_PHRASE)) }
            // A whole sentence is not an entry, but its words are.
            if (words.size > 1) {
                words.filterNot(EnglishWords::isFiller).flatMap { word -> EnglishWords.baseForms(word) }
                    .forEach { form -> byKey[form]?.forEach { add(Hit(it.entry, WORD_OF_QUERY)) } }
            }
        }
    }

    /** The shortest words that start with [key]; those are the likeliest to be meant. */
    private fun startingWith(key: String): List<Item> {
        val from = sorted.binarySearchBy(key) { it.key }.let { if (it < 0) -it - 1 else it }
        return sorted.subList(from, sorted.size).asSequence()
            .takeWhile { it.key.startsWith(key) }
            .sortedBy { it.key.length }
            .take(LIMIT)
            .toList()
    }

    private fun searchMeanings(query: String): List<Hit> {
        val key = BurmeseText.key(query)
        if (key.isEmpty() || BurmeseText.isOnlyAnEnding(key)) return emptyList()
        val stem = BurmeseText.endingsRemoved(key).last()
        val same = mutableListOf<Hit>()
        val containing = mutableListOf<Meaning>()
        for (meaning in meanings) {
            when {
                meaning.key == key -> same += Hit(meaning.item.entry, SAME_MEANING)
                meaning.stem == stem -> same += Hit(meaning.item.entry, SAME_STEM)
                key.length > 1 && BurmeseText.containsWholeSyllables(meaning.key, key) -> containing += meaning
            }
        }
        return same.sortedByDescending { it.score }.take(LIMIT) +
            containing.sortedBy { it.key.length }.take(LIMIT).map { Hit(it.item.entry, IN_MEANING) }
    }

    /** Likely spellings of a mistyped English word, with how similar they are. */
    internal fun similarTo(query: String): List<Pair<DictionaryEntry, Double>> {
        val key = latinKey(query)
        if (key.length < 4) return emptyList()
        return sorted.asSequence()
            .filter { it.key[0] == key[0] && it.key.length in key.length - 2..key.length + 2 }
            .map { it.entry to SearchSimilarity.ofLatin(key, it.key) }
            .filter { it.second >= SearchSimilarity.MIN_SIMILARITY }
            .toList()
    }

    companion object {
        /** Ids from here on belong to this list; the main dictionary stays far below. */
        const val FIRST_ID = 100_000

        val Empty = ExtendedWords(emptyList())

        private const val LIMIT = 30

        // Just below the same kind of match in the main dictionary, which has more to show.
        private const val EXACT = 89
        private const val SAME_MEANING = 89
        private const val OTHER_FORM = 84
        private const val SAME_STEM = 83
        private const val STARTS_WITH = 67
        private const val IN_PHRASE = 54
        private const val WORD_OF_QUERY = 51
        private const val IN_MEANING = 45

        /** This list is in written Burmese: စားသည်, where people type စားတယ်. */
        private val WRITTEN_ENDINGS = listOf("ခြင်း", "သည်", "သော", "စွာ").map(BurmeseText::key)
        private operator fun <T> List<T>.component6() = this[5]
        private operator fun <T> List<T>.component7() = this[6]

        private val NOTE_IN_BRACKETS = Regex("\\(.*?\\)")

        /** Reads the lines written by tools/import_ornagai.py; older lists have no 8th column, the pronunciation. */
        fun parse(lines: Sequence<String>): ExtendedWords = ExtendedWords(
            lines.filter { it.isNotEmpty() }.mapIndexed { index, line ->
                val fields = line.split('\t')
                val (headword, type, short, meaning, others) = fields
                val entry = DictionaryEntry(
                    id = FIRST_ID + index,
                    burmeseWord = short,
                    englishWord = headword,
                    partOfSpeech = type,
                    meaning = meaning.replace('|', '\n'),
                    usageNote = "",
                    localSlang = emptyList(),
                    exampleSentences = emptyList()
                )
                val names = listOf(if ('(' in headword) headword.replace(NOTE_IN_BRACKETS, "").ifBlank { headword } else headword) + others.split(';')
                Item(entry, names.map(::latinKey).filter { it.isNotEmpty() }.distinct().ifEmpty { listOf(headword.lowercase()) }, fields[5], fields[6], fields.getOrElse(7) { "" })
            }.toList()
        )
    }
}
