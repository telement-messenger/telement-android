/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.impl

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoice
import dev.hloth.telement.libraries.wire.WireKeys
import io.element.android.features.networkmonitor.api.NetworkStatus
import io.element.android.features.networkmonitor.test.FakeNetworkMonitor
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.media.MediaPreviewValue
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID_2
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.sessionstorage.test.observer.FakeSessionObserver
import io.element.android.services.appnavstate.test.FakeAppForegroundStateService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val STABLE = WireKeys.MEDIA_PREVIEW_CONFIG_STABLE
private const val UNSTABLE = WireKeys.MEDIA_PREVIEW_CONFIG_UNSTABLE
private const val OFF = """{"media_previews": "off"}"""

@OptIn(ExperimentalCoroutinesApi::class)
class RoomMediaChoiceStoreTest {
    private val dataStoreFactory = InMemoryPreferenceDataStoreFactory()
    private val appForegroundStateService = FakeAppForegroundStateService()
    private val networkMonitor = FakeNetworkMonitor()
    private val sessionObserver = FakeSessionObserver()
    private val factory = DefaultRoomMediaChoiceStoreFactory(dataStoreFactory, appForegroundStateService, networkMonitor, sessionObserver)

    // The homeserver's account data by room and type, and the types it doesn't answer for
    private val homeserver = mutableMapOf<Pair<RoomId, String>, String>()
    private val unanswered = mutableSetOf<String>()
    private val requests = mutableListOf<Pair<RoomId, String>>()

    // What was written as type to content, and the types that can't be
    private val written = mutableListOf<Pair<String, String>>()
    private val refused = mutableSetOf<String>()

    @Test
    fun `reads both types as one`() = runTest {
        val choices = listOf(
            // The stable type wins as a whole
            Triple(OFF, """{"media_previews": "on"}""", own(MediaPreviewValue.Off)),
            Triple("""{"invite_avatars": "off"}""", OFF, RoomMediaChoice.SameAsAccount),
            Triple("""{"media_previews": "sometimes"}""", OFF, RoomMediaChoice.SameAsAccount),
            // Unless it is empty, which deletes it on newer homeservers
            Triple("{}", OFF, own(MediaPreviewValue.Off)),
            Triple(null, OFF, own(MediaPreviewValue.Off)),
            Triple(null, """{"media_previews": "on"}""", own(MediaPreviewValue.On)),
            Triple(null, """{"media_previews": "private", "invite_avatars": "on"}""", own(MediaPreviewValue.Private)),
            Triple(null, "{}", RoomMediaChoice.SameAsAccount),
            Triple(null, null, RoomMediaChoice.SameAsAccount),
        )
        val store = factory.get(createClient(backgroundScope))
        for ((stable, unstable, choice) in choices) {
            givenHomeserver(stable, unstable)

            assertThat(store.refresh(A_ROOM_ID).isSuccess).isTrue()

            assertWithMessage("$stable and $unstable").that(store.lastKnown(A_ROOM_ID)).isEqualTo(choice)
        }
    }

    @Test
    fun `without an answer for both types, what is known stays`() = runTest {
        val store = factory.get(createClient(backgroundScope))
        for (type in listOf(STABLE, UNSTABLE)) {
            unanswered += type
            assertThat(store.refresh(A_ROOM_ID).isFailure).isTrue()
            assertThat(store.lastKnown(A_ROOM_ID)).isEqualTo(RoomMediaChoice.Unknown)
            unanswered.clear()
        }

        givenHomeserver(null, OFF)
        store.refresh(A_ROOM_ID)
        unanswered += UNSTABLE
        assertThat(store.refresh(A_ROOM_ID).isFailure).isTrue()
        assertThat(store.lastKnown(A_ROOM_ID)).isEqualTo(RoomMediaChoice.Own(MediaPreviewValue.Off))
    }

    @Test
    fun `each room has its own, and knowing it takes no request`() = runTest {
        givenHomeserver(null, OFF)
        val store = factory.get(createClient(backgroundScope))
        store.refresh(A_ROOM_ID)
        requests.clear()

        assertThat(store.lastKnown(A_ROOM_ID)).isEqualTo(RoomMediaChoice.Own(MediaPreviewValue.Off))
        assertThat(store.lastKnown(A_ROOM_ID_2)).isEqualTo(RoomMediaChoice.Unknown)
        assertThat(requests).isEmpty()
    }

    @Test
    fun `observing gives what is known at once and then the homeserver's answer`() = runTest {
        val store = factory.get(createClient(backgroundScope))
        store.refresh(A_ROOM_ID)
        givenHomeserver(null, OFF)

        store.observe(A_ROOM_ID).test {
            assertThat(awaitItem()).isEqualTo(RoomMediaChoice.SameAsAccount)
            assertThat(awaitItem()).isEqualTo(RoomMediaChoice.Own(MediaPreviewValue.Off))
        }
    }

    @Test
    fun `asks again until the choice is known, and then no more`() = runTest {
        unanswered += STABLE
        val store = factory.get(createClient(backgroundScope))
        store.observe(A_ROOM_ID).test {
            assertThat(awaitItem()).isEqualTo(RoomMediaChoice.Unknown)
            advanceTimeBy(4.seconds)
            assertThat(requests).hasSize(2)
            advanceTimeBy(2.seconds)
            assertThat(requests).hasSize(4)
            advanceTimeBy(30.seconds)
            assertThat(requests).hasSize(6)

            unanswered.clear()
            advanceTimeBy(30.seconds)
            assertThat(awaitItem()).isEqualTo(RoomMediaChoice.SameAsAccount)
            requests.clear()
            advanceTimeBy(10.minutes)
            assertThat(requests).isEmpty()
        }
    }

    @Test
    fun `asks again when the network returns and when the app does, but not in the background`() = runTest {
        networkMonitor.connectivity.value = NetworkStatus.Disconnected
        val store = factory.get(createClient(backgroundScope))
        store.refresh(A_ROOM_ID)
        store.observe(A_ROOM_ID).test {
            assertThat(awaitItem()).isEqualTo(RoomMediaChoice.SameAsAccount)
            advanceTimeBy(10.seconds)
            requests.clear()

            networkMonitor.connectivity.value = NetworkStatus.Connected
            advanceTimeBy(10.seconds)
            assertThat(requests).hasSize(2)

            appForegroundStateService.givenIsInForeground(false)
            advanceTimeBy(10.minutes)
            assertThat(requests).hasSize(2)

            givenHomeserver(null, OFF)
            appForegroundStateService.givenIsInForeground(true)
            assertThat(awaitItem()).isEqualTo(RoomMediaChoice.Own(MediaPreviewValue.Off))
        }
    }

    @Test
    fun `writes the unstable type, and the stable one where it exists, even empty`() = runTest {
        val store = factory.get(createClient(backgroundScope))
        val contents = mapOf(
            MediaPreviewValue.On to """{"media_previews":"on"}""",
            MediaPreviewValue.Off to """{"media_previews":"off"}""",
            null to "{}",
        )
        for ((value, content) in contents) {
            givenHomeserver(null, """{"media_previews": "private", "invite_avatars": "off"}""")
            assertThat(store.set(A_ROOM_ID, value).isSuccess).isTrue()
            assertThat(written).containsExactly(UNSTABLE to content)
            assertThat(store.lastKnown(A_ROOM_ID)).isEqualTo(value?.let { own(it) } ?: RoomMediaChoice.SameAsAccount)
            written.clear()

            givenHomeserver("{}", OFF)
            assertThat(store.set(A_ROOM_ID, value).isSuccess).isTrue()
            assertThat(written).containsExactly(UNSTABLE to content, STABLE to content).inOrder()
            written.clear()
        }
    }

    @Test
    fun `a failed write keeps what the homeserver has`() = runTest {
        givenHomeserver("""{"media_previews": "on"}""", null)
        val store = factory.get(createClient(backgroundScope))
        store.refresh(A_ROOM_ID)

        // Only the unstable one gets written, which the stable one outweighs
        refused += STABLE
        assertThat(store.set(A_ROOM_ID, MediaPreviewValue.Off).isFailure).isTrue()
        advanceTimeBy(1.seconds)
        assertThat(store.lastKnown(A_ROOM_ID)).isEqualTo(own(MediaPreviewValue.On))

        // Nothing at all is written while the stable one's existence isn't known
        written.clear()
        unanswered += STABLE
        assertThat(store.set(A_ROOM_ID, MediaPreviewValue.Off).isFailure).isTrue()
        assertThat(written).isEmpty()
        assertThat(store.lastKnown(A_ROOM_ID)).isEqualTo(own(MediaPreviewValue.On))
    }

    @Test
    fun `a choice counts while it is being written, and no longer when that fails`() = runTest {
        val store = factory.get(createClient(backgroundScope))
        store.refresh(A_ROOM_ID)
        refused += UNSTABLE

        store.observe(A_ROOM_ID).test {
            assertThat(awaitItem()).isEqualTo(RoomMediaChoice.SameAsAccount)
            val write = async { store.set(A_ROOM_ID, MediaPreviewValue.Off) }
            assertThat(awaitItem()).isEqualTo(own(MediaPreviewValue.Off))
            assertThat(store.lastKnown(A_ROOM_ID)).isEqualTo(own(MediaPreviewValue.Off))
            assertThat(write.isActive).isTrue()

            assertThat(awaitItem()).isEqualTo(RoomMediaChoice.SameAsAccount)
            assertThat(write.await().isFailure).isTrue()
        }
    }

    @Test
    fun `of two quick choices the last counts, also when the first is written`() = runTest {
        val store = factory.get(createClient(backgroundScope))
        store.refresh(A_ROOM_ID)
        store.observe(A_ROOM_ID).test {
            assertThat(awaitItem()).isEqualTo(RoomMediaChoice.SameAsAccount)
            val writes = listOf(MediaPreviewValue.Off, MediaPreviewValue.On).map { async { store.set(A_ROOM_ID, it) } }
            assertThat(writes.all { it.await().isSuccess }).isTrue()
            assertThat(expectMostRecentItem()).isEqualTo(own(MediaPreviewValue.On))
            advanceTimeBy(1.seconds)
            expectNoEvents()
        }
        assertThat(written.last().second).isEqualTo("""{"media_previews":"on"}""")
    }

    @Test
    fun `a choice that the end of the app cut short counts after the restart, and is written then`() = runTest {
        cutShort(MediaPreviewValue.Off)
        val store = factory.get(createClient(backgroundScope))
        assertThat(store.lastKnown(A_ROOM_ID)).isEqualTo(own(MediaPreviewValue.Off))

        // Not while the homeserver doesn't answer
        unanswered += STABLE
        assertThat(store.refresh(A_ROOM_ID).isFailure).isTrue()
        assertThat(written).isEmpty()
        assertThat(store.lastKnown(A_ROOM_ID)).isEqualTo(own(MediaPreviewValue.Off))

        unanswered.clear()
        assertThat(store.refresh(A_ROOM_ID).isSuccess).isTrue()
        assertThat(written).containsExactly(UNSTABLE to """{"media_previews":"off"}""")

        // It is done with
        givenHomeserver(null, """{"media_previews":"on"}""")
        store.refresh(A_ROOM_ID)
        assertThat(store.lastKnown(A_ROOM_ID)).isEqualTo(own(MediaPreviewValue.On))
        assertThat(written).hasSize(1)
    }

    @Test
    fun `a choice that was cut short gives way to a newer one of another device`() = runTest {
        factory.get(createClient(backgroundScope)).refresh(A_ROOM_ID)
        cutShort(MediaPreviewValue.On)
        givenHomeserver(null, OFF)
        val store = factory.get(createClient(backgroundScope))
        assertThat(store.lastKnown(A_ROOM_ID)).isEqualTo(own(MediaPreviewValue.On))

        assertThat(store.refresh(A_ROOM_ID).isSuccess).isTrue()

        assertThat(store.lastKnown(A_ROOM_ID)).isEqualTo(own(MediaPreviewValue.Off))
        assertThat(written).isEmpty()
    }

    @Test
    fun `a refused choice isn't tried again after a restart`() = runTest {
        refused += UNSTABLE
        assertThat(factory.get(createClient(backgroundScope)).set(A_ROOM_ID, MediaPreviewValue.Off).isFailure).isTrue()

        assertThat(factory.get(createClient(backgroundScope)).lastKnown(A_ROOM_ID)).isNotEqualTo(own(MediaPreviewValue.Off))
    }

    /** The app ends while a choice is being written. */
    private suspend fun TestScope.cutShort(value: MediaPreviewValue) {
        val sessionScope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val write = async { factory.get(createClient(sessionScope)).set(A_ROOM_ID, value) }
        advanceTimeBy(50.milliseconds)
        sessionScope.cancel()
        assertThat(write.await().isFailure).isTrue()
    }

    @Test
    fun `an answer from before a write doesn't undo it`() = runTest {
        val store = factory.get(createClient(backgroundScope))
        store.refresh(A_ROOM_ID)
        val write = async { store.set(A_ROOM_ID, MediaPreviewValue.Off) }
        advanceTimeBy(150.milliseconds)
        val refresh = async { store.refresh(A_ROOM_ID) }

        store.observe(A_ROOM_ID).test {
            assertThat(awaitItem()).isEqualTo(own(MediaPreviewValue.Off))
            assertThat(write.await().isSuccess).isTrue()
            assertThat(refresh.await().isSuccess).isTrue()
            advanceTimeBy(10.seconds)
            expectNoEvents()
        }
    }

    @Test
    fun `a write goes on when its screen closes, and the last of two counts`() = runTest {
        val store = factory.get(createClient(backgroundScope))
        val screen = launch {
            launch { store.set(A_ROOM_ID, MediaPreviewValue.Off) }
            launch { store.set(A_ROOM_ID, MediaPreviewValue.On) }
        }
        runCurrent()
        screen.cancel()

        advanceTimeBy(1.seconds)

        assertThat(written.map { it.second }).containsExactly("""{"media_previews":"off"}""", """{"media_previews":"on"}""").inOrder()
        assertThat(store.lastKnown(A_ROOM_ID)).isEqualTo(own(MediaPreviewValue.On))
    }

    @Test
    fun `those who ask at the same time share the requests`() = runTest {
        val client = createClient(backgroundScope)
        val refreshes = List(2) { async { factory.get(client).refresh(A_ROOM_ID) } }

        assertThat(refreshes.all { it.await().isSuccess }).isTrue()
        assertThat(requests).hasSize(2)
    }

    @Test
    fun `who asks lives on when the session ends`() = runTest {
        val sessionScope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val refresh = async { factory.get(createClient(sessionScope)).refresh(A_ROOM_ID) }
        runCurrent()

        sessionScope.cancel()

        assertThat(refresh.await().isFailure).isTrue()
    }

    @Test
    fun `a session has one store, until it goes on with another client`() = runTest {
        givenHomeserver(null, OFF)
        val client = createClient(backgroundScope)
        val store = factory.get(client)
        assertThat(factory.get(client)).isSameInstanceAs(store)
        store.refresh(A_ROOM_ID)

        val otherStore = factory.get(createClient(backgroundScope))

        assertThat(otherStore).isNotSameInstanceAs(store)
        assertThat(otherStore.lastKnown(A_ROOM_ID)).isEqualTo(RoomMediaChoice.Own(MediaPreviewValue.Off))
    }

    @Test
    fun `signing out forgets the account's choices alone`() = runTest {
        givenHomeserver(null, OFF)
        for (sessionId in listOf(A_SESSION_ID, A_SESSION_ID_2)) {
            factory.get(createClient(backgroundScope, sessionId)).refresh(A_ROOM_ID)
        }

        sessionObserver.onSessionDeleted(A_SESSION_ID.value, wasLastSession = false)

        assertThat(factory.get(createClient(backgroundScope)).lastKnown(A_ROOM_ID)).isEqualTo(RoomMediaChoice.Unknown)
        assertThat(factory.get(createClient(backgroundScope, A_SESSION_ID_2)).lastKnown(A_ROOM_ID)).isEqualTo(RoomMediaChoice.Own(MediaPreviewValue.Off))
    }

    private fun own(value: MediaPreviewValue) = RoomMediaChoice.Own(value)

    private fun givenHomeserver(stable: String?, unstable: String?) {
        homeserver.clear()
        stable?.let { homeserver[A_ROOM_ID to STABLE] = it }
        unstable?.let { homeserver[A_ROOM_ID to UNSTABLE] = it }
    }

    private fun createClient(sessionCoroutineScope: CoroutineScope, sessionId: SessionId = A_SESSION_ID): MatrixClient = FakeMatrixClient(
        sessionId = sessionId,
        sessionCoroutineScope = sessionCoroutineScope,
        fetchRoomAccountDataLambda = { roomId, type ->
            requests += roomId to type
            val content = homeserver[roomId to type]
            delay(100.milliseconds)
            if (type in unanswered) Result.failure(IllegalStateException("Offline")) else Result.success(content)
        },
        setRoomAccountDataLambda = { roomId, type, content ->
            delay(100.milliseconds)
            if (type in refused) {
                Result.failure(IllegalStateException("Refused"))
            } else {
                written += type to content
                homeserver[roomId to type] = content
                Result.success(Unit)
            }
        },
    )
}
