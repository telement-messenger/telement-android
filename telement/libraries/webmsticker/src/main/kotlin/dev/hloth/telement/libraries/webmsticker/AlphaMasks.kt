/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import java.io.ByteArrayOutputStream
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater

/** The decoded alpha of a sticker's pictures, by the number of their block, kept compressed. */
internal class AlphaMasks {
    private val compressed = mutableMapOf<Int, ByteArray>()

    var byteCount = 0
        private set

    fun put(number: Int, mask: ByteArray) {
        val deflater = Deflater(Deflater.BEST_SPEED)
        val output = ByteArrayOutputStream()
        try {
            DeflaterOutputStream(output, deflater).use { it.write(mask) }
        } finally {
            deflater.end()
        }
        val bytes = output.toByteArray()
        byteCount += bytes.size - (compressed.put(number, bytes)?.size ?: 0)
    }

    /** Fills [into] with a mask; false when that block's alpha gave no picture. Any thread may read once all are put. */
    fun read(number: Int, into: ByteArray): Boolean {
        val bytes = compressed[number] ?: return false
        val inflater = Inflater()
        try {
            inflater.setInput(bytes)
            var length = 0
            while (length < into.size) {
                val count = inflater.inflate(into, length, into.size - length)
                if (count == 0) return false
                length += count
            }
        } catch (ignored: DataFormatException) {
            return false
        } finally {
            inflater.end()
        }
        return true
    }
}
