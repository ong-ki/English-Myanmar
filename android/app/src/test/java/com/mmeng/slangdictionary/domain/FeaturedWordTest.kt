package com.mmeng.slangdictionary.domain

import com.mmeng.slangdictionary.domain.search.SeedDictionary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeaturedWordTest {
    private fun shuffled(seed: Int) = FeaturedWord.shuffled(SeedDictionary.entries, seed)

    @Test
    fun `the order depends only on the seed`() {
        assertEquals(shuffled(1), shuffled(1))
        assertNotEquals(shuffled(1), shuffled(2))
    }

    @Test
    fun `shows many words before any comes back`() {
        val ids = shuffled(1).map { it.entry.id }
        assertTrue("only ${ids.size} words", ids.size >= 90)
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `copes with an empty dictionary`() {
        assertEquals(emptyList<FeaturedWord>(), FeaturedWord.shuffled(emptyList(), 1))
    }

    @Test
    fun `mergeShowcase keeps single primary item first and appends deduplicated fallback items`() {
        val local = shuffled(1).take(5)
        val singlePrimary = listOf(local.last())

        val merged = FeaturedWord.mergeShowcase(primary = singlePrimary, fallback = local)

        assertEquals(local.size, merged.size)
        assertTrue(merged.size >= 2)
        assertEquals(local.last().entry.englishWord, merged.first().entry.englishWord)
        assertEquals(
            merged.size,
            merged.map { it.entry.englishWord.trim().lowercase() }.toSet().size
        )
    }
}
