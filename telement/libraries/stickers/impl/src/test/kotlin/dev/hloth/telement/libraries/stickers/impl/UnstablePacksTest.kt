/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.stickers.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.telement.room.RawStateEvent
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID_3
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.services.appnavstate.test.FakeAppForegroundStateService
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class UnstablePacksTest {
    private val aPackEvent = RawStateEvent(stateKey = "cats", contentJson = "{}", timestamp = 1_000)
    private val aNewerPackEvent = aPackEvent.copy(timestamp = 2_000)
    private val requests = mutableListOf<Set<RoomId>>()
    private var answer = Result.success(aPackEvent)
    private val appForegroundStateService = FakeAppForegroundStateService()

    @Test
    fun `asks once for the rooms of all listeners, and for a new one's rooms only when they are new`() = runTest {
        val unstablePacks = createUnstablePacks()
        listen(unstablePacks, setOf(A_ROOM_ID))
        listen(unstablePacks, setOf(A_ROOM_ID, A_ROOM_ID_2))
        advanceTimeBy(5.seconds)
        assertThat(requests).containsExactly(setOf(A_ROOM_ID), setOf(A_ROOM_ID_2)).inOrder()

        requests.clear()
        listen(unstablePacks, setOf(A_ROOM_ID, A_ROOM_ID_2))
        listen(unstablePacks, setOf(A_ROOM_ID_2, A_ROOM_ID_3))
        advanceTimeBy(5.seconds)
        assertThat(requests).containsExactly(setOf(A_ROOM_ID_3))
    }

    @Test
    fun `asks again after ten minutes, and tells only what is new`() = runTest {
        val events = listen(createUnstablePacks(), setOf(A_ROOM_ID))
        advanceTimeBy(9.minutes)
        assertThat(requests).hasSize(1)
        advanceTimeBy(3.minutes)
        assertThat(requests).hasSize(2)
        assertThat(events).containsExactly(emptyMap<RoomId, List<RawStateEvent>>(), mapOf(A_ROOM_ID to listOf(aPackEvent))).inOrder()

        answer = Result.success(aNewerPackEvent)
        advanceTimeBy(11.minutes)
        assertThat(events.last()).isEqualTo(mapOf(A_ROOM_ID to listOf(aNewerPackEvent)))
    }

    @Test
    fun `keeps the last answer when a request fails, for the next listener too, and doesn't ask at once again`() = runTest {
        val unstablePacks = createUnstablePacks()
        val events = listen(unstablePacks, setOf(A_ROOM_ID))
        advanceTimeBy(5.seconds)
        answer = Result.failure(IllegalStateException("Too large"))
        advanceTimeBy(15.minutes)
        assertThat(requests).hasSize(2)
        assertThat(events.last()).isEqualTo(mapOf(A_ROOM_ID to listOf(aPackEvent)))

        assertThat(listen(unstablePacks, setOf(A_ROOM_ID))).containsExactly(mapOf(A_ROOM_ID to listOf(aPackEvent)))
        assertThat(listen(unstablePacks, setOf(A_ROOM_ID_2))).containsExactly(emptyMap<RoomId, List<RawStateEvent>>())
    }

    @Test
    fun `asks only in the foreground, and at once when the app is back`() = runTest {
        appForegroundStateService.givenIsInForeground(false)
        listen(createUnstablePacks(), setOf(A_ROOM_ID))
        advanceTimeBy(30.minutes)
        assertThat(requests).isEmpty()

        repeat(2) { count ->
            appForegroundStateService.givenIsInForeground(true)
            advanceTimeBy(5.seconds)
            assertThat(requests).hasSize(count + 1)
            appForegroundStateService.givenIsInForeground(false)
            advanceTimeBy(30.minutes)
            assertThat(requests).hasSize(count + 1)
        }
    }

    @Test
    fun `asks for nothing without rooms or listeners`() = runTest {
        val unstablePacks = createUnstablePacks()
        assertThat(listen(unstablePacks, emptySet())).containsExactly(emptyMap<RoomId, List<RawStateEvent>>())
        val listener = launch { unstablePacks.observe(setOf(A_ROOM_ID)).collect() }
        runCurrent()
        listener.cancel()
        advanceTimeBy(30.minutes)

        assertThat(requests).isEmpty()
    }

    /** What a listener is told, until the end of the test. */
    private fun TestScope.listen(unstablePacks: UnstablePacks, roomIds: Set<RoomId>): List<Map<RoomId, List<RawStateEvent>>> {
        val events = mutableListOf<Map<RoomId, List<RawStateEvent>>>()
        backgroundScope.launch { unstablePacks.observe(roomIds).collect { events += it } }
        runCurrent()
        return events
    }

    private fun TestScope.createUnstablePacks() = UnstablePacks(
        matrixClient = FakeMatrixClient(
            fetchRoomStateEventsLambda = { eventType, roomIds ->
                assertThat(eventType).isEqualTo("im.ponies.room_emotes")
                requests += roomIds
                delay(1.seconds)
                answer.map { event -> roomIds.associateWith { listOf(event) } }
            },
        ),
        appForegroundStateService = appForegroundStateService,
        clock = SystemClock { testScheduler.currentTime },
        sessionCoroutineScope = backgroundScope,
    )
}
