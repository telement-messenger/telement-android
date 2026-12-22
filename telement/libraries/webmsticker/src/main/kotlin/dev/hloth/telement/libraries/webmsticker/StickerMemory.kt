/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

/**
 * Bounds what the stickers on the screen hold together of the app's heap, which the loader's cache can't take back from
 * them. For the main thread.
 */
internal class StickerMemory(private val maxBytes: Int) {
    private val rowCounts = mutableMapOf<LoadedSticker, Int>()

    /** Returns whether a row may keep [sticker]. If so, it has to [release] it later. */
    fun hold(sticker: LoadedSticker): Boolean {
        val rowCount = rowCounts[sticker] ?: 0
        if (rowCount == 0 && rowCounts.keys.sumOf { it.heapByteCount() } + sticker.heapByteCount() > maxBytes) return false
        rowCounts[sticker] = rowCount + 1
        return true
    }

    fun release(sticker: LoadedSticker) {
        val rowCount = rowCounts[sticker] ?: return
        if (rowCount == 1) rowCounts.remove(sticker) else rowCounts[sticker] = rowCount - 1
    }
}
