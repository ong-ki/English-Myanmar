package com.mmeng.slangdictionary.data.ai

import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates user API key validation, offline detection, structured prompts, JSON parsing,
 * and in-memory session caching so revisiting words/queries does not consume free-tier quota.
 */
class GeminiRepository(
    private val settingsStore: GeminiSettingsStore,
    private val transport: GeminiTransport = OkHttpGeminiTransport(),
    private val isOnline: () -> Boolean,
    private val seenHistoryStore: GeminiSeenHistoryStore = InMemoryGeminiSeenHistoryStore()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val wordCache = ConcurrentHashMap<String, CachedEntry<WordExplanation>>()
    private val wordFixCache = ConcurrentHashMap<String, CachedEntry<BilingualEntryFix>>()
    private val searchCache = ConcurrentHashMap<String, CachedEntry<SearchAssistantAnswer>>()
    private val searchHintsCache = ConcurrentHashMap<String, List<String>>()
    @Volatile
    private var searchHintsCooldownUntilMs: Long = 0L
    private val featuredWordsCache = ConcurrentHashMap<String, List<RandomWordSuggestion>>()
    @Volatile
    private var featuredWordsCooldownUntilMs: Long = 0L
    private val randomLock = Any()
    private val randomQueue = ArrayDeque<RandomWordSuggestion>()
    private val seenRandomWords = LinkedHashSet<String>()

    private data class CachedEntry<T>(val data: T, val modelId: String)

    fun getCachedWordExplanation(entry: DictionaryEntry): GeminiResult.Success<WordExplanation>? {
        val modelId = settingsStore.modelId.value
        val cached = wordCache[wordCacheKey(entry, modelId)] ?: return null
        return GeminiResult.Success(data = cached.data, fromCache = true, modelId = cached.modelId)
    }

    fun getCachedSearchAnswer(query: String): GeminiResult.Success<SearchAssistantAnswer>? {
        val cleaned = normalizeQuery(query)
        if (cleaned.isEmpty()) return null
        val modelId = settingsStore.modelId.value
        val cached = searchCache[searchCacheKey(cleaned, modelId)] ?: return null
        return GeminiResult.Success(data = cached.data, fromCache = true, modelId = cached.modelId)
    }

    fun resetCooldowns() {
        searchHintsCooldownUntilMs = 0L
        featuredWordsCooldownUntilMs = 0L
    }

    fun seenShowcaseWordsSnapshot(): Set<String> = seenHistoryStore.seenShowcaseWords().toSet()

    fun recordDisplayedShowcase(word: String, exampleEnglish: String = "") {
        seenHistoryStore.recordSeenShowcase(
            words = listOf(word),
            sentences = if (exampleEnglish.isNotBlank()) listOf(exampleEnglish) else emptyList()
        )
    }

    /**
     * Automatically fetches a compact batch of Gemini-curated featured showcase words once per
     * session/model for the rotating showcase below the search bar, avoiding previously seen
     * words and example sentences and applying rate-limit backoff.
     */
    suspend fun getFeaturedWords(nowMs: Long = System.currentTimeMillis()): GeminiResult<List<RandomWordSuggestion>> {
        val apiKey = settingsStore.apiKey.value
        if (apiKey.isBlank()) return GeminiResult.Failure(GeminiError.MissingApiKey)

        val modelId = settingsStore.modelId.value
        featuredWordsCache[modelId]?.let { cached ->
            return GeminiResult.Success(data = cached, fromCache = true, modelId = modelId)
        }

        if (!isOnline()) return GeminiResult.Failure(GeminiError.Offline)
        if (nowMs < featuredWordsCooldownUntilMs) {
            return GeminiResult.Failure(GeminiError.RateLimited())
        }

        val persistedWords = seenHistoryStore.seenShowcaseWords()
        val persistedSentences = seenHistoryStore.seenShowcaseSentences()
        val sessionWords = synchronized(randomLock) { seenRandomWords.toList() }
        val avoidWords = (persistedWords + sessionWords).distinct().takeLast(25)
        val avoidSentences = persistedSentences.takeLast(12)
        val seenWordSet = (persistedWords + sessionWords).toSet()
        val seenSentenceSet = persistedSentences.toSet()

        val prompt = buildFeaturedWordsPrompt(avoidWords, avoidSentences)
        return when (val response = transport.generateJson(apiKey, modelId, RANDOM_SYSTEM_PROMPT, prompt)) {
            is GeminiTransportResult.Error -> {
                val backoffMs = if (response.error is GeminiError.RateLimited) {
                    (response.error.retryAfterSeconds?.toLong()?.coerceAtLeast(60L) ?: 180L) * 1_000L
                } else {
                    60_000L
                }
                featuredWordsCooldownUntilMs = nowMs + backoffMs
                GeminiResult.Failure(response.error)
            }
            is GeminiTransportResult.Success -> {
                when (val parsed = parseRandomWordBatch(response.text)) {
                    is GeminiResult.Success -> {
                        val showcaseReady = parsed.data.filter {
                            it.englishWord.isNotBlank() &&
                                it.burmeseWord.isNotBlank() &&
                                it.exampleEnglish.isNotBlank()
                        }
                        if (showcaseReady.isEmpty()) {
                            featuredWordsCooldownUntilMs = nowMs + 60_000L
                            GeminiResult.Failure(GeminiError.Parse("Featured words response had no showcase items."))
                        } else {
                            val unseen = showcaseReady.filter { item ->
                                GeminiSeenHistoryStore.normalize(item.englishWord) !in seenWordSet &&
                                    GeminiSeenHistoryStore.normalize(item.exampleEnglish) !in seenSentenceSet
                            }
                            // Safe wrap if all returned items collided with seen history.
                            val selected = unseen.ifEmpty { showcaseReady }
                            featuredWordsCache[modelId] = selected
                            seenHistoryStore.recordSeenShowcase(
                                words = selected.map { it.englishWord },
                                sentences = selected.map { it.exampleEnglish }
                            )
                            synchronized(randomLock) {
                                selected.forEach { seenRandomWords.add(normalizeQuery(it.englishWord).lowercase()) }
                            }
                            GeminiResult.Success(data = selected, fromCache = false, modelId = modelId)
                        }
                    }
                    is GeminiResult.Failure -> {
                        featuredWordsCooldownUntilMs = nowMs + 60_000L
                        parsed
                    }
                }
            }
        }
    }

    /**
     * Fetches short dynamic search-bar hint suggestions from Gemini once per session/model,
     * avoiding previously shown hints and applying a cooldown after rate limits or errors.
     */
    suspend fun getSearchHints(nowMs: Long = System.currentTimeMillis()): GeminiResult<List<String>> {
        val apiKey = settingsStore.apiKey.value
        if (apiKey.isBlank()) return GeminiResult.Failure(GeminiError.MissingApiKey)

        val modelId = settingsStore.modelId.value
        searchHintsCache[modelId]?.let { cached ->
            return GeminiResult.Success(data = cached, fromCache = true, modelId = modelId)
        }

        if (!isOnline()) return GeminiResult.Failure(GeminiError.Offline)
        if (nowMs < searchHintsCooldownUntilMs) {
            return GeminiResult.Failure(GeminiError.RateLimited())
        }

        val previouslySeen = seenHistoryStore.seenHints()
        val previouslySeenSet = previouslySeen.toSet()
        val prompt = buildSearchHintsPrompt(previouslySeen.takeLast(20))
        return when (val response = transport.generateJson(apiKey, modelId, HINTS_SYSTEM_PROMPT, prompt)) {
            is GeminiTransportResult.Error -> {
                val backoffMs = if (response.error is GeminiError.RateLimited) {
                    (response.error.retryAfterSeconds?.toLong()?.coerceAtLeast(60L) ?: 180L) * 1_000L
                } else {
                    60_000L
                }
                searchHintsCooldownUntilMs = nowMs + backoffMs
                GeminiResult.Failure(response.error)
            }
            is GeminiTransportResult.Success -> {
                when (val parsed = parseSearchHints(response.text)) {
                    is GeminiResult.Success -> {
                        val unseen = parsed.data.filter { GeminiSeenHistoryStore.normalize(it) !in previouslySeenSet }
                        // Safe wrap: if every returned hint was already seen, use the parsed batch cleanly.
                        val selected = unseen.ifEmpty { parsed.data }
                        searchHintsCache[modelId] = selected
                        seenHistoryStore.recordSeenHints(selected)
                        GeminiResult.Success(data = selected, fromCache = false, modelId = modelId)
                    }
                    is GeminiResult.Failure -> {
                        searchHintsCooldownUntilMs = nowMs + 60_000L
                        parsed
                    }
                }
            }
        }
    }

    fun recordSeenRandomWord(word: String) {
        val cleaned = normalizeQuery(word).lowercase()
        if (cleaned.isNotEmpty()) {
            synchronized(randomLock) { seenRandomWords.add(cleaned) }
        }
    }

    fun seenRandomWordsSnapshot(): Set<String> = synchronized(randomLock) { seenRandomWords.toSet() }

    fun remainingRandomQueueSize(): Int = synchronized(randomLock) { randomQueue.size }

    /**
     * Returns a fresh random English word/slang/phrase from Gemini, popping immediately from the
     * in-memory session queue when available and fetching a fresh batch of 5 otherwise.
     */
    suspend fun nextRandomWord(extraExclude: Set<String> = emptySet()): GeminiResult<RandomWordSuggestion> {
        val apiKey = settingsStore.apiKey.value
        if (apiKey.isBlank()) return GeminiResult.Failure(GeminiError.MissingApiKey)

        val excludedLower = extraExclude.map { normalizeQuery(it).lowercase() }.toSet()
        val queued = synchronized(randomLock) {
            var match: RandomWordSuggestion? = null
            while (randomQueue.isNotEmpty()) {
                val candidate = randomQueue.removeFirst()
                val key = normalizeQuery(candidate.englishWord).lowercase()
                if (key.isNotEmpty() && key !in seenRandomWords && key !in excludedLower) {
                    seenRandomWords.add(key)
                    match = candidate
                    break
                }
            }
            match
        }
        if (queued != null) {
            return GeminiResult.Success(
                data = queued,
                fromCache = true,
                modelId = settingsStore.modelId.value
            )
        }

        if (!isOnline()) return GeminiResult.Failure(GeminiError.Offline)

        val modelId = settingsStore.modelId.value
        val avoidList = synchronized(randomLock) {
            (seenRandomWords + excludedLower).toList().takeLast(25)
        }
        val prompt = buildRandomWordsPrompt(avoidList)
        return when (val response = transport.generateJson(apiKey, modelId, RANDOM_SYSTEM_PROMPT, prompt)) {
            is GeminiTransportResult.Error -> GeminiResult.Failure(response.error)
            is GeminiTransportResult.Success -> {
                when (val parsed = parseRandomWordBatch(response.text)) {
                    is GeminiResult.Failure -> parsed
                    is GeminiResult.Success -> {
                        val picked = synchronized(randomLock) {
                            val fresh = parsed.data.filter { item ->
                                val key = normalizeQuery(item.englishWord).lowercase()
                                key.isNotEmpty() && key !in seenRandomWords && key !in excludedLower
                            }
                            if (fresh.isEmpty()) {
                                null
                            } else {
                                val first = fresh.first()
                                seenRandomWords.add(normalizeQuery(first.englishWord).lowercase())
                                fresh.drop(1).forEach { randomQueue.addLast(it) }
                                first
                            }
                        }
                        if (picked == null) {
                            GeminiResult.Failure(GeminiError.Parse("Gemini did not return any new random words."))
                        } else {
                            GeminiResult.Success(data = picked, fromCache = false, modelId = modelId)
                        }
                    }
                }
            }
        }
    }

    /** Silently refills the session queue when online with an API key so the next shuffle is instant. */
    suspend fun prefetchRandomWordsIfLow(minQueueSize: Int = 1) {
        if (remainingRandomQueueSize() > minQueueSize) return
        val apiKey = settingsStore.apiKey.value
        if (apiKey.isBlank() || !isOnline()) return
        val modelId = settingsStore.modelId.value
        val avoidList = synchronized(randomLock) { seenRandomWords.toList().takeLast(25) }
        val response = transport.generateJson(apiKey, modelId, RANDOM_SYSTEM_PROMPT, buildRandomWordsPrompt(avoidList))
        if (response is GeminiTransportResult.Success) {
            val parsed = parseRandomWordBatch(response.text)
            if (parsed is GeminiResult.Success) {
                synchronized(randomLock) {
                    val existingKeys = randomQueue.map { normalizeQuery(it.englishWord).lowercase() }.toMutableSet()
                    parsed.data.forEach { item ->
                        val key = normalizeQuery(item.englishWord).lowercase()
                        if (key.isNotEmpty() && key !in seenRandomWords && existingKeys.add(key)) {
                            randomQueue.addLast(item)
                        }
                    }
                }
            }
        }
    }

    suspend fun fixEntryBilingual(
        entry: DictionaryEntry,
        forceRefresh: Boolean = false
    ): GeminiResult<BilingualEntryFix> {
        val modelId = settingsStore.modelId.value
        val cacheKey = "fix|${wordCacheKey(entry, modelId)}"
        if (!forceRefresh) {
            wordFixCache[cacheKey]?.let { cached ->
                return GeminiResult.Success(
                    data = cached.data,
                    fromCache = true,
                    modelId = cached.modelId
                )
            }
        }

        val apiKey = settingsStore.apiKey.value
        if (apiKey.isBlank()) return GeminiResult.Failure(GeminiError.MissingApiKey)
        if (!isOnline()) return GeminiResult.Failure(GeminiError.Offline)

        val prompt = buildBilingualFixPrompt(entry)
        return when (val response = transport.generateJson(apiKey, modelId, BILINGUAL_FIX_SYSTEM_PROMPT, prompt)) {
            is GeminiTransportResult.Error -> GeminiResult.Failure(response.error)
            is GeminiTransportResult.Success -> parseBilingualFix(response.text, entry).also { result ->
                if (result is GeminiResult.Success) {
                    wordFixCache[cacheKey] = CachedEntry(result.data, modelId)
                }
            }.let { result ->
                when (result) {
                    is GeminiResult.Success -> result.copy(fromCache = false, modelId = modelId)
                    is GeminiResult.Failure -> result
                }
            }
        }
    }

    suspend fun explainWord(
        entry: DictionaryEntry,
        forceRefresh: Boolean = false
    ): GeminiResult<WordExplanation> {
        val modelId = settingsStore.modelId.value
        val cacheKey = wordCacheKey(entry, modelId)
        if (!forceRefresh) {
            wordCache[cacheKey]?.let { cached ->
                return GeminiResult.Success(
                    data = cached.data,
                    fromCache = true,
                    modelId = cached.modelId
                )
            }
        }

        val apiKey = settingsStore.apiKey.value
        if (apiKey.isBlank()) return GeminiResult.Failure(GeminiError.MissingApiKey)
        if (!isOnline()) return GeminiResult.Failure(GeminiError.Offline)

        val prompt = buildWordExplanationPrompt(entry)
        return when (val response = transport.generateJson(apiKey, modelId, WORD_SYSTEM_PROMPT, prompt)) {
            is GeminiTransportResult.Error -> GeminiResult.Failure(response.error)
            is GeminiTransportResult.Success -> parseWordExplanation(response.text, entry.englishWord).also { result ->
                if (result is GeminiResult.Success) {
                    wordCache[cacheKey] = CachedEntry(result.data, modelId)
                }
            }.let { result ->
                when (result) {
                    is GeminiResult.Success -> result.copy(fromCache = false, modelId = modelId)
                    is GeminiResult.Failure -> result
                }
            }
        }
    }

    suspend fun askSearch(
        query: String,
        convertedUnicodeQuery: String? = null,
        forceRefresh: Boolean = false
    ): GeminiResult<SearchAssistantAnswer> {
        val effectiveQuery = normalizeQuery(convertedUnicodeQuery ?: query)
        if (effectiveQuery.isEmpty()) {
            return GeminiResult.Failure(GeminiError.Parse("Enter a word or phrase first."))
        }

        val modelId = settingsStore.modelId.value
        val cacheKey = searchCacheKey(effectiveQuery, modelId)
        if (!forceRefresh) {
            searchCache[cacheKey]?.let { cached ->
                return GeminiResult.Success(
                    data = cached.data,
                    fromCache = true,
                    modelId = cached.modelId
                )
            }
        }

        val apiKey = settingsStore.apiKey.value
        if (apiKey.isBlank()) return GeminiResult.Failure(GeminiError.MissingApiKey)
        if (!isOnline()) return GeminiResult.Failure(GeminiError.Offline)

        val prompt = buildSearchPrompt(effectiveQuery)
        return when (val response = transport.generateJson(apiKey, modelId, SEARCH_SYSTEM_PROMPT, prompt)) {
            is GeminiTransportResult.Error -> GeminiResult.Failure(response.error)
            is GeminiTransportResult.Success -> parseSearchAnswer(response.text, effectiveQuery).also { result ->
                if (result is GeminiResult.Success) {
                    searchCache[cacheKey] = CachedEntry(result.data, modelId)
                }
            }.let { result ->
                when (result) {
                    is GeminiResult.Success -> result.copy(fromCache = false, modelId = modelId)
                    is GeminiResult.Failure -> result
                }
            }
        }
    }

    private fun parseWordExplanation(rawJson: String, fallbackWord: String): GeminiResult<WordExplanation> {
        return try {
            val cleaned = OkHttpGeminiTransport.stripCodeFences(rawJson)
            val parsed = json.decodeFromString<WordExplanation>(cleaned)
            val normalized = parsed.copy(
                word = parsed.word.ifBlank { fallbackWord },
                overviewEnglish = parsed.overviewEnglish.trim(),
                overviewBurmese = parsed.overviewBurmese.trim(),
                contextualNuance = parsed.contextualNuance.map { it.trim() }.filter { it.isNotEmpty() },
                partOfSpeechDifferences = parsed.partOfSpeechDifferences.map {
                    it.copy(
                        partOfSpeech = it.partOfSpeech.trim(),
                        explanation = it.explanation.trim(),
                        burmeseSummary = it.burmeseSummary.trim()
                    )
                }.filter {
                    it.partOfSpeech.isNotBlank() && it.explanation.isNotBlank()
                },
                tenseForms = orderTenseForms(
                    parsed.tenseForms.map {
                        it.copy(
                            label = it.label.trim(),
                            form = it.form.trim(),
                            burmeseNote = it.burmeseNote.trim(),
                            exampleEnglish = it.exampleEnglish.trim(),
                            exampleBurmese = it.exampleBurmese.trim()
                        )
                    }.filter {
                        it.label.isNotBlank() && it.form.isNotBlank()
                    }
                ),
                usagePatterns = parsed.usagePatterns.map { pattern ->
                    pattern.copy(
                        title = pattern.title.trim(),
                        explanationEnglish = pattern.explanationEnglish.trim(),
                        explanationBurmese = pattern.explanationBurmese.trim(),
                        examples = pattern.examples.map { ex ->
                            ex.copy(
                                english = ex.english.trim(),
                                burmese = ex.burmese.trim(),
                                note = ex.note.trim()
                            )
                        }.filter { it.english.isNotBlank() }
                    )
                }.filter {
                    it.title.isNotBlank() && (it.explanationEnglish.isNotBlank() || it.examples.isNotEmpty())
                },
                naturalExamples = parsed.naturalExamples.filter {
                    it.english.isNotBlank() && it.burmese.isNotBlank()
                },
                synonymsAndConfused = parsed.synonymsAndConfused.filter {
                    it.word.isNotBlank() && it.difference.isNotBlank()
                }
            )
            val hasUsableContent = normalized.partOfSpeechDifferences.isNotEmpty() ||
                normalized.tenseForms.isNotEmpty() ||
                normalized.usagePatterns.isNotEmpty() ||
                normalized.naturalExamples.isNotEmpty() ||
                normalized.overviewEnglish.isNotEmpty() ||
                normalized.overviewBurmese.isNotEmpty()
            if (!hasUsableContent) {
                GeminiResult.Failure(GeminiError.Parse("Explanation response did not contain usable fields."))
            } else {
                GeminiResult.Success(normalized, fromCache = false, modelId = settingsStore.modelId.value)
            }
        } catch (e: Exception) {
            GeminiResult.Failure(GeminiError.Parse(e.message ?: "Failed to parse word explanation JSON"))
        }
    }

    private fun parseSearchAnswer(rawJson: String, fallbackQuery: String): GeminiResult<SearchAssistantAnswer> {
        return try {
            val cleaned = OkHttpGeminiTransport.stripCodeFences(rawJson)
            val parsed = json.decodeFromString<SearchAssistantAnswer>(cleaned)
            val normalized = parsed.copy(
                query = parsed.query.ifBlank { fallbackQuery },
                partOfSpeech = parsed.partOfSpeech.trim(),
                pronunciation = parsed.pronunciation.trim().trim('/'),
                correctedSentence = normalizeQuery(parsed.correctedSentence),
                correctedBurmese = normalizeQuery(parsed.correctedBurmese),
                grammarStatus = parsed.grammarStatus.trim(),
                grammarIssues = parsed.grammarIssues.map {
                    it.copy(
                        issue = it.issue.trim(),
                        correction = it.correction.trim(),
                        burmeseNote = it.burmeseNote.trim()
                    )
                }.filter { it.issue.isNotBlank() || it.correction.isNotBlank() },
                summaryEnglish = parsed.summaryEnglish.trim(),
                summaryBurmese = parsed.summaryBurmese.trim(),
                tenseBreakdown = orderTenseForms(
                    parsed.tenseBreakdown.map {
                        it.copy(
                            label = it.label.trim(),
                            form = it.form.trim(),
                            burmeseNote = it.burmeseNote.trim(),
                            exampleEnglish = it.exampleEnglish.trim(),
                            exampleBurmese = it.exampleBurmese.trim()
                        )
                    }.filter { it.label.isNotBlank() && (it.form.isNotBlank() || it.exampleEnglish.isNotBlank()) }
                ),
                registerAndNuance = parsed.registerAndNuance.trim(),
                naturalExpressions = parsed.naturalExpressions.map {
                    it.copy(
                        english = normalizeQuery(it.english),
                        burmese = normalizeQuery(it.burmese),
                        note = it.note.trim()
                    )
                }.filter {
                    it.english.isNotBlank()
                },
                relatedTerms = parsed.relatedTerms.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            )
            if (normalized.correctedSentence.isEmpty() &&
                normalized.summaryEnglish.isEmpty() &&
                normalized.summaryBurmese.isEmpty() &&
                normalized.tenseBreakdown.isEmpty() &&
                normalized.naturalExpressions.isEmpty()
            ) {
                GeminiResult.Failure(GeminiError.Parse("Search response did not contain usable fields."))
            } else {
                GeminiResult.Success(normalized, fromCache = false, modelId = settingsStore.modelId.value)
            }
        } catch (e: Exception) {
            GeminiResult.Failure(GeminiError.Parse(e.message ?: "Failed to parse search assistant JSON"))
        }
    }

    private fun parseSearchHints(rawJson: String): GeminiResult<List<String>> {
        return try {
            val cleaned = OkHttpGeminiTransport.stripCodeFences(rawJson)
            val parsed = json.decodeFromString<SearchHintsBatchDto>(cleaned)
            val normalized = parsed.hints
                .map { normalizeQuery(it) }
                .filter { it.length in 4..48 && !it.equals(DEFAULT_SEARCH_HINT, ignoreCase = true) }
                .distinctBy { it.lowercase() }
                .take(5)
            if (normalized.isEmpty()) {
                GeminiResult.Failure(GeminiError.Parse("Search hints response did not contain usable hints."))
            } else {
                GeminiResult.Success(normalized, fromCache = false, modelId = settingsStore.modelId.value)
            }
        } catch (e: Exception) {
            GeminiResult.Failure(GeminiError.Parse(e.message ?: "Failed to parse search hints JSON"))
        }
    }

    private fun parseRandomWordBatch(rawJson: String): GeminiResult<List<RandomWordSuggestion>> {
        return try {
            val cleaned = OkHttpGeminiTransport.stripCodeFences(rawJson)
            val parsed = json.decodeFromString<RandomWordBatchDto>(cleaned)
            val normalized = parsed.words.map { item ->
                item.copy(
                    englishWord = normalizeQuery(item.englishWord),
                    pronunciation = item.pronunciation.trim().trim('/'),
                    burmeseWord = normalizeQuery(item.burmeseWord),
                    romanization = item.romanization.trim().trim('/'),
                    partOfSpeech = normalizeQuery(item.partOfSpeech).ifBlank { "Expression" },
                    meaning = item.meaning.trim(),
                    usageNote = item.usageNote.trim(),
                    slangTerm = normalizeQuery(item.slangTerm),
                    slangContext = normalizeQuery(item.slangContext),
                    exampleEnglish = normalizeQuery(item.exampleEnglish),
                    exampleBurmese = normalizeQuery(item.exampleBurmese)
                )
            }.filter {
                it.englishWord.isNotBlank() && (it.burmeseWord.isNotBlank() || it.meaning.isNotBlank())
            }.distinctBy { it.englishWord.lowercase() }

            if (normalized.isEmpty()) {
                GeminiResult.Failure(GeminiError.Parse("Random word response did not contain usable words."))
            } else {
                GeminiResult.Success(normalized, fromCache = false, modelId = settingsStore.modelId.value)
            }
        } catch (e: Exception) {
            GeminiResult.Failure(GeminiError.Parse(e.message ?: "Failed to parse random word JSON"))
        }
    }

    private fun buildSearchHintsPrompt(avoidHints: List<String>): String = buildString {
        appendLine("Generate 5 short search-bar placeholder hints (each under 40 characters) for an English-Myanmar dictionary.")
        appendLine("Include 3 playful English prompts like 'Try \"lowkey\" or \"touch grass\"' with fresh everyday idioms/slang/modern terms, 1 phrase prompt like 'Ask how to say a phrase naturally', and 1 short Unicode Myanmar search prompt.")
        if (avoidHints.isNotEmpty()) {
            appendLine("Do NOT repeat any of these previously shown hints: ${avoidHints.joinToString(" | ")}")
        }
        append("Return ONLY JSON: {\"hints\": [\"...\", \"...\"]}")
    }

    private fun buildFeaturedWordsPrompt(
        avoidWords: List<String>,
        avoidSentences: List<String> = emptyList()
    ): String = buildString {
        appendLine("Generate 6 concise, engaging English words, idioms, or modern slang phrases to showcase on the home screen of an English-Myanmar dictionary.")
        appendLine("Keep every line short and crisp so it fits neatly on a phone screen.")
        if (avoidWords.isNotEmpty()) {
            appendLine("Do NOT repeat these previously seen words: ${avoidWords.joinToString(", ")}")
        }
        if (avoidSentences.isNotEmpty()) {
            appendLine("Do NOT reuse these previously shown example sentences: ${avoidSentences.joinToString(" | ")}")
        }
        appendLine()
        appendLine("Return ONLY a valid JSON object matching this exact schema:")
        appendLine(
            """
            {
              "words": [
                {
                  "englishWord": "Short English word or phrase (max 20 chars)",
                  "pronunciation": "American English IPA without slashes",
                  "burmeseWord": "Short Unicode Myanmar meaning (max 14 chars)",
                  "partOfSpeech": "Noun / Verb / Adjective / Expression",
                  "meaning": "Concise English + Unicode Myanmar meaning.",
                  "slangTerm": "Casual synonym or phrase highlight (max 18 chars)",
                  "slangContext": "Short register/context tag (max 18 chars, e.g. Casual · Everyday)",
                  "exampleEnglish": "Short natural English sentence (max 42 chars).",
                  "exampleBurmese": "Short natural Unicode Myanmar translation of exampleEnglish (required)."
                }
              ]
            }
            """.trimIndent()
        )
    }

    private fun buildRandomWordsPrompt(avoidWords: List<String>): String = buildString {
        appendLine("Generate 5 interesting, practical, varied English words, idioms, or everyday slang phrases for an English-Myanmar learner.")
        appendLine("Mix useful everyday vocabulary, natural spoken phrases, and modern conversational expressions.")
        if (avoidWords.isNotEmpty()) {
            appendLine("Do NOT repeat any of these recently seen words: ${avoidWords.joinToString(", ")}")
        }
        appendLine()
        appendLine("Return ONLY a valid JSON object matching this exact schema:")
        appendLine(
            """
            {
              "words": [
                {
                  "englishWord": "English word, idiom, or slang phrase",
                  "pronunciation": "American English IPA without slashes (e.g. ˈmɛri)",
                  "burmeseWord": "Natural Unicode Myanmar translation",
                  "romanization": "Short Burmese reading without slashes (optional)",
                  "partOfSpeech": "Noun / Verb / Adjective / Adverb / Expression",
                  "meaning": "Concise English + Unicode Myanmar meaning.",
                  "usageNote": "Short register or usage tip (optional).",
                  "exampleEnglish": "Natural everyday English example sentence.",
                  "exampleBurmese": "Natural Unicode Myanmar translation of the sentence."
                }
              ]
            }
            """.trimIndent()
        )
    }

    private fun parseBilingualFix(rawJson: String, original: DictionaryEntry): GeminiResult<BilingualEntryFix> {
        return try {
            val cleaned = OkHttpGeminiTransport.stripCodeFences(rawJson)
            val parsed = json.decodeFromString<BilingualEntryFix>(cleaned)
            val normalizedMeaning = parsed.meaning
                .lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            val normalizedExamples = parsed.exampleSentences.map { ex ->
                ex.copy(
                    english = normalizeQuery(ex.english),
                    burmese = normalizeQuery(ex.burmese),
                    note = ex.note.trim()
                )
            }.filter { it.english.isNotBlank() && it.burmese.isNotBlank() }

            val normalized = BilingualEntryFix(
                // Always lock headword to original entry to prevent hallucinated word swaps.
                englishWord = original.englishWord,
                pronunciation = parsed.pronunciation.trim().trim('/').ifBlank { original.pronunciation },
                burmeseWord = normalizeQuery(parsed.burmeseWord).ifBlank { original.burmeseWord },
                meaning = normalizedMeaning.ifBlank { original.meaning },
                usageNote = normalizeQuery(parsed.usageNote),
                exampleSentences = normalizedExamples,
                changeSummary = normalizeQuery(parsed.changeSummary)
            )
            if (normalized.pronunciation.isBlank() &&
                normalized.burmeseWord.isBlank() &&
                normalized.meaning.isBlank() &&
                normalized.exampleSentences.isEmpty()
            ) {
                GeminiResult.Failure(GeminiError.Parse("Bilingual fix response did not contain usable fields."))
            } else {
                GeminiResult.Success(normalized, fromCache = false, modelId = settingsStore.modelId.value)
            }
        } catch (e: Exception) {
            GeminiResult.Failure(GeminiError.Parse(e.message ?: "Failed to parse bilingual fix JSON"))
        }
    }

    private fun buildBilingualFixPrompt(entry: DictionaryEntry): String = buildString {
        appendLine("Refine the English into smooth, natural, everyday casual phrasing, provide clean American English IPA pronunciation, and fix the Burmese translation cleanly for this offline dictionary entry, keeping the exact headword and core meaning intact:")
        appendLine("- Headword (keep exact): ${entry.englishWord}")
        appendLine("- Part of speech: ${entry.partOfSpeech}")
        appendLine("- Current pronunciation (IPA): ${entry.pronunciation.ifBlank { "(missing)" }}")
        appendLine("- Current Burmese headword: ${entry.burmeseWord}")
        appendLine("- Current meaning: ${entry.meaning.take(400)}")
        if (entry.usageNote.isNotBlank()) {
            appendLine("- Current usage note: ${entry.usageNote.take(220)}")
        }
        if (entry.exampleSentences.isNotEmpty()) {
            appendLine("- Current example sentences:")
            entry.exampleSentences.take(4).forEachIndexed { index, sentence ->
                appendLine("  ${index + 1}. EN: ${sentence.english} | MY: ${sentence.burmese}")
            }
        }
        appendLine()
        appendLine("Rules:")
        appendLine("1. Keep the exact English headword \"${entry.englishWord}\" and the exact core meaning. Do NOT invent a different word or unrelated facts.")
        appendLine("2. Always provide accurate, clean American English IPA pronunciation in \"pronunciation\" without enclosing slashes (e.g., \"ˈmɛri\").")
        appendLine("3. Rewrite stiff, robotic, or textbook English example sentences and usage notes into smooth, natural, everyday casual spoken English (using natural contractions and clear single-space formatting).")
        appendLine("4. Fix any awkward, literal, or broken Burmese into clean, natural standard Unicode Myanmar (never Zawgyi) that matches the casual tone.")
        appendLine("5. If the entry has no example sentences yet, provide 1-2 short, natural everyday casual examples with Burmese translations.")
        appendLine()
        appendLine("Return ONLY a valid JSON object matching this exact schema:")
        appendLine(
            """
            {
              "englishWord": "${entry.englishWord}",
              "pronunciation": "Clean American English IPA without slashes (e.g. ˈmɛri)",
              "burmeseWord": "Clean, natural Unicode Myanmar translation of the headword",
              "meaning": "Clear, concise English/Unicode Myanmar meaning (keep bullet lines if present)",
              "usageNote": "Optional concise everyday usage note (or empty string)",
              "exampleSentences": [
                {
                  "english": "Smooth, natural everyday casual English sentence with clean spacing and punctuation.",
                  "burmese": "Clean, natural Unicode Myanmar translation matching the casual tone."
                }
              ],
              "changeSummary": "1 short sentence summarizing how the pronunciation, casual English & Burmese were refined."
            }
            """.trimIndent()
        )
    }

    private fun buildWordExplanationPrompt(entry: DictionaryEntry): String = buildString {
        appendLine("Explain this dictionary entry thoroughly for an English-Myanmar learner:")
        appendLine("- English word: ${entry.englishWord}")
        if (entry.burmeseWord.isNotBlank()) appendLine("- Burmese entry: ${entry.burmeseWord}")
        if (entry.partOfSpeech.isNotBlank()) appendLine("- Primary part of speech: ${entry.partOfSpeech}")
        if (entry.meaning.isNotBlank()) appendLine("- Dictionary meaning: ${entry.meaning.take(360)}")
        if (entry.usageNote.isNotBlank()) appendLine("- Usage note: ${entry.usageNote.take(220)}")
        if (entry.localSlang.isNotEmpty()) {
            appendLine("- Slang/casual terms: ${entry.localSlang.take(3).joinToString(", ") { it.term }}")
        }
        if (entry.exampleSentences.isNotEmpty()) {
            val sample = entry.exampleSentences.first()
            appendLine("- Existing example: \"${sample.english}\" (${sample.burmese})")
        }
        appendLine()
        appendLine("Return ONLY a valid JSON object matching this exact schema (no long prose wall; lead with structured Parts of Speech, Tenses/Forms, then 3 clear usage patterns):")
        appendLine(
            """
            {
              "word": "${entry.englishWord}",
              "partOfSpeechDifferences": [
                {
                  "partOfSpeech": "Verb / Noun / Adjective / Idiom",
                  "explanation": "Concise English role and grammar note.",
                  "burmeseSummary": "Concise Unicode Myanmar meaning for this part of speech."
                }
              ],
              "tenseForms": [
                {
                  "label": "Present",
                  "form": "Exact present form (e.g. marry / marries, or natural present phrase for non-verbs)",
                  "burmeseNote": "Short Unicode Myanmar label/meaning for Present.",
                  "exampleEnglish": "Short natural English present sentence.",
                  "exampleBurmese": "Natural Unicode Myanmar translation."
                },
                {
                  "label": "Past",
                  "form": "Exact past form (e.g. married, or natural past phrase for non-verbs)",
                  "burmeseNote": "Short Unicode Myanmar label/meaning for Past.",
                  "exampleEnglish": "Short natural English past sentence.",
                  "exampleBurmese": "Natural Unicode Myanmar translation."
                },
                {
                  "label": "Future",
                  "form": "Exact future form (e.g. will marry / going to marry, or natural future phrase)",
                  "burmeseNote": "Short Unicode Myanmar label/meaning for Future (အနာဂတ်ကာလ).",
                  "exampleEnglish": "Short natural English future sentence.",
                  "exampleBurmese": "Natural Unicode Myanmar translation."
                }
              ],
              "usagePatterns": [
                {
                  "title": "Short pattern title (e.g. Direct usage: marry + someone)",
                  "explanationEnglish": "1-2 concise sentences explaining when and how to use this pattern.",
                  "explanationBurmese": "Natural Unicode Myanmar explanation of this pattern.",
                  "examples": [
                    {
                      "english": "Natural everyday English sentence demonstrating this pattern.",
                      "burmese": "Natural Unicode Myanmar translation.",
                      "note": "Optional short register/usage tip."
                    }
                  ]
                }
              ],
              "synonymsAndConfused": [
                {
                  "word": "Related or easily confused word",
                  "difference": "Exact difference in meaning or usage.",
                  "burmeseNote": "Short Unicode Myanmar contrast."
                }
              ]
            }
            """.trimIndent()
        )
        appendLine("Requirements: keep each explanation brief (1 sentence). Include 1-2 partOfSpeechDifferences, 3-4 tenseForms ALWAYS including Present, Past, and Future (plus optional Past Participle / -ing, each with 1 short English sentence + Burmese translation), EXACTLY 3 distinct usagePatterns (each with 1 natural example sentence), and 2 synonymsAndConfused.")
    }

    private fun buildSearchPrompt(query: String): String = buildString {
        val isSingleWord = !query.contains(' ') && query.length <= 32
        if (isSingleWord) {
            appendLine("Define this single word concisely for an English-Myanmar learner and give a compact Present / Past / Future breakdown:")
            appendLine("Word: \"$query\"")
            appendLine()
            appendLine("Keep it short and screen-friendly (no long paragraphs). Return ONLY a valid JSON object matching this schema:")
            appendLine(
                """
                {
                  "query": "$query",
                  "partOfSpeech": "Noun / Verb / Adjective / Adverb",
                  "pronunciation": "American English IPA without slashes",
                  "summaryEnglish": "1 short, clear English definition sentence.",
                  "summaryBurmese": "1 short, natural Unicode Myanmar definition.",
                  "tenseBreakdown": [
                    {
                      "label": "Present",
                      "form": "Short present form or usage phrase (e.g. detains / romanizes)",
                      "burmeseNote": "Short Myanmar present gloss",
                      "exampleEnglish": "Short natural English PRESENT-tense sentence matching Present.",
                      "exampleBurmese": "Short Unicode Myanmar translation."
                    },
                    {
                      "label": "Past",
                      "form": "Short past form or natural past usage phrase (e.g. detained / was romanized)",
                      "burmeseNote": "Short Myanmar past gloss",
                      "exampleEnglish": "Short natural English PAST-tense sentence matching Past.",
                      "exampleBurmese": "Short Unicode Myanmar translation."
                    },
                    {
                      "label": "Future",
                      "form": "Short future form or usage phrase (e.g. will detain / will romanize)",
                      "burmeseNote": "Short Myanmar future gloss",
                      "exampleEnglish": "Short natural English FUTURE-tense sentence (using will / going to) matching Future.",
                      "exampleBurmese": "Short Unicode Myanmar translation."
                    }
                  ],
                  "relatedTerms": ["related word 1", "related word 2"]
                }
                """.trimIndent()
            )
            appendLine("Include EXACTLY 3 tenseBreakdown items in strict order: Present, Past, Future. Each item's exampleEnglish MUST match its own grammatical tense label (Present sentence for Present, Past sentence for Past, Future sentence for Future). Keep every field concise (1 line) and include 2-3 relatedTerms.")
        } else {
            appendLine("Check and improve this English phrase/sentence (or translate this Burmese phrase into natural English) for an English-Myanmar learner:")
            appendLine("Query: \"$query\"")
            appendLine()
            appendLine("Keep it concise and screen-friendly. Return ONLY a valid JSON object matching this exact schema:")
            appendLine(
                """
                {
                  "query": "$query",
                  "correctedSentence": "The clean, grammatically and punctuationally correct natural English sentence (e.g. That was my fault, boss.).",
                  "correctedBurmese": "Natural Unicode Myanmar translation of correctedSentence.",
                  "grammarStatus": "Corrected (or Looks good if the input has no grammar/punctuation errors)",
                  "grammarIssues": [
                    {
                      "issue": "Short name of grammar, punctuation, tense, or phrasing mistake (e.g. Missing comma before direct address 'boss')",
                      "correction": "Concise 1-line explanation of how to fix it.",
                      "burmeseNote": "Short Unicode Myanmar explanation."
                    }
                  ],
                  "naturalExpressions": [
                    {
                      "english": "Practical everyday or local spoken English sentence for a real-life situation.",
                      "burmese": "Natural Unicode Myanmar translation.",
                      "note": "Real-life context tag (e.g., Casual with coworkers, Polite workplace, Everyday spoken)."
                    }
                  ],
                  "relatedTerms": ["related phrase 1", "related word 2"]
                }
                """.trimIndent()
            )
            appendLine("Requirements: ALWAYS include correctedSentence and correctedBurmese. Include 1-3 concise grammarIssues if there are any punctuation, capitalization, tense, or phrasing mistakes (or empty list [] if already correct). ALWAYS include 2-3 practical everyday/conversational naturalExpressions for real-life spoken situations (each with Burmese translation and context note), and 2-3 relatedTerms.")
        }
    }

    private fun orderTenseForms(forms: List<GeminiTenseForm>): List<GeminiTenseForm> {
        fun rank(label: String): Int {
            val lower = label.lowercase()
            return when {
                lower.startsWith("present") && !lower.contains("participle") -> 0
                lower.startsWith("past") && !lower.contains("participle") -> 1
                lower.startsWith("future") -> 2
                else -> 3
            }
        }
        return forms.sortedBy { rank(it.label) }
    }

    private fun wordCacheKey(entry: DictionaryEntry, modelId: String): String =
        "${entry.id}|${entry.englishWord.trim().lowercase()}|$modelId"

    private fun searchCacheKey(cleanedQuery: String, modelId: String): String =
        "${cleanedQuery.lowercase()}|$modelId"

    private fun normalizeQuery(raw: String): String =
        raw.trim().replace(WHITESPACE, " ")

    companion object {
        const val DEFAULT_SEARCH_HINT = "Search English, Burmese, or slang"

        private val WHITESPACE = Regex("\\s+")

        private const val HINTS_SYSTEM_PROMPT =
            "You write ultra-short, inviting search-bar placeholder hints for an English-Myanmar dictionary app. " +
                "Use standard Unicode Myanmar (never Zawgyi). Respond with valid JSON only."

        private const val WORD_SYSTEM_PROMPT =
            "You are a concise, accurate bilingual English-Myanmar lexicographer and language coach. " +
                "Always write Myanmar text in standard Unicode (never Zawgyi) using natural spoken/standard Burmese. " +
                "Respond with valid JSON only, no markdown commentary."

        private const val SEARCH_SYSTEM_PROMPT =
            "You are a helpful bilingual English-Myanmar dictionary assistant specializing in natural phrasing, " +
                "idioms, slang, and everyday conversation. Always write Myanmar text in standard Unicode (never Zawgyi). " +
                "Respond with valid JSON only, no markdown commentary."

        private const val RANDOM_SYSTEM_PROMPT =
            "You are a creative bilingual English-Myanmar dictionary curator. Pick genuinely useful, varied " +
                "English words, idioms, and everyday slang phrases with accurate American IPA and natural Unicode " +
                "Myanmar translations (never Zawgyi). Respond with valid JSON only, no markdown commentary."

        private const val BILINGUAL_FIX_SYSTEM_PROMPT =
            "You are a careful English-Myanmar dictionary editor specializing in smooth, natural everyday casual English " +
                "and crisp standard Unicode Myanmar (never Zawgyi). Preserve the exact headword and core meaning with " +
                "zero hallucinated facts. Respond with valid JSON only."
    }
}
