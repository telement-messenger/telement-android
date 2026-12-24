/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.viewer.telement

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.mediaviewer.impl.viewer.MediaViewerPageData
import io.element.android.libraries.mediaviewer.impl.viewer.aMediaViewerPageData
import io.element.android.libraries.mediaviewer.impl.viewer.aMediaViewerPageDataLoading
import org.junit.Test

/** The pages from the newest to the oldest: N and O load newer and older ones, other letters are pictures, and brackets are around the one on the screen. */
class ViewerPagesTest {
    private val lastPicture = ViewerItemId(EventId("\$A"), MediaSource("A"))

    @Test
    fun `stays on its picture, whatever comes or goes around it`() {
        assertChanges("N [A] O", "N B A C O", to = "N B [A] C O")
        assertChanges("N B [A] C O", "N A O", to = "N [A] O")
        assertChanges("N B C [D] O", "B D", to = "B [D]")
    }

    @Test
    fun `goes to what takes a deleted picture's place`() {
        assertChanges("N B [A] C O", "N B C O", to = "N B [C] O")
        assertChanges("B [A]", "B", to = "[B]")
        assertChanges("[A] C", "C", to = "[C]")
        // Not to a loading page while there is another picture
        assertChanges("N [A] C O", "N C O", to = "N [C] O")
        assertChanges("N B [A] O", "N B O", to = "N [B] O")
        assertChanges("N [B] O", "N O", to = "N [O]")
        // One that was being sent, with newer ones at the same time
        assertChanges("N B [e] C", "N D B E C", to = "N D B [E] C")
        assertChanges("[e] C", "D E C", to = "D [E] C")
    }

    @Test
    fun `goes from a loading page to the next picture`() {
        assertChanges("N A [O]", "N A C D O", to = "N A [C] D O")
        assertChanges("N A [O]", "N B A C O", to = "N B A [C] O")
        assertChanges("[N] A O", "N B C A O", to = "N B [C] A O")
        assertChanges("[N] A O", "B C A O", to = "B [C] A O")
    }

    @Test
    fun `stays on a loading page while nothing that shows came`() {
        assertChanges("N A [O]", "N B A O", to = "N B A [O]")
        assertChanges("[N] A O", "N A C O", to = "[N] A C O")
        assertChanges("N A [O]", "A O", to = "A [O]")
    }

    @Test
    fun `goes back from a loading page to its picture when there is no more`() {
        assertChanges("N A [O]", "N A", to = "N [A]")
        assertChanges("[N] A O", "A O", to = "[A] O")
        assertChanges("A [O]", "A", to = "[A]")
    }

    @Test
    fun `goes to the last picture when nothing is left beside it, else to the same place`() {
        assertChanges("[O]", "N B A C O", to = "N B [A] C O")
        assertChanges("[O]", "N B C O", to = "[N] B C O")
        assertChanges("N B [D] C", "E", to = "[E]")
        assertThat(emptyList<MediaViewerPageData>().indexAfter(pages("N A O"), oldIndex = 1, lastPicture = lastPicture)).isEqualTo(0)
        assertThat(pages("N B A").indexAfter(emptyList(), oldIndex = 0, lastPicture = lastPicture)).isEqualTo(2)
    }

    @Test
    fun `tells the pictures of one event apart, and knows the same one twice`() {
        val gallery = listOf(aPage("1", "one"), aPage("1", "two"), aPage("1", "three"))
        assertThat(gallery.drop(1).indexAfter(gallery, oldIndex = 2, lastPicture = lastPicture)).isEqualTo(1)
        val twice = listOf(aPage("1", "one"), aPage("1", "one"))
        assertThat(twice.toList().indexAfter(twice, oldIndex = 1, lastPicture = lastPicture)).isEqualTo(1)
    }

    private fun assertChanges(before: String, after: String, to: String) {
        val index = pages(after).indexAfter(pages(before), oldIndex = before.split(" ").indexOfFirst { it.startsWith("[") }, lastPicture = lastPicture)
        val result = after.split(" ").mapIndexed { i, page -> if (i == index) "[$page]" else page }.joinToString(" ")
        assertWithMessage("From $before to $after").that(result).isEqualTo(to)
    }

    private fun pages(text: String) = text.split(" ").map { it.trim('[', ']') }.map { page ->
        when (page) {
            "N" -> aMediaViewerPageDataLoading(direction = Timeline.PaginationDirection.FORWARDS)
            "O" -> aMediaViewerPageDataLoading(direction = Timeline.PaginationDirection.BACKWARDS)
            else -> aPage(page, page)
        }
    }

    private fun aPage(event: String, url: String) = aMediaViewerPageData(mediaSource = MediaSource(url)).copy(eventId = EventId("\$$event"))
}
