/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.libraries.mediaviewer.impl.viewer.telement

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.mediaviewer.api.anImageMediaInfo
import io.element.android.libraries.mediaviewer.impl.details.MediaBottomSheetState
import io.element.android.libraries.mediaviewer.impl.details.aMediaBottomSheetStateDetails
import io.element.android.libraries.mediaviewer.impl.viewer.MediaViewerEvent
import io.element.android.libraries.mediaviewer.impl.viewer.MediaViewerPageData
import io.element.android.libraries.mediaviewer.impl.viewer.MediaViewerState
import io.element.android.libraries.mediaviewer.impl.viewer.MediaViewerView
import io.element.android.libraries.mediaviewer.impl.viewer.aMediaViewerPageData
import io.element.android.libraries.mediaviewer.impl.viewer.aMediaViewerState
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.EnsureNeverCalled
import io.element.android.tests.testutils.clickOn
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import org.robolectric.annotation.Config

private const val A_DATE = "A date"
private const val TO_OLDER = 1
private const val TO_NEWER = -1

/**
 * The pages from the newest to the oldest, which are from right to left on the screen: N and O load newer and older ones, h is hidden and so no page, other
 * letters are pictures, A is the one that was opened, and the viewer starts on the one in brackets.
 */
class ViewerPagerTest : RobolectricTest() {
    private val events = mutableListOf<MediaViewerEvent>()
    private var state by mutableStateOf(aState("[A]"))
    private var viewer by mutableIntStateOf(0)
    private var isShown by mutableStateOf(true)

    @Test
    fun `goes to the opened picture when there were no pages at first`() = runAndroidComposeUiTest<ComponentActivity> {
        setViewer("")
        change("O")
        letPagesBeSeen()

        change("N B A C O")

        assertIsOn("A", index = 2)
        assertThat(loaded()).containsExactly("A")
    }

    @Test
    fun `goes from a loading page to the picture beside its own, when the page's key passed to a hidden one`() = runAndroidComposeUiTest<ComponentActivity> {
        setViewer("[N] A")
        assertThat(loaded()).isEmpty()

        change("D C h A", firstKey = -2)

        assertIsOn("C", index = 1)
    }

    @Test
    fun `a swipe gets where it goes when the pages change on the way`() = runAndroidComposeUiTest<ComponentActivity> {
        setViewer("[A]")
        // The page it comes from goes away
        assertSwipe("[A] B O", TO_OLDER, "h B C O", firstKey = 0, to = "B", index = 0)
        assertSwipe("N B [A]", TO_NEWER, "N C B h", firstKey = -1, to = "B", index = 2)
        assertSwipe("[N] A B", TO_OLDER, "A B", firstKey = 1, to = "A", index = 0)
        // It goes to a loading page, whose key passes to a hidden picture
        assertSwipe("N [A]", TO_NEWER, "E D C h A", firstKey = -3, to = "C", index = 2)
        assertSwipe("N [A] O", TO_OLDER, "A h C D E", firstKey = 1, to = "C", index = 1)
    }

    @Test
    fun `a loading page asks beside a picture, and again when a swipe got there`() = runAndroidComposeUiTest<ComponentActivity> {
        setViewer("N [A]")
        val (loading, picture) = state.listData
        assertThat(asked()).containsExactly(false)

        swipe(TO_NEWER, changesAt = 0.3f) {
            state = state.copy(listData = persistentListOf((loading as MediaViewerPageData.Loading).copy(timestamp = 1), picture))
        }
        letPagesBeSeen()

        assertThat(asked().last()).isTrue()
        assertThat(navigatedTo()).containsExactly(0)
    }

    @Test
    @Config(qualifiers = "h1024dp")
    fun `the details stay with their picture when it goes away`() = runAndroidComposeUiTest<ComponentActivity> {
        setViewer("[A] C")
        state = state.copy(mediaBottomSheetState = aMediaBottomSheetStateDetails())
        waitForIdle()

        change("C", firstKey = 1)
        waitForIdle()
        clickOn(CommonStrings.action_open_with)
        assertThat(events.filterIsInstance<MediaViewerEvent.OpenWith>().single().data.mediaSource.safeUrl).isEqualTo("A")

        state = state.copy(mediaBottomSheetState = MediaBottomSheetState.Hidden)
        assertIsOn("C", index = 0)
    }

    @Test
    fun `starts where the presenter says when it comes back after Forward`() = runAndroidComposeUiTest<ComponentActivity> {
        setViewer("[A] B C")
        swipe(TO_OLDER, changesAt = 0.3f) {}
        assertIsOn("B", index = 1)

        isShown = false
        waitForIdle()
        events.clear()
        state = aState("[B] C", firstKey = 1)
        isShown = true
        letPagesBeSeen()

        assertThat(loaded()).containsExactly("B")
        assertThat(navigatedTo()).isEmpty()
    }

    private fun AndroidComposeUiTest<ComponentActivity>.setViewer(pages: String) {
        state = aState(pages)
        setSafeContent {
            val stateHolder = rememberSaveableStateHolder()
            if (isShown) {
                key(viewer) {
                    stateHolder.SaveableStateProvider(viewer) {
                        MediaViewerView(
                            state = state,
                            textFileViewer = { _, _ -> },
                            onBackClick = EnsureNeverCalled(),
                            audioFocus = null,
                        )
                    }
                }
            }
        }
        letPagesBeSeen()
    }

    private fun change(pages: String, firstKey: Long = 0) {
        state = state.copy(listData = aState(pages, firstKey).listData)
    }

    /** Before the middle of the swipe, and after it. */
    private fun AndroidComposeUiTest<ComponentActivity>.assertSwipe(
        pages: String,
        direction: Int,
        newPages: String,
        firstKey: Long,
        to: String,
        index: Int,
    ) = listOf(0.3f, 0.7f).forEach { changesAt ->
        events.clear()
        viewer++
        state = aState(pages)
        letPagesBeSeen()
        swipe(direction, changesAt) { change(newPages, firstKey) }
        assertIsOn(to, index, message = "$pages to $newPages at $changesAt")
    }

    /** With a finger that goes on after the change. */
    private fun AndroidComposeUiTest<ComponentActivity>.swipe(direction: Int, changesAt: Float, change: () -> Unit) {
        fun move(way: Float) = onRoot().performTouchInput { repeat(10) { moveBy(Offset(direction * way * width / 10, 0f)) } }
        onRoot().performTouchInput { down(if (direction == TO_OLDER) centerLeft else centerRight) }
        move(changesAt)
        change()
        waitForIdle()
        move(0.9f - changesAt)
        onRoot().performTouchInput {
            // Then only the way counts, not the speed
            advanceEventTime(200)
            up()
        }
    }

    /** It is on the screen, the title is its, and the presenter knows its index. */
    private fun AndroidComposeUiTest<ComponentActivity>.assertIsOn(picture: String, index: Int, message: String = "") {
        letPagesBeSeen()
        assertWithMessage(message).that(loaded().last()).isEqualTo(picture)
        onNodeWithContentDescription(checkNotNull(activity).getString(CommonStrings.a11y_sent_by_sender_at_date, picture, A_DATE)).assertExists(message)
        assertWithMessage(message).that(navigatedTo().last()).isEqualTo(index)
    }

    /** A picture loads once it was on the screen for 200 ms. */
    private fun AndroidComposeUiTest<ComponentActivity>.letPagesBeSeen() = repeat(3) {
        waitForIdle()
        mainClock.advanceTimeBy(300)
    }

    /** The pictures that came on the screen, as only those are loaded. */
    private fun loaded() = events.filterIsInstance<MediaViewerEvent.LoadMedia>().map { it.data.mediaSource.safeUrl }.distinct()

    private fun navigatedTo() = events.filterIsInstance<MediaViewerEvent.OnNavigateTo>().map { it.index }

    private fun asked() = events.filterIsInstance<MediaViewerEvent.LoadMore>().map { it.isOnScreen }

    private fun aState(pages: String, firstKey: Long = 0): MediaViewerState {
        val names = pages.split(" ").filter { it.isNotEmpty() }
        return aMediaViewerState(
            listData = names.mapIndexedNotNull { i, name -> aPage(name.trim('[', ']'), key = firstKey + i) },
            currentIndex = names.indexOfFirst { it.startsWith("[") }.coerceAtLeast(0),
            eventSink = { events += it },
        ).copy(initiallySelectedEventId = EventId("\$A"))
    }

    private fun aPage(name: String, key: Long): MediaViewerPageData? = when (name) {
        "h" -> null
        "N" -> MediaViewerPageData.Loading(direction = Timeline.PaginationDirection.FORWARDS, timestamp = 0, pagerKey = key)
        "O" -> MediaViewerPageData.Loading(direction = Timeline.PaginationDirection.BACKWARDS, timestamp = 0, pagerKey = key)
        else -> aMediaViewerPageData(
            mediaSource = MediaSource(name),
            mediaInfo = anImageMediaInfo(senderName = name, dateSent = A_DATE),
        ).copy(eventId = EventId("\$$name"), pagerKey = key)
    }
}
