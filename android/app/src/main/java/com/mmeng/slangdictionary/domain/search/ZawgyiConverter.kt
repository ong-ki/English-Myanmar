package com.mmeng.slangdictionary.domain.search

import com.google.myanmartools.TransliterateZ2U
import com.google.myanmartools.ZawgyiDetector

/** One way to read what the user typed. [isConverted] is true when it was translated from Zawgyi. */
internal data class QueryReading(val text: String, val isConverted: Boolean)

/** Detects Zawgyi-encoded input and converts it to Unicode, using Google's myanmar-tools. */
internal class ZawgyiConverter {

    private val detector = ZawgyiDetector()
    private val toUnicode = TransliterateZ2U("Zawgyi to Unicode")

    /**
     * Readings to try, most likely first. Zawgyi and Unicode share code points, so a short query can
     * be ambiguous; in that case both readings are returned instead of guessing.
     */
    fun readingsOf(text: String): List<QueryReading> {
        val asTyped = QueryReading(text, isConverted = false)
        if (!BurmeseText.containsBurmese(text)) return listOf(asTyped)

        val probability = detector.getZawgyiProbability(text)
        if (probability < CERTAINLY_UNICODE) return listOf(asTyped)

        val converted = QueryReading(toUnicode.convert(text), isConverted = true)
        return when {
            converted.text == text -> listOf(asTyped)
            probability > PROBABLY_ZAWGYI -> listOf(converted, asTyped)
            else -> listOf(asTyped, converted)
        }
    }

    private companion object {
        const val CERTAINLY_UNICODE = 0.01
        const val PROBABLY_ZAWGYI = 0.9
    }
}
