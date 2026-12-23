/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.threads

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.element.android.features.messages.impl.threads.list.aThreadListItem
import io.element.android.features.messages.impl.threads.list.aThreadListItemEvent
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.room.threads.ThreadListItem
import io.element.android.libraries.matrix.api.telement.room.OwnReadReceipt
import io.element.android.libraries.matrix.api.timeline.item.event.EventContent
import io.element.android.libraries.matrix.api.timeline.item.event.RedactedContent
import io.element.android.libraries.matrix.api.timeline.item.event.UnableToDecryptContent
import io.element.android.libraries.matrix.api.timeline.item.event.UnknownContent
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID_2
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.threads.FakeThreadsListService
import io.element.android.libraries.sessionstorage.test.InMemorySessionStore
import io.element.android.libraries.sessionstorage.test.aSessionData
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.util.Date

@OptIn(ExperimentalCoroutinesApi::class)
class UnreadThreadsTest {
    @Test
    fun `a receipt marks its thread as read up to the time it was sent`() = runTest {
        val before = OwnReadReceipt(AN_EVENT_ID_2, timestamp = LATEST_TIMESTAMP - 1)
        val same = OwnReadReceipt(AN_EVENT_ID_2, timestamp = LATEST_TIMESTAMP)
        val after = OwnReadReceipt(AN_EVENT_ID_2, timestamp = LATEST_TIMESTAMP + 1)
        val onLatest = OwnReadReceipt(AN_EVENT_ID, timestamp = LATEST_TIMESTAMP - 1)
        val withoutTimestamp = OwnReadReceipt(AN_EVENT_ID_2, timestamp = null)
        assertMarked(true, receipts = Result.success(emptyList()))
        assertMarked(true, receipts = Result.success(listOf(before)))
        assertMarked(false, receipts = Result.success(listOf(same)))
        assertMarked(false, receipts = Result.success(listOf(before, after)))
        assertMarked(false, receipts = Result.success(listOf(onLatest)))
        assertMarked(false, receipts = Result.success(listOf(withoutTimestamp)))
        assertMarked(false, receipts = Result.failure(AN_EXCEPTION))
    }

    @Test
    fun `a thread that ends with the user's own message is read`() = runTest {
        assertMarked(false, thread = aThread(isOwn = true))
    }

    @Test
    fun `a thread without replies is read`() = runTest {
        assertMarked(false, thread = aThreadListItem(threadId = A_THREAD_ID, latestEvent = null))
    }

    @Test
    fun `a thread that ends with something that can't be shown is read`() = runTest {
        val contents = listOf(
            RedactedContent(threadInfo = null),
            UnableToDecryptContent(data = UnableToDecryptContent.Data.Unknown, threadInfo = null),
            UnknownContent,
            null,
        )
        contents.forEach { assertMarked(false, thread = aThread(content = it)) }
    }

    @Test
    fun `a thread whose latest message is older than the sign-in is read, as its receipts may be missing`() = runTest {
        assertMarked(true, signedInAt = Date(LATEST_TIMESTAMP - 1))
        assertMarked(false, signedInAt = Date(LATEST_TIMESTAMP))
        assertMarked(false, signedInAt = null)
    }

    @Test
    fun `no thread is marked in a muted chat`() = runTest {
        val room = createRoom(notificationMode = RoomNotificationMode.MUTE)
        createUnreadThreads(room).observe().test {
            assertThat(awaitItem()).isEmpty()
            advanceTimeBy(UnreadThreads.CHECK_INTERVAL * 2)
            expectNoEvents()
            room.givenRoomInfo(aRoomInfo(userDefinedNotificationMode = RoomNotificationMode.ALL_MESSAGES))
            assertThat(awaitItem()).containsExactly(A_THREAD_ID)
            room.givenRoomInfo(aRoomInfo(userDefinedNotificationMode = RoomNotificationMode.MUTE))
            assertThat(awaitItem()).isEmpty()
        }
    }

    @Test
    fun `a thread is marked only when no receipt arrives in a while`() = runTest {
        var receipts = emptyList<OwnReadReceipt>()
        createUnreadThreads(createRoom { Result.success(receipts) }).observe().test {
            assertThat(awaitItem()).isEmpty()
            receipts = listOf(OwnReadReceipt(AN_EVENT_ID, timestamp = LATEST_TIMESTAMP + 1))
            advanceTimeBy(UnreadThreads.CHECK_INTERVAL * 2)
            expectNoEvents()
        }
    }

    @Test
    fun `reading a thread clears its mark and leaves the others`() = runTest {
        val receipts = mutableMapOf<ThreadId?, List<OwnReadReceipt>>()
        val room = createRoom(threads = MutableStateFlow(listOf(aThread(), aThread(threadId = A_THREAD_ID_2)))) { Result.success(receipts[it].orEmpty()) }
        createUnreadThreads(room).observe().test {
            assertThat(awaitItem()).isEmpty()
            assertThat(awaitItem()).containsExactly(A_THREAD_ID, A_THREAD_ID_2)
            receipts[A_THREAD_ID] = listOf(OwnReadReceipt(AN_EVENT_ID, timestamp = LATEST_TIMESTAMP + 1))
            assertThat(awaitItem()).containsExactly(A_THREAD_ID_2)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a message in another thread keeps the marks of the threads that were marked`() = runTest {
        val threads = MutableStateFlow(listOf(aThread()))
        createUnreadThreads(createRoom(threads = threads)).observe().test {
            assertThat(awaitItem()).isEmpty()
            assertThat(awaitItem()).containsExactly(A_THREAD_ID)
            threads.value = listOf(aThread(threadId = A_THREAD_ID_2), aThread())
            assertThat(awaitItem()).containsExactly(A_THREAD_ID, A_THREAD_ID_2)
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun TestScope.assertMarked(
        expected: Boolean,
        thread: ThreadListItem = aThread(),
        receipts: Result<List<OwnReadReceipt>> = Result.success(emptyList()),
        signedInAt: Date? = Date(0),
    ) {
        var marked = emptySet<ThreadId>()
        val room = createRoom(threads = MutableStateFlow(listOf(thread))) { receipts }
        val job = backgroundScope.launch {
            createUnreadThreads(room, signedInAt).observe().collect { marked = it }
        }
        advanceTimeBy(UnreadThreads.CHECK_INTERVAL)
        runCurrent()
        job.cancel()
        assertWithMessage("$thread with $receipts, signed in at $signedInAt")
            .that(marked)
            .isEqualTo(if (expected) setOf(A_THREAD_ID) else emptySet<ThreadId>())
    }

    private fun createUnreadThreads(
        room: FakeJoinedRoom,
        signedInAt: Date? = Date(0),
    ) = UnreadThreads(
        room = room,
        sessionStore = InMemorySessionStore(listOf(aSessionData(sessionId = A_SESSION_ID.value).copy(loginTimestamp = signedInAt))),
    )

    private fun createRoom(
        threads: MutableStateFlow<List<ThreadListItem>> = MutableStateFlow(listOf(aThread())),
        notificationMode: RoomNotificationMode? = null,
        receipts: (ThreadId?) -> Result<List<OwnReadReceipt>> = { Result.success(emptyList()) },
    ) = FakeJoinedRoom(
        baseRoom = FakeBaseRoom(
            initialRoomInfo = aRoomInfo(userDefinedNotificationMode = notificationMode),
            getOwnReadReceiptsResult = receipts,
        ),
        threadsListService = FakeThreadsListService(items = threads),
    )

    private fun aThread(
        threadId: ThreadId = A_THREAD_ID,
        isOwn: Boolean = false,
        content: EventContent? = aThreadListItemEvent().content,
    ) = aThreadListItem(
        threadId = threadId,
        latestEvent = aThreadListItemEvent(isOwn = isOwn, timestamp = LATEST_TIMESTAMP).copy(eventId = latestEventIdOf(threadId), content = content),
    )

    private fun latestEventIdOf(threadId: ThreadId): EventId = if (threadId == A_THREAD_ID) AN_EVENT_ID else EventId("\$latestOfAnotherThread")
}

private const val LATEST_TIMESTAMP = 1_000L
