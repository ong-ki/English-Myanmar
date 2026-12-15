package com.mmeng.slangdictionary.audio

import android.content.res.AssetManager
import java.io.DataInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * Natural-voice recordings of the extended words, joined into 16 files because an APK cannot hold one
 * file per clip. Written by tools/record_extended.py, which also describes the index.
 */
class ClipPack(
    private val readIndex: () -> ByteArray,
    private val readPack: (name: String, offset: Long, length: Int) -> ByteArray
) {
    constructor(assets: AssetManager) : this(
        readIndex = { assets.open("$FOLDER/index.bin").use { it.readBytes() } },
        readPack = { name, offset, length ->
            assets.openFd("$FOLDER/$name").use { file ->
                file.createInputStream().use { input ->
                    var left = offset
                    while (left > 0) {
                        val skipped = input.skip(left)
                        check(skipped > 0) { "$name ends before $offset" }
                        left -= skipped
                    }
                    ByteArray(length).also { DataInputStream(input).readFully(it) }
                }
            }
        }
    )

    private val index: ByteBuffer by lazy {
        try {
            ByteBuffer.wrap(readIndex())
        } catch (_: IOException) {
            ByteBuffer.allocate(0)
        }
    }

    /** The MP3 of exactly this text, or null if it was never recorded. Reads from disk. */
    fun find(text: String): ByteArray? {
        val hash = MessageDigest.getInstance("SHA-1").digest(text.toByteArray())
        val key = ByteBuffer.wrap(hash).long
        var low = 0
        var high = index.capacity() / ROW_BYTES - 1
        while (low <= high) {
            val middle = (low + high) ushr 1
            val row = middle * ROW_BYTES
            // Flipping the sign bit compares the hashes as unsigned numbers, the way they are sorted.
            val order = (index.getLong(row) xor Long.MIN_VALUE).compareTo(key xor Long.MIN_VALUE)
            when {
                order < 0 -> low = middle + 1
                order > 0 -> high = middle - 1
                else -> {
                    val pack = "pack_${((hash[0].toInt() ushr 4) and 0xF).toString(16)}.mp3"
                    return readPack(pack, index.getInt(row + 8).toLong(), index.getInt(row + 12))
                }
            }
        }
        return null
    }

    private companion object {
        const val FOLDER = "audio_pack"
        const val ROW_BYTES = 16
    }
}
