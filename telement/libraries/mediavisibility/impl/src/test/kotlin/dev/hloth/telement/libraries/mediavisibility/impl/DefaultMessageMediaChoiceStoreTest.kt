/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.features.networkmonitor.test.FakeNetworkMonitor
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID_2
import io.element.android.libraries.sessionstorage.test.observer.FakeSessionObserver
import io.element.android.services.appnavstate.test.FakeAppForegroundStateService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultMessageMediaChoiceStoreTest {
    private val dataStoreFactory = InMemoryPreferenceDataStoreFactory()

    @Test
    fun `choices aren't known until they are read`() = runTest {
        val store = createStore()
        assertThat(store.choices.value).isNull()
        runCurrent()
        assertThat(store.choices.value).isEmpty()
    }

    @Test
    fun `the last choice for a message counts, also after a restart`() = runTest {
        val store = createStore()
        store.set(AN_EVENT_ID, true)
        store.set(AN_EVENT_ID, false)
        store.set(AN_EVENT_ID_2, true)
        runCurrent()
        assertThat(store.choices.value).containsExactly(AN_EVENT_ID, false, AN_EVENT_ID_2, true)

        val restarted = createStore()
        runCurrent()
        assertThat(restarted.choices.value).containsExactly(AN_EVENT_ID, false, AN_EVENT_ID_2, true)
    }

    @Test
    fun `a choice that can't be saved counts until the restart`() = runTest {
        val store = createStore()
        dataStoreFactory.stores.values.single().writeFailure = IOException("No space left")
        store.set(AN_EVENT_ID, true)
        runCurrent()
        assertThat(store.choices.value).containsExactly(AN_EVENT_ID, true)

        val restarted = createStore()
        runCurrent()
        assertThat(restarted.choices.value).isEmpty()
    }

    @Test
    fun `signing out forgets the account's choices alone`() = runTest {
        val sessionObserver = FakeSessionObserver()
        DefaultRoomMediaChoiceStoreFactory(dataStoreFactory, FakeAppForegroundStateService(), FakeNetworkMonitor(), sessionObserver)
        for (sessionId in listOf(A_SESSION_ID, A_SESSION_ID_2)) {
            createStore(sessionId).set(AN_EVENT_ID, false)
        }
        runCurrent()

        sessionObserver.onSessionDeleted(A_SESSION_ID.value, wasLastSession = false)

        val stores = listOf(createStore(A_SESSION_ID), createStore(A_SESSION_ID_2))
        runCurrent()
        assertThat(stores[0].choices.value).isEmpty()
        assertThat(stores[1].choices.value).containsExactly(AN_EVENT_ID, false)
    }

    private fun TestScope.createStore(sessionId: SessionId = A_SESSION_ID) = DefaultMessageMediaChoiceStore(sessionId, dataStoreFactory, backgroundScope)
}
