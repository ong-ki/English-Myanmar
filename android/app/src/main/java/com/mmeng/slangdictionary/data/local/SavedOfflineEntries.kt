package com.mmeng.slangdictionary.data.local

import com.mmeng.slangdictionary.data.ai.SearchAssistantAnswer
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.model.ExampleSentence
import java.security.MessageDigest

/**
 * Converts a Gemini AI search result into a persistent offline [DictionaryEntry] stored in Room
 * under a deterministic negative ID so it is searchable offline, bookmarked, deduplicated,
 * and never collides with bundled seed entries or `extended_words.tsv`.
 */
object SavedOfflineEntries {
    private val WHITESPACE = Regex("\\s+")

    /** Minimum negative offset so saved offline AI IDs stay distinct from transient session IDs. */
    private const val ID_BASE = 100_000

    fun canonicalTerm(answer: SearchAssistantAnswer, fallbackQuery: String): String =
        normalize(answer.correctedSentence.ifBlank { answer.query.ifBlank { fallbackQuery } })

    fun normalize(raw: String): String = raw.trim().replace(WHITESPACE, " ")

    /** Deterministic negative ID (< -100_000) for a normalized term, preventing duplicate rows. */
    fun stableIdFor(term: String): Int {
        val cleaned = normalize(term).lowercase()
        val digest = MessageDigest.getInstance("SHA-256").digest(cleaned.toByteArray(Charsets.UTF_8))
        val positive30 = ((digest[0].toInt() and 0x3F) shl 24) or
            ((digest[1].toInt() and 0xFF) shl 16) or
            ((digest[2].toInt() and 0xFF) shl 8) or
            (digest[3].toInt() and 0xFF)
        return -(ID_BASE + positive30)
    }

    fun isAlreadySaved(
        term: String,
        existingEntries: List<DictionaryEntry>
    ): Boolean {
        val cleaned = normalize(term)
        if (cleaned.isEmpty()) return false
        val targetId = stableIdFor(cleaned)
        return existingEntries.any {
            it.id == targetId || it.englishWord.equals(cleaned, ignoreCase = true)
        }
    }

    fun toDictionaryEntry(
        answer: SearchAssistantAnswer,
        fallbackQuery: String
    ): DictionaryEntry? {
        val headword = canonicalTerm(answer, fallbackQuery)
        if (headword.isEmpty()) return null

        val burmese = normalize(answer.correctedBurmese.ifBlank { answer.summaryBurmese })
        val partOfSpeech = normalize(answer.partOfSpeech).ifBlank {
            if (' ' in headword) "Expression" else "Word"
        }

        val meaningLines = buildList {
            if (answer.summaryEnglish.isNotBlank()) add(normalize(answer.summaryEnglish))
            if (answer.summaryBurmese.isNotBlank() && normalize(answer.summaryBurmese) != burmese) {
                add(normalize(answer.summaryBurmese))
            }
            if (answer.tenseBreakdown.isNotEmpty()) {
                val tenseSummary = answer.tenseBreakdown
                    .filter { it.label.isNotBlank() && it.form.isNotBlank() }
                    .joinToString(" · ") { "${it.label}: ${it.form}" }
                if (tenseSummary.isNotBlank()) add(tenseSummary)
            }
            if (isEmpty() && burmese.isNotBlank()) add(burmese)
        }

        val usageParts = buildList {
            if (answer.grammarIssues.isNotEmpty()) {
                answer.grammarIssues.forEach { issue ->
                    val piece = listOf(issue.issue, issue.correction, issue.burmeseNote)
                        .map(::normalize)
                        .filter { it.isNotEmpty() }
                        .joinToString(" — ")
                    if (piece.isNotEmpty()) add("• $piece")
                }
            }
            if (answer.registerAndNuance.isNotBlank()) {
                add(normalize(answer.registerAndNuance))
            }
        }

        val seenSentences = HashSet<String>()
        val examples = buildList {
            answer.tenseBreakdown.forEach { tense ->
                val en = normalize(tense.exampleEnglish)
                if (en.isNotEmpty() && seenSentences.add(en.lowercase())) {
                    add(ExampleSentence(english = en, burmese = normalize(tense.exampleBurmese)))
                }
            }
            answer.naturalExpressions.forEach { expr ->
                val en = normalize(expr.english)
                if (en.isNotEmpty() && seenSentences.add(en.lowercase())) {
                    add(ExampleSentence(english = en, burmese = normalize(expr.burmese)))
                }
            }
        }

        return DictionaryEntry(
            id = stableIdFor(headword),
            burmeseWord = burmese.ifBlank { headword },
            romanization = "",
            englishWord = headword,
            partOfSpeech = partOfSpeech,
            meaning = meaningLines.joinToString("\n").ifBlank { burmese.ifBlank { headword } },
            usageNote = usageParts.joinToString("\n"),
            localSlang = emptyList(),
            exampleSentences = examples,
            pronunciation = answer.pronunciation.trim().trim('/'),
            isBookmarked = true
        )
    }
}
