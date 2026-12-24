/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.viewer.telement

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.mediaviewer.impl.details.MediaBottomSheetState
import io.element.android.libraries.mediaviewer.impl.viewer.MediaViewerEvent
import io.element.android.libraries.mediaviewer.impl.viewer.MediaViewerPageData
import io.element.android.libraries.mediaviewer.impl.viewer.MediaViewerState
import kotlinx.collections.immutable.ImmutableList

/**
 * The viewer's pages with the pager over them. Nothing else knows the page on the screen: the title and the buttons take their picture from here, and the
 * presenter only hears which one it is. New pages wait while somebody swipes or has a picture's details open, as they could take away what that is about.
 */
@Stable
internal class ViewerPager(
    startPages: ImmutableList<MediaViewerPageData>,
    startIndex: Int,
    private val openedEventId: EventId?,
) {
    var pages by mutableStateOf(startPages)
        private set
    val state = PagerState(startIndex) { pages.size }
    val pageOnScreen: MediaViewerPageData?
        get() = pages.getOrNull(state.currentPage)

    private var lastPage = startIndex to pageOnScreen?.itemId()
    private var lastPicture = pageOnScreen?.itemId()

    /** Goes on with [newPages]. Returns whether the picture on the screen, or its index, is another one than after the last call. */
    fun goOnWith(newPages: ImmutableList<MediaViewerPageData>): Boolean {
        if (newPages != pages) {
            // There are no pages at first when the viewer over Media and files comes back after the process ended
            val picture = lastPicture ?: newPages.mapNotNull { it.itemId() }.firstOrNull { it.eventId == openedEventId }
            val index = newPages.indexAfter(old = pages, oldIndex = state.currentPage, lastPicture = picture)
            pages = newPages
            // The pager would look for its page by the key, which passes from a loading page to a picture that may be hidden
            state.requestScrollToPage(index)
        }
        val page = state.currentPage to pageOnScreen?.itemId()
        val isAnotherOne = page != lastPage
        lastPage = page
        lastPicture = page.second ?: lastPicture
        return isAnotherOne
    }
}

@Composable
internal fun rememberViewerPager(state: MediaViewerState): ViewerPager {
    // Not saved, as the presenter knows better where to start when the viewer comes back after Forward
    val pager = remember { ViewerPager(state.listData, state.currentIndex, state.initiallySelectedEventId) }
    val canPagesChange = !pager.state.isScrollInProgress && state.mediaBottomSheetState == MediaBottomSheetState.Hidden
    LaunchedEffect(state.listData, canPagesChange) {
        if (canPagesChange && pager.goOnWith(state.listData)) {
            state.eventSink(MediaViewerEvent.OnNavigateTo(pager.state.currentPage))
        }
    }
    return pager
}
