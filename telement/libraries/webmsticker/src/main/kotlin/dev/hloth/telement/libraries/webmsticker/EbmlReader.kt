/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

private const val MAX_ELEMENTS = 20_000
private const val MAX_ID_BYTES = 4
private const val MAX_SIZE_BYTES = 8

/** An EBML element, whose data is from [start] to [end]. That is its parent's end when [isSizeKnown] is false. */
internal data class EbmlElement(val id: Int, val start: Int, val end: Int, val isSizeKnown: Boolean)

/**
 * Reads the EBML elements of a file. Every size comes from the file, so each is compared with the bytes left before it
 * is used, and nothing is allocated from one.
 * @param bytes the file.
 * @param unsizedIds the elements that may leave their size unknown.
 */
internal class EbmlReader(private val bytes: ByteArray, private val unsizedIds: Set<Int>) {
    private var elementCount = 0

    /** Reads the element at [position] of a parent that ends at [end]. */
    fun readElement(position: Int, end: Int): EbmlElement {
        if (++elementCount > MAX_ELEMENTS) throw UnreadableStickerException("More than $MAX_ELEMENTS elements")
        val idLength = readNumberLength(position, end, MAX_ID_BYTES)
        var id = 0
        for (index in position until position + idLength) id = id shl Byte.SIZE_BITS or unsignedByteAt(index)
        val sizePosition = position + idLength
        val sizeLength = readNumberLength(sizePosition, end, MAX_SIZE_BYTES)
        val size = readNumber(sizePosition, sizeLength)
        val start = sizePosition + sizeLength
        if (size == unknownSize(sizeLength)) {
            if (id !in unsizedIds) throw UnreadableStickerException("An element of unknown size")
            return EbmlElement(id, start, end, isSizeKnown = false)
        }
        if (size > end - start) throw UnreadableStickerException("An element runs past the end of its parent")
        return EbmlElement(id, start, start + size.toInt(), isSizeKnown = true)
    }

    inline fun forEachChild(parent: EbmlElement, action: (EbmlElement) -> Unit) {
        var position = parent.start
        while (position < parent.end) {
            val child = readElement(position, parent.end)
            action(child)
            position = child.end
        }
    }

    /** The length of the variable-size number at [position], which its first byte tells. */
    fun readNumberLength(position: Int, end: Int, longest: Int = MAX_SIZE_BYTES): Int {
        if (position >= end) throw UnreadableStickerException("The file ends inside an element")
        val length = unsignedByteAt(position).countLeadingZeroBits() - (Int.SIZE_BITS - Byte.SIZE_BITS) + 1
        if (length > longest || length > end - position) throw UnreadableStickerException("A number is too long")
        return length
    }

    /** The variable-size number at [position], without its length marker. */
    fun readNumber(position: Int, length: Int): Long {
        var number = (unsignedByteAt(position) and (0xFF shr length)).toLong()
        for (index in position + 1 until position + length) number = number shl Byte.SIZE_BITS or unsignedByteAt(index).toLong()
        return number
    }

    fun readUnsigned(element: EbmlElement): Long {
        if (element.end - element.start > Long.SIZE_BYTES) throw UnreadableStickerException("An integer is too long")
        var number = 0L
        for (index in element.start until element.end) number = number shl Byte.SIZE_BITS or unsignedByteAt(index).toLong()
        if (number < 0) throw UnreadableStickerException("An integer is too large")
        return number
    }

    fun readText(element: EbmlElement): String = String(bytes, element.start, element.end - element.start, Charsets.US_ASCII).trimEnd('\u0000')

    private fun unsignedByteAt(index: Int) = bytes[index].toInt() and 0xFF

    private fun unknownSize(length: Int) = (1L shl 7 * length) - 1
}
