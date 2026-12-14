package com.mmeng.slangdictionary.audio

import com.mmeng.slangdictionary.domain.search.ExtendedWords
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile

/** If these fail after editing the extended words, run tools/record_extended.py. */
class ClipPackTest {

    private val folder = File("src/main/assets/audio_pack")
    private val pack = ClipPack(
        readIndex = { File(folder, "index.bin").readBytes() },
        readPack = { name, offset, length ->
            RandomAccessFile(File(folder, name), "r").use { file ->
                file.seek(offset)
                ByteArray(length).also(file::readFully)
            }
        }
    )

    @Test
    fun `every speaker button of an extended word has a natural recording`() {
        assumeTrue("The packs are not in git", folder.exists())
        val words = ExtendedWords.parse(File("src/main/assets/extended_words.tsv").readLines().asSequence())
        val missing = generateSequence(ExtendedWords.FIRST_ID) { it + 1 }.map(words::find).takeWhile { it != null }
            .flatMap { entry ->
                listOf(entry!!.englishWord) + entry.exampleSentences.map { it.english } +
                    entry.localSlang.filter { it.audioAsset.isNullOrEmpty() }.map { it.exampleEnglish.ifEmpty { it.term } }
            }
            .filter { text -> pack.find(text)?.let(::isMp3) != true }
            .toList()
        assertTrue("${missing.size} without a recording: ${missing.take(20)}", missing.isEmpty())
    }

    @Test
    fun `finds the clip of exactly the text asked for`() {
        assumeTrue("The packs are not in git", folder.exists())
        val shared = File("src/main/assets/audio").listFiles().orEmpty().first { Regex("word_\\d+_happy_[0-9a-f]{8}.mp3").matches(it.name) }
        assertArrayEquals(shared.readBytes(), pack.find("happy"))
        assertNull(pack.find("blorptastic"))
    }

    private fun isMp3(clip: ByteArray) =
        clip.size > 1_000 && clip[0] == 0xFF.toByte() && (clip[1].toInt() and 0xE0) == 0xE0
}
