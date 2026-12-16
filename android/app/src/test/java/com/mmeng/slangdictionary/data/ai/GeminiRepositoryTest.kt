package com.mmeng.slangdictionary.data.ai

import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.model.ExampleSentence
import com.mmeng.slangdictionary.domain.model.SlangItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemoryGeminiSettingsStore(
    initialKey: String = "",
    initialModel: String = GeminiModel.DEFAULT.id
) : GeminiSettingsStore {
    private val _apiKey = MutableStateFlow(initialKey)
    override val apiKey: StateFlow<String> = _apiKey.asStateFlow()

    private val _modelId = MutableStateFlow(initialModel)
    override val modelId: StateFlow<String> = _modelId.asStateFlow()

    override fun setApiKey(rawKey: String) {
        _apiKey.value = SharedPrefsGeminiSettingsStore.sanitizeKey(rawKey)
    }

    override fun clearApiKey() {
        _apiKey.value = ""
    }

    override fun setModelId(newModelId: String) {
        _modelId.value = GeminiModel.fromId(newModelId).id
    }
}

private class FakeGeminiTransport(
    private val handler: (apiKey: String, modelId: String, system: String, prompt: String) -> GeminiTransportResult
) : GeminiTransport {
    var callCount: Int = 0
        private set
    var lastPrompt: String = ""
        private set
    var lastModelId: String = ""
        private set

    override suspend fun generateJson(
        apiKey: String,
        modelId: String,
        systemInstruction: String,
        userPrompt: String
    ): GeminiTransportResult {
        callCount++
        lastPrompt = userPrompt
        lastModelId = modelId
        return handler(apiKey, modelId, systemInstruction, userPrompt)
    }
}

class GeminiRepositoryTest {

    private val sampleEntry = DictionaryEntry(
        id = 42,
        burmeseWord = "ပြေးသည်",
        englishWord = "run",
        partOfSpeech = "Verb",
        meaning = "To move fast on foot; to manage or operate.",
        usageNote = "Very common in phrasal verbs.",
        localSlang = listOf(
            SlangItem(
                term = "run late",
                register = "Casual",
                context = "Everyday",
                burmeseNote = "နောက်ကျနေသည်"
            )
        ),
        exampleSentences = listOf(
            ExampleSentence("She runs a small bakery.", "သူမက မုန့်ဆိုင်လေးတစ်ဆိုင် ဖွင့်ထားတယ်။")
        )
    )

    private val validWordExplanationJson = """
        ```json
        {
          "word": "run",
          "partOfSpeechDifferences": [
            {
              "partOfSpeech": "Verb",
              "explanation": "To sprint or manage a business.",
              "burmeseSummary": "ပြေးသည် / လည်ပတ်စေသည်"
            },
            {
              "partOfSpeech": "Noun",
              "explanation": "A period of running or a continuous series.",
              "burmeseSummary": "ပြေးခြင်း / ဆက်တိုက်ဖြစ်စဉ်"
            }
          ],
          "tenseForms": [
            {
              "label": "Present",
              "form": "run / runs",
              "burmeseNote": "ပစ္စုပ္ပန်ကာလ",
              "exampleEnglish": "She runs every morning.",
              "exampleBurmese": "သူမက မနက်တိုင်း ပြေးတယ်။"
            },
            {
              "label": "Past",
              "form": "ran",
              "burmeseNote": "အတိတ်ကာလ",
              "exampleEnglish": "He ran to catch the bus.",
              "exampleBurmese": "သူက ဘတ်စ်ကားမီအောင် ပြေးခဲ့တယ်။"
            },
            {
              "label": "Future",
              "form": "will run / going to run",
              "burmeseNote": "အနာဂတ်ကာလ",
              "exampleEnglish": "I will run in the marathon next month.",
              "exampleBurmese": "နောက်လ မာရသွန်ပွဲမှာ ကျွန်တော် ပြေးမယ်။"
            }
          ],
          "usagePatterns": [
            {
              "title": "Physical movement: run + place/direction",
              "explanationEnglish": "Used for moving fast on foot.",
              "explanationBurmese": "ခြေလျင်အမြန်ပြေးခြင်းကို ဖော်ပြရာတွင် သုံးသည်။",
              "examples": [
                {
                  "english": "They ran across the park.",
                  "burmese": "သူတို့ ပန်းခြံကို ဖြတ်ပြေးသွားကြတယ်။"
                }
              ]
            },
            {
              "title": "Managing or operating: run + business/machine",
              "explanationEnglish": "Used when operating a shop, team, or machine.",
              "explanationBurmese": "လုပ်ငန်း သို့မဟုတ် စက်ကို လည်ပတ်စေရာတွင် သုံးသည်။",
              "examples": [
                {
                  "english": "She runs a small bakery.",
                  "burmese": "သူမက မုန့်ဆိုင်လေးတစ်ဆိုင် ဖွင့်ထားတယ်။"
                }
              ]
            },
            {
              "title": "Everyday idiom: run late / run out of",
              "explanationEnglish": "Common conversational phrases for time or supplies.",
              "explanationBurmese": "နေ့စဉ်စကားပြောတွင် အချိန်နောက်ကျခြင်း သို့မဟုတ် ကုန်သွားခြင်းကို ပြောရာတွင် သုံးသည်။",
              "examples": [
                {
                  "english": "We ran out of coffee this morning.",
                  "burmese": "ဒီမနက် ကော်ဖီကုန်သွားပြီ။",
                  "note": "Everyday spoken English"
                }
              ]
            }
          ],
          "synonymsAndConfused": [
            {
              "word": "jog",
              "difference": "Slower, steady pace usually for exercise.",
              "burmeseNote": "လေ့ကျင့်ခန်းအဖြစ် ဖြည်းဖြည်းပြေးခြင်း"
            }
          ]
        }
        ```
    """.trimIndent()

    private val validSearchAnswerJson = """
        {
          "query": "break a leg",
          "summaryEnglish": "An idiom used to wish someone good luck before a performance.",
          "summaryBurmese": "ဖျော်ဖြေပွဲမတိုင်မီ ကံကောင်းပါစေလို့ ဆုတောင်းတဲ့ အီဒီယမ်ဖြစ်ပါတယ်။",
          "registerAndNuance": "Friendly and informal; never meant literally.",
          "naturalExpressions": [
            {
              "english": "Break a leg tonight!",
              "burmese": "ဒီည ကံကောင်းပါစေနော်!",
              "note": "Casual encouragement"
            }
          ],
          "relatedTerms": ["good luck", "knock them dead"]
        }
    """.trimIndent()

    @Test
    fun `explainWord returns MissingApiKey when no key is configured`() = runBlocking {
        val store = InMemoryGeminiSettingsStore(initialKey = "")
        val transport = FakeGeminiTransport { _, _, _, _ -> error("Should not call transport") }
        val repo = GeminiRepository(store, transport, isOnline = { true })

        val result = repo.explainWord(sampleEntry)

        assertTrue(result is GeminiResult.Failure)
        assertEquals(GeminiError.MissingApiKey, (result as GeminiResult.Failure).error)
        assertEquals(0, transport.callCount)
    }

    @Test
    fun `explainWord returns Offline when device has no connectivity`() = runBlocking {
        val store = InMemoryGeminiSettingsStore(initialKey = "AIzaSyValidTestKey12345")
        val transport = FakeGeminiTransport { _, _, _, _ -> error("Should not call transport") }
        val repo = GeminiRepository(store, transport, isOnline = { false })

        val result = repo.explainWord(sampleEntry)

        assertTrue(result is GeminiResult.Failure)
        assertEquals(GeminiError.Offline, (result as GeminiResult.Failure).error)
        assertEquals(0, transport.callCount)
    }

    @Test
    fun `explainWord parses structured JSON and serves session cache even when offline later`() = runBlocking {
        val store = InMemoryGeminiSettingsStore(initialKey = "AIzaSyValidTestKey12345")
        var online = true
        val transport = FakeGeminiTransport { _, _, _, _ ->
            GeminiTransportResult.Success(validWordExplanationJson)
        }
        val repo = GeminiRepository(store, transport, isOnline = { online })

        val first = repo.explainWord(sampleEntry)
        assertTrue(first is GeminiResult.Success)
        first as GeminiResult.Success
        assertFalse(first.fromCache)
        assertEquals("run", first.data.word)
        assertEquals(2, first.data.partOfSpeechDifferences.size)
        assertEquals(3, first.data.tenseForms.size)
        assertEquals(listOf("Present", "Past", "Future"), first.data.tenseForms.map { it.label })
        assertTrue(transport.lastPrompt.contains("\"label\": \"Future\""))
        assertEquals("She runs every morning.", first.data.tenseForms.first().exampleEnglish)
        assertEquals("I will run in the marathon next month.", first.data.tenseForms[2].exampleEnglish)
        assertEquals(3, first.data.usagePatterns.size)
        assertEquals("They ran across the park.", first.data.usagePatterns.first().examples.first().english)
        assertEquals(1, first.data.synonymsAndConfused.size)
        assertEquals(1, transport.callCount)

        // Go offline and revisit the same word: cache should answer without hitting the network.
        online = false
        val second = repo.explainWord(sampleEntry)
        assertTrue(second is GeminiResult.Success)
        second as GeminiResult.Success
        assertTrue(second.fromCache)
        assertEquals(first.data, second.data)
        assertEquals(1, transport.callCount)
    }

    @Test
    fun `explainWord forceRefresh fetches fresh result and model switch uses separate cache`() = runBlocking {
        val store = InMemoryGeminiSettingsStore(initialKey = "AIzaSyValidTestKey12345")
        val transport = FakeGeminiTransport { _, _, _, _ ->
            GeminiTransportResult.Success(validWordExplanationJson)
        }
        val repo = GeminiRepository(store, transport, isOnline = { true })

        repo.explainWord(sampleEntry)
        assertEquals(1, transport.callCount)

        val refreshed = repo.explainWord(sampleEntry, forceRefresh = true)
        assertTrue(refreshed is GeminiResult.Success)
        assertFalse((refreshed as GeminiResult.Success).fromCache)
        assertEquals(2, transport.callCount)

        store.setModelId(GeminiModel.FLASH_3_5_LITE.id)
        val liteResult = repo.explainWord(sampleEntry)
        assertTrue(liteResult is GeminiResult.Success)
        assertEquals(GeminiModel.FLASH_3_5_LITE.id, (liteResult as GeminiResult.Success).modelId)
        assertEquals(3, transport.callCount)

        store.setModelId(GeminiModel.FLASH_3_6.id)
        val flash36Result = repo.explainWord(sampleEntry)
        assertTrue(flash36Result is GeminiResult.Success)
        assertEquals(GeminiModel.FLASH_3_6.id, (flash36Result as GeminiResult.Success).modelId)
        assertEquals(4, transport.callCount)

        store.setModelId(GeminiModel.FLASH_3_1_LITE.id)
        val lite31Result = repo.explainWord(sampleEntry)
        assertTrue(lite31Result is GeminiResult.Success)
        assertEquals(GeminiModel.FLASH_3_1_LITE.id, (lite31Result as GeminiResult.Success).modelId)
        assertEquals(5, transport.callCount)
    }

    @Test
    fun `askSearch prefers converted Unicode query and caches per session`() = runBlocking {
        val store = InMemoryGeminiSettingsStore(initialKey = "AIzaSyValidTestKey12345")
        val transport = FakeGeminiTransport { _, _, _, _ ->
            GeminiTransportResult.Success(validSearchAnswerJson)
        }
        val repo = GeminiRepository(store, transport, isOnline = { true })

        val first = repo.askSearch(query = "raw zawgyi", convertedUnicodeQuery = "break a leg")
        assertTrue(first is GeminiResult.Success)
        first as GeminiResult.Success
        assertFalse(first.fromCache)
        assertTrue(transport.lastPrompt.contains("break a leg"))
        assertEquals(listOf("good luck", "knock them dead"), first.data.relatedTerms)

        val cached = repo.askSearch(query = "  BREAK A LEG  ")
        assertTrue(cached is GeminiResult.Success)
        assertTrue((cached as GeminiResult.Success).fromCache)
        assertEquals(1, transport.callCount)
    }

    @Test
    fun `askSearch surfaces 429 RateLimited and malformed JSON cleanly`() = runBlocking {
        val store = InMemoryGeminiSettingsStore(initialKey = "AIzaSyValidTestKey12345")
        val rateLimitedRepo = GeminiRepository(
            store,
            FakeGeminiTransport { _, _, _, _ ->
                GeminiTransportResult.Error(GeminiError.RateLimited(retryAfterSeconds = 30))
            },
            isOnline = { true }
        )

        val rateResult = rateLimitedRepo.askSearch("piece of cake")
        assertTrue(rateResult is GeminiResult.Failure)
        assertTrue((rateResult as GeminiResult.Failure).error is GeminiError.RateLimited)

        val badJsonRepo = GeminiRepository(
            store,
            FakeGeminiTransport { _, _, _, _ ->
                GeminiTransportResult.Success("not valid json at all")
            },
            isOnline = { true }
        )

        val parseResult = badJsonRepo.askSearch("piece of cake")
        assertTrue(parseResult is GeminiResult.Failure)
        assertTrue((parseResult as GeminiResult.Failure).error is GeminiError.Parse)
    }

    @Test
    fun `nextRandomWord queues batch for instant subsequent switches and avoids repeats`() = runBlocking {
        val batchJson = """
            {
              "words": [
                {
                  "englishWord": "hang out",
                  "pronunciation": "hæŋ aʊt",
                  "burmeseWord": "အချိန်ဖြုန်းသည် / အတူလည်ပတ်သည်",
                  "partOfSpeech": "Expression",
                  "meaning": "Spend time relaxing socially.",
                  "exampleEnglish": "Let's hang out after work.",
                  "exampleBurmese": "အလုပ်ပြီးရင် အတူလည်ကြရအောင်။"
                },
                {
                  "englishWord": "serendipity",
                  "pronunciation": "ˌsɛrənˈdɪpəti",
                  "burmeseWord": "မမျှော်လင့်ဘဲ ကံကောင်းစွာတွေ့ရှိခြင်း",
                  "partOfSpeech": "Noun",
                  "meaning": "Finding something good by chance.",
                  "exampleEnglish": "Meeting you here was pure serendipity.",
                  "exampleBurmese": "ဒီမှာမင်းနဲ့ဆုံတာ တကယ့်ကံကောင်းမှုပဲ။"
                },
                {
                  "englishWord": "cut corners",
                  "pronunciation": "kʌt ˈkɔrnərz",
                  "burmeseWord": "လွယ်လွယ်လုပ်သည် / အရည်အသွေးလျှော့သည်",
                  "partOfSpeech": "Expression",
                  "meaning": "Do something cheaply or hastily.",
                  "exampleEnglish": "Don't cut corners on safety.",
                  "exampleBurmese": "ဘေးကင်းရေးအတွက် လွယ်လွယ်မလုပ်ပါနဲ့။"
                }
              ]
            }
        """.trimIndent()

        val store = InMemoryGeminiSettingsStore(initialKey = "AIzaSyValidTestKey12345")
        val transport = FakeGeminiTransport { _, _, _, _ -> GeminiTransportResult.Success(batchJson) }
        val repo = GeminiRepository(store, transport, isOnline = { true })

        val first = repo.nextRandomWord(extraExclude = setOf("hang out"))
        assertTrue(first is GeminiResult.Success)
        first as GeminiResult.Success
        assertFalse(first.fromCache)
        // "hang out" was excluded, so it picks "serendipity" first and queues "cut corners".
        assertEquals("serendipity", first.data.englishWord)
        assertEquals(1, transport.callCount)
        assertEquals(1, repo.remainingRandomQueueSize())

        val second = repo.nextRandomWord()
        assertTrue(second is GeminiResult.Success)
        second as GeminiResult.Success
        assertTrue(second.fromCache)
        assertEquals("cut corners", second.data.englishWord)
        // Served directly from queue with zero additional network calls.
        assertEquals(1, transport.callCount)
    }

    @Test
    fun `nextRandomWord returns MissingApiKey or Offline cleanly for local fallback`() = runBlocking {
        val noKeyRepo = GeminiRepository(
            InMemoryGeminiSettingsStore(initialKey = ""),
            FakeGeminiTransport { _, _, _, _ -> error("Should not call transport") },
            isOnline = { true }
        )
        assertEquals(
            GeminiError.MissingApiKey,
            (noKeyRepo.nextRandomWord() as GeminiResult.Failure).error
        )

        val offlineRepo = GeminiRepository(
            InMemoryGeminiSettingsStore(initialKey = "AIzaSyValidTestKey12345"),
            FakeGeminiTransport { _, _, _, _ -> error("Should not call transport") },
            isOnline = { false }
        )
        assertEquals(
            GeminiError.Offline,
            (offlineRepo.nextRandomWord() as GeminiResult.Failure).error
        )
    }

    @Test
    fun `explainWord handles nullable or omitted optional fields without parse failure`() = runBlocking {
        val partialJson = """
            {
              "word": "marry",
              "partOfSpeechDifferences": [
                { "partOfSpeech": "Verb", "explanation": "Join in marriage.", "burmeseSummary": null }
              ],
              "tenseForms": [
                { "label": "Past", "form": "married", "exampleEnglish": "They married in May." }
              ],
              "usagePatterns": [
                {
                  "title": "Direct transitive",
                  "explanationEnglish": "Use marry + person without 'with'.",
                  "examples": [{ "english": "She married him last year." }]
                }
              ]
            }
        """.trimIndent()
        val store = InMemoryGeminiSettingsStore(initialKey = "AIzaSyValidTestKey12345")
        val repo = GeminiRepository(
            store,
            FakeGeminiTransport { _, _, _, _ -> GeminiTransportResult.Success(partialJson) },
            isOnline = { true }
        )

        val result = repo.explainWord(sampleEntry)
        assertTrue(result is GeminiResult.Success)
        val data = (result as GeminiResult.Success).data
        assertEquals(1, data.partOfSpeechDifferences.size)
        assertEquals(1, data.tenseForms.size)
        assertEquals(1, data.usagePatterns.size)
        assertEquals("She married him last year.", data.usagePatterns.first().examples.first().english)
    }

    @Test
    fun `getSearchHints caches per session, respects cooldown on 429, and falls back when offline or unconfigured`() = runBlocking {
        val hintsJson = """
            {
              "hints": [
                "Search English, Burmese, or slang",
                "Try \"ghosting\" or \"burnout\"",
                "Try \"break a leg\"",
                "မြန်မာလို သို့မဟုတ် အင်္ဂလိပ်လို ရှာပါ",
                "ok"
              ]
            }
        """.trimIndent()
        val store = InMemoryGeminiSettingsStore(initialKey = "AIzaSyValidTestKey12345")
        val transport = FakeGeminiTransport { _, _, _, _ -> GeminiTransportResult.Success(hintsJson) }
        val repo = GeminiRepository(store, transport, isOnline = { true })

        val first = repo.getSearchHints(nowMs = 1_000L)
        assertTrue(first is GeminiResult.Success)
        first as GeminiResult.Success
        assertFalse(first.fromCache)
        // Filters out the duplicate default hint and the too-short "ok".
        assertEquals(
            listOf(
                "Try \"ghosting\" or \"burnout\"",
                "Try \"break a leg\"",
                "မြန်မာလို သို့မဟုတ် အင်္ဂလိပ်လို ရှာပါ"
            ),
            first.data
        )
        assertEquals(1, transport.callCount)

        // Second call serves from session cache with zero extra network requests.
        val cached = repo.getSearchHints(nowMs = 2_000L)
        assertTrue(cached is GeminiResult.Success)
        assertTrue((cached as GeminiResult.Success).fromCache)
        assertEquals(1, transport.callCount)

        // Rate-limited repo backs off instead of hammering API on rapid retries.
        val rateTransport = FakeGeminiTransport { _, _, _, _ ->
            GeminiTransportResult.Error(GeminiError.RateLimited(retryAfterSeconds = 60))
        }
        val rateRepo = GeminiRepository(store, rateTransport, isOnline = { true })
        assertTrue(rateRepo.getSearchHints(nowMs = 10_000L) is GeminiResult.Failure)
        assertEquals(1, rateTransport.callCount)
        assertTrue(rateRepo.getSearchHints(nowMs = 20_000L) is GeminiResult.Failure)
        assertEquals(1, rateTransport.callCount) // still in cooldown

        // Offline / missing key return clean failures without touching transport.
        val offlineRepo = GeminiRepository(
            store,
            FakeGeminiTransport { _, _, _, _ -> error("Should not call transport") },
            isOnline = { false }
        )
        assertEquals(GeminiError.Offline, (offlineRepo.getSearchHints() as GeminiResult.Failure).error)

        val noKeyRepo = GeminiRepository(
            InMemoryGeminiSettingsStore(initialKey = ""),
            FakeGeminiTransport { _, _, _, _ -> error("Should not call transport") },
            isOnline = { true }
        )
        assertEquals(GeminiError.MissingApiKey, (noKeyRepo.getSearchHints() as GeminiResult.Failure).error)
    }

    @Test
    fun `getFeaturedWords caches per session, records seen words, and respects 429 cooldown`() = runBlocking {
        val featuredJson = """
            {
              "words": [
                {
                  "englishWord": "lowkey",
                  "pronunciation": "ˈloʊki",
                  "burmeseWord": "တိတ်တဆိတ် / နည်းနည်း",
                  "partOfSpeech": "Adverb",
                  "meaning": "Quietly or somewhat.",
                  "slangTerm": "lowkey",
                  "slangContext": "Casual · Everyday",
                  "exampleEnglish": "I lowkey love rainy afternoons.",
                  "exampleBurmese": "မိုးရွာတဲ့နေ့လယ်ခင်းတွေကို တိတ်တဆိတ်သဘောကျတယ်။"
                },
                {
                  "englishWord": "touch grass",
                  "pronunciation": "tʌtʃ ɡræs",
                  "burmeseWord": "အပြင်ထွက်လေရှူပါ",
                  "partOfSpeech": "Expression",
                  "meaning": "Go outside and disconnect from screens.",
                  "slangTerm": "go outside",
                  "slangContext": "Internet slang",
                  "exampleEnglish": "Put your phone down and touch grass.",
                  "exampleBurmese": "ဖုန်းချပြီး အပြင်ထွက်လေရှူပါဦး။"
                }
              ]
            }
        """.trimIndent()

        val store = InMemoryGeminiSettingsStore(initialKey = "AIzaSyValidTestKey12345")
        val transport = FakeGeminiTransport { _, _, _, _ -> GeminiTransportResult.Success(featuredJson) }
        val repo = GeminiRepository(store, transport, isOnline = { true })

        val first = repo.getFeaturedWords(nowMs = 1_000L)
        assertTrue(first is GeminiResult.Success)
        first as GeminiResult.Success
        assertFalse(first.fromCache)
        assertEquals(2, first.data.size)
        assertEquals("lowkey", first.data.first().englishWord)
        assertEquals("Casual · Everyday", first.data.first().slangContext)
        assertTrue("lowkey" in repo.seenRandomWordsSnapshot())
        assertEquals(1, transport.callCount)

        // Second call serves from session cache with zero extra network calls.
        val cached = repo.getFeaturedWords(nowMs = 2_000L)
        assertTrue(cached is GeminiResult.Success)
        assertTrue((cached as GeminiResult.Success).fromCache)
        assertEquals(1, transport.callCount)

        // 429 cooldown prevents hammering on recomposition/retries.
        val rateTransport = FakeGeminiTransport { _, _, _, _ ->
            GeminiTransportResult.Error(GeminiError.RateLimited(retryAfterSeconds = 60))
        }
        val rateRepo = GeminiRepository(store, rateTransport, isOnline = { true })
        assertTrue(rateRepo.getFeaturedWords(nowMs = 10_000L) is GeminiResult.Failure)
        assertTrue(rateRepo.getFeaturedWords(nowMs = 20_000L) is GeminiResult.Failure)
        assertEquals(1, rateTransport.callCount)

        // Offline / missing key fall back cleanly without touching transport.
        val offlineRepo = GeminiRepository(
            store,
            FakeGeminiTransport { _, _, _, _ -> error("Should not call transport") },
            isOnline = { false }
        )
        assertEquals(GeminiError.Offline, (offlineRepo.getFeaturedWords() as GeminiResult.Failure).error)
    }

    @Test
    fun `askSearch for single word requests and parses compact Past Present Future breakdown`() = runBlocking {
        val singleWordJson = """
            {
              "query": "romanization",
              "partOfSpeech": "Noun",
              "pronunciation": "/ˌroʊmənəˈzeɪʃən/",
              "summaryEnglish": "Writing a non-Latin language using the Latin alphabet.",
              "summaryBurmese": "လက်တင်အက္ခရာဖြင့် အသံထွက်ပြောင်းရေးသားခြင်း။",
              "tenseBreakdown": [
                {
                  "label": "Past",
                  "form": "was romanized",
                  "burmeseNote": "ပြောင်းရေးခဲ့သည်",
                  "exampleEnglish": "The menu was romanized for tourists.",
                  "exampleBurmese": "ခရီးသွားများအတွက် မီနူးကို အင်္ဂလိပ်အက္ခရာဖြင့် ပြောင်းရေးခဲ့သည်။"
                },
                {
                  "label": "Present",
                  "form": "romanizes",
                  "burmeseNote": "ပြောင်းရေးသည်",
                  "exampleEnglish": "This app uses simple romanization.",
                  "exampleBurmese": "ဒီအက်ပ်က ရိုးရှင်းတဲ့ အသံထွက်ရေးနည်းကို သုံးတယ်။"
                },
                {
                  "label": "Future",
                  "form": "will romanize",
                  "burmeseNote": "ပြောင်းရေးမည်",
                  "exampleEnglish": "We will romanize the street signs next year.",
                  "exampleBurmese": "နောက်နှစ်မှာ လမ်းဆိုင်းဘုတ်တွေကို အင်္ဂလိပ်အက္ခရာနဲ့ ပြောင်းရေးမယ်။"
                }
              ],
              "relatedTerms": ["transliteration", "phonetic"]
            }
        """.trimIndent()

        val store = InMemoryGeminiSettingsStore(initialKey = "AIzaSyValidTestKey12345")
        val transport = FakeGeminiTransport { _, _, _, _ -> GeminiTransportResult.Success(singleWordJson) }
        val repo = GeminiRepository(store, transport, isOnline = { true })

        val result = repo.askSearch("romanization")
        assertTrue(result is GeminiResult.Success)
        val data = (result as GeminiResult.Success).data
        assertTrue(transport.lastPrompt.contains("Present / Past / Future"))
        assertEquals("Noun", data.partOfSpeech)
        assertEquals("ˌroʊmənəˈzeɪʃən", data.pronunciation)
        // Normalized into Present -> Past -> Future even when raw JSON listed Past first.
        assertEquals(listOf("Present", "Past", "Future"), data.tenseBreakdown.map { it.label })
        assertEquals("This app uses simple romanization.", data.tenseBreakdown[0].exampleEnglish)
        assertEquals("The menu was romanized for tourists.", data.tenseBreakdown[1].exampleEnglish)
        assertEquals("We will romanize the street signs next year.", data.tenseBreakdown[2].exampleEnglish)
    }

    @Test
    fun `seenHistoryStore excludes previously seen hints, showcase words, and sentences across sessions`() = runBlocking {
        val historyStore = InMemoryGeminiSeenHistoryStore(maxHints = 5, maxWords = 5, maxSentences = 5)
        historyStore.recordSeenHints(listOf("Try \"ghosting\""))
        historyStore.recordSeenShowcase(
            words = listOf("lowkey"),
            sentences = listOf("Put your phone down and touch grass.")
        )

        val store = InMemoryGeminiSettingsStore(initialKey = "AIzaSyValidTestKey12345")
        val hintsTransport = FakeGeminiTransport { _, _, _, _ ->
            GeminiTransportResult.Success(
                """{"hints":["Try \"ghosting\"","Try \"burnout\" or \"vibe\""]}"""
            )
        }
        val hintsRepo = GeminiRepository(store, hintsTransport, isOnline = { true }, seenHistoryStore = historyStore)
        val hintsResult = hintsRepo.getSearchHints() as GeminiResult.Success
        assertTrue(hintsTransport.lastPrompt.contains("try \"ghosting\""))
        assertEquals(listOf("Try \"burnout\" or \"vibe\""), hintsResult.data)

        val featuredTransport = FakeGeminiTransport { _, _, _, _ ->
            GeminiTransportResult.Success(
                """
                {
                  "words": [
                    {
                      "englishWord": "lowkey",
                      "burmeseWord": "တိတ်တဆိတ်",
                      "exampleEnglish": "I lowkey like tea.",
                      "exampleBurmese": "လက်ဖက်ရည်ကို တိတ်တဆိတ်ကြိုက်တယ်။"
                    },
                    {
                      "englishWord": "unplug",
                      "burmeseWord": "ဖုန်းခဏချသည်",
                      "exampleEnglish": "Put your phone down and touch grass.",
                      "exampleBurmese": "ဖုန်းချပြီး အပြင်ထွက်ပါ။"
                    },
                    {
                      "englishWord": "burnout",
                      "burmeseWord": "ပင်ပန်းနွမ်းနယ်မှု",
                      "exampleEnglish": "Take a break to avoid burnout.",
                      "exampleBurmese": "ပင်ပန်းနွမ်းနယ်မှုမဖြစ်အောင် ခဏနားပါ။"
                    }
                  ]
                }
                """.trimIndent()
            )
        }
        val featuredRepo = GeminiRepository(store, featuredTransport, isOnline = { true }, seenHistoryStore = historyStore)
        val featuredResult = featuredRepo.getFeaturedWords() as GeminiResult.Success
        assertTrue(featuredTransport.lastPrompt.contains("lowkey"))
        assertTrue(featuredTransport.lastPrompt.contains("put your phone down and touch grass."))
        // Filters out both seen word ("lowkey") and seen example sentence ("Put your phone down...").
        assertEquals(listOf("burnout"), featuredResult.data.map { it.englishWord })
    }

    @Test
    fun `askSearch for multi-word sentence returns corrected sentence and concise grammar issues`() = runBlocking {
        val sentenceJson = """
            {
              "query": "that was my fault boss",
              "correctedSentence": "That was my fault, boss.",
              "correctedBurmese": "အဲဒါ ကျွန်တော့်အမှားပါ ဆရာ။",
              "grammarStatus": "Corrected",
              "grammarIssues": [
                {
                  "issue": "Missing comma before direct address ('boss')",
                  "correction": "Put a comma before a person's title or name at the end of a sentence.",
                  "burmeseNote": "ဝါကျအဆုံးတွင် လူတစ်ဦးကို ခေါ်ဝေါ်သည့်အခါ ရှေ့မှ ကော်မာ (,) ထည့်ရသည်။"
                },
                {
                  "issue": "Capitalization & ending punctuation",
                  "correction": "Capitalize 'That' and end with a period.",
                  "burmeseNote": "ဝါကျအစ စာလုံးကြီးနှင့် အဆုံးတွင် အစက် (.) ထည့်ပါ။"
                }
              ],
              "naturalExpressions": [
                {
                  "english": "My apologies, boss — that was on me.",
                  "burmese": "တောင်းပန်ပါတယ် ဆရာ၊ အဲဒါ ကျွန်တော့်အမှားပါ။",
                  "note": "Polite workplace"
                },
                {
                  "english": "My bad, I messed that up. I'll fix it right away.",
                  "burmese": "ကျွန်တော့်အမှားပါ၊ ချက်ချင်းပြန်ပြင်လိုက်ပါ့မယ်။",
                  "note": "Casual with coworkers"
                }
              ],
              "relatedTerms": ["my bad", "take responsibility"]
            }
        """.trimIndent()

        val store = InMemoryGeminiSettingsStore(initialKey = "AIzaSyValidTestKey12345")
        val transport = FakeGeminiTransport { _, _, _, _ -> GeminiTransportResult.Success(sentenceJson) }
        val repo = GeminiRepository(store, transport, isOnline = { true })

        val result = repo.askSearch("that was my fault boss")
        assertTrue(result is GeminiResult.Success)
        val data = (result as GeminiResult.Success).data
        assertTrue(transport.lastPrompt.contains("correctedSentence"))
        assertTrue(transport.lastPrompt.contains("grammarIssues"))
        assertTrue(transport.lastPrompt.contains("everyday/conversational"))
        assertEquals("That was my fault, boss.", data.correctedSentence)
        assertEquals("အဲဒါ ကျွန်တော့်အမှားပါ ဆရာ။", data.correctedBurmese)
        assertEquals("Corrected", data.grammarStatus)
        assertEquals(2, data.grammarIssues.size)
        assertEquals(2, data.naturalExpressions.size)
        assertEquals("Casual with coworkers", data.naturalExpressions[1].note)
        assertTrue(data.grammarIssues.first().issue.contains("comma"))
    }

    @Test
    fun `fixEntryBilingual locks original headword, normalizes bilingual text, and caches per session`() = runBlocking {
        val fixJson = """
            {
              "englishWord": "hallucinated_other_word",
              "burmeseWord": "  ပြေးသည်   / လည်ပတ်စေသည် ",
              "meaning": "To move quickly on foot.\n• ပြေးသည်",
              "usageNote": "Very common in everyday phrasal verbs.",
              "exampleSentences": [
                {
                  "english": "  She runs   a small bakery. ",
                  "burmese": "သူမက   မုန့်ဆိုင်လေးတစ်ဆိုင် ဖွင့်ထားတယ်။"
                }
              ],
              "changeSummary": "Clarified Burmese headword and tightened spacing."
            }
        """.trimIndent()
        val store = InMemoryGeminiSettingsStore(initialKey = "AIzaSyValidTestKey12345")
        val transport = FakeGeminiTransport { _, _, _, _ -> GeminiTransportResult.Success(fixJson) }
        val repo = GeminiRepository(store, transport, isOnline = { true })

        val first = repo.fixEntryBilingual(sampleEntry) as GeminiResult.Success
        assertFalse(first.fromCache)
        assertTrue(transport.lastPrompt.contains("smooth, natural, everyday casual"))
        // Always locked to original headword ("run"), never replaced by hallucinated word.
        assertEquals("run", first.data.englishWord)
        assertEquals("ပြေးသည် / လည်ပတ်စေသည်", first.data.burmeseWord)
        assertEquals("She runs a small bakery.", first.data.exampleSentences.first().english)
        assertEquals("သူမက မုန့်ဆိုင်လေးတစ်ဆိုင် ဖွင့်ထားတယ်။", first.data.exampleSentences.first().burmese)
        assertEquals(1, transport.callCount)

        val cached = repo.fixEntryBilingual(sampleEntry) as GeminiResult.Success
        assertTrue(cached.fromCache)
        assertEquals(1, transport.callCount)
    }
}
