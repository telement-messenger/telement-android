/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.impl

import androidx.datastore.preferences.core.edit
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoiceStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.features.networkmonitor.api.NetworkMonitor
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import io.element.android.libraries.sessionstorage.api.observer.SessionListener
import io.element.android.libraries.sessionstorage.api.observer.SessionObserver
import io.element.android.services.appnavstate.api.AppForegroundStateService
import java.util.concurrent.ConcurrentHashMap

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultRoomMediaChoiceStoreFactory(
    private val preferenceDataStoreFactory: PreferenceDataStoreFactory,
    private val appForegroundStateService: AppForegroundStateService,
    private val networkMonitor: NetworkMonitor,
    sessionObserver: SessionObserver,
) : RoomMediaChoiceStore.Factory {
    private val stores = ConcurrentHashMap<SessionId, DefaultRoomMediaChoiceStore>()

    init {
        sessionObserver.addListener(object : SessionListener {
            override suspend fun onSessionDeleted(userId: String, wasLastSession: Boolean) {
                val sessionId = SessionId(userId)
                stores.remove(sessionId)
                preferenceDataStoreFactory.roomMediaChoices(sessionId).edit { it.clear() }
                preferenceDataStoreFactory.messageMediaChoices(sessionId).edit { it.clear() }
            }
        })
    }

    override fun get(client: MatrixClient): RoomMediaChoiceStore = checkNotNull(
        stores.compute(client.sessionId) { sessionId, store ->
            // Clearing the cache ends the client and its scope, and the session goes on with another one
            store?.takeIf { it.client === client }
                ?: DefaultRoomMediaChoiceStore(client, preferenceDataStoreFactory.roomMediaChoices(sessionId), appForegroundStateService, networkMonitor)
        }
    )
}
