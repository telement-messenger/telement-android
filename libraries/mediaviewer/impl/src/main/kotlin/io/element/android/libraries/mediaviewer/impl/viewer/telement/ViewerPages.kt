/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.viewer.telement

import io.element.android.libraries.mediaviewer.impl.viewer.MediaViewerPageData

/**
 * The page to be on once the pages changed from [old] to these, coming from the one at [oldIndex]. Pages come and go as more of the room loads, and as
 * pictures get shown, hidden or deleted (TL-MED-009). It is the first of these that is there:
 * 1. the same picture;
 * 2. from a picture that is gone: the picture after the nearest newer one, the one before the nearest older one, or one of these two;
 * 3. what now follows the nearest newer picture, or that picture itself when nothing does;
 * 4. what is now before the nearest older one, or that one itself;
 * 5. the [lastPicture] that was on the screen, else the same place in the list.
 *
 * So from a loading page it goes to what came next to the picture beside it, stays while nothing did, and goes back to that picture when there is no more.
 */
internal fun List<MediaViewerPageData>.indexAfter(old: List<MediaViewerPageData>, oldIndex: Int, lastPicture: ViewerItemId?): Int {
    fun indexOf(id: ViewerItemId?): Int? = id?.let { wanted -> indexOfFirst { it.itemId() == wanted } }?.takeIf { it >= 0 }
    val id = old.getOrNull(oldIndex)?.itemId()
    // The same item can be there twice
    if (id != null && getOrNull(oldIndex)?.itemId() == id) return oldIndex
    indexOf(id)?.let { return it }
    val newer = old.take(oldIndex).asReversed().firstNotNullOfOrNull { indexOf(it.itemId()) }
    val older = old.drop(oldIndex + 1).firstNotNullOfOrNull { indexOf(it.itemId()) }
    if (id != null) {
        listOfNotNull(newer?.plus(1), older?.minus(1), newer, older).firstOrNull { getOrNull(it)?.itemId() != null }?.let { return it }
    }
    return when {
        newer != null -> (newer + 1).coerceAtMost(lastIndex)
        older != null -> (older - 1).coerceAtLeast(0)
        else -> indexOf(lastPicture) ?: oldIndex.coerceIn(0, lastIndex.coerceAtLeast(0))
    }
}
