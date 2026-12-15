package com.mmeng.slangdictionary.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TypewriterTest {
    private val burmeseHint = "မြန်မာလို သို့မဟုတ် အင်္ဂလိပ်လို ရှာပါ"

    @Test
    fun latinTextIsTypedOneLetterAtATime() {
        val text = "Try \"lowkey\""
        assertEquals((1..text.length).toList(), Typewriter.characterEnds(text))
    }

    @Test
    fun emptyTextHasNothingToType() {
        assertEquals(emptyList<Int>(), Typewriter.characterEnds(""))
        assertEquals("", Typewriter.typed("", emptyList(), 3))
    }

    @Test
    fun aBurmeseSyllableWithItsMarksIsOneStep() {
        // က + ိ + ု: one syllable, never shown without its vowel marks.
        assertEquals(listOf(3), Typewriter.characterEnds("ကို"))
    }

    @Test
    fun aStackedConsonantStaysWithTheOneAboveIt() {
        val text = "အင်္ဂ"
        val ends = Typewriter.characterEnds(text)
        assertEquals(text.length, ends.last())
        ends.forEach { assertFalse("cut after a virama at $it", text[it - 1] == '္') }
    }

    @Test
    fun everyBurmeseStepEndsOnAWholeCharacter() {
        val ends = Typewriter.characterEnds(burmeseHint)
        assertEquals(burmeseHint.length, ends.last())
        assertEquals(ends.sorted().distinct(), ends)
        for (end in ends.dropLast(1)) {
            val next = burmeseHint[end]
            val type = Character.getType(next).toByte()
            assertFalse(
                "a mark split off at $end",
                type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
            )
            assertFalse("cut after a virama at $end", burmeseHint[end - 1] == '္')
        }
        // Fewer steps than code units: the marks travel with their letters.
        assertTrue(ends.size < burmeseHint.length)
    }

    @Test
    fun emojiAreNeverSplit() {
        val text = "hi 👋🏽 👩‍💻"
        val ends = Typewriter.characterEnds(text)
        assertEquals(text.length, ends.last())
        ends.forEach { assertFalse("half an emoji at $it", Character.isHighSurrogate(text[it - 1])) }
        ends.forEach { assertFalse("a joiner cut at $it", text[it - 1] == '‍') }
    }

    @Test
    fun typedGivesWholePrefixesAndClampsTheCount() {
        val ends = Typewriter.characterEnds(burmeseHint)
        assertEquals("", Typewriter.typed(burmeseHint, ends, 0))
        assertEquals("မြ", Typewriter.typed(burmeseHint, ends, 1))
        assertEquals(burmeseHint, Typewriter.typed(burmeseHint, ends, ends.size))
        assertEquals(burmeseHint, Typewriter.typed(burmeseHint, ends, ends.size + 5))
        val prefixes = (0..ends.size).map { Typewriter.typed(burmeseHint, ends, it) }
        prefixes.zipWithNext().forEach { (shorter, longer) -> assertTrue(longer.startsWith(shorter)) }
    }

    @Test
    fun holdIsAboutTwoSeconds() {
        assertTrue(Typewriter.HOLD_MILLIS in 2_000L..2_500L)
        assertTrue(Typewriter.DELETE_MILLIS < Typewriter.TYPE_MILLIS)
    }
}
