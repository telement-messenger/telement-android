/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.impl

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import dev.hloth.telement.libraries.mediavisibility.api.MessageMediaChoiceStore
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultMessageMediaChoiceStore(
    sessionId: SessionId,
    preferenceDataStoreFactory: PreferenceDataStoreFactory,
    @SessionCoroutineScope
    private val sessionCoroutineScope: CoroutineScope,
) : MessageMediaChoiceStore {
    private val dataStore = preferenceDataStoreFactory.messageMediaChoices(sessionId)

    // What was chosen since the start counts without the disk, also when it can't be written
    private val newChoices = MutableStateFlow(persistentMapOf<EventId, Boolean>())

    override val choices: StateFlow<ImmutableMap<EventId, Boolean>?> = combine(savedChoices(), newChoices) { saved, new -> (saved + new).toImmutableMap() }
        .stateIn(sessionCoroutineScope, SharingStarted.Eagerly, null)

    override fun set(eventId: EventId, isShown: Boolean) {
        newChoices.update { it.putting(eventId, isShown) }
        sessionCoroutineScope.launch {
            runCatchingExceptions {
                // The newest one, as two writes can change places
                dataStore.edit { it[booleanPreferencesKey(eventId.value)] = newChoices.value[eventId] ?: isShown }
            }.onFailure { Timber.w(it, "Failed to save which media show") }
        }
    }

    private fun savedChoices() = dataStore.data
        .catch {
            Timber.w(it, "Failed to read which media show")
            emit(emptyPreferences())
        }
        .map { saved ->
            buildMap {
                for ((key, isShown) in saved.asMap()) {
                    if (isShown is Boolean) put(EventId(key.name), isShown)
                }
            }
        }
}
