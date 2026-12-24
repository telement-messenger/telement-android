/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.impl

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoice
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoiceStore
import dev.hloth.telement.libraries.wire.MediaPreviewContent
import dev.hloth.telement.libraries.wire.WireKeys
import io.element.android.features.networkmonitor.api.NetworkMonitor
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.media.telement.mediaPreviewValueOf
import io.element.android.libraries.matrix.api.media.telement.wireValue
import io.element.android.services.appnavstate.api.AppForegroundStateService
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

internal class DefaultRoomMediaChoiceStore(
    val client: MatrixClient,
    private val dataStore: DataStore<Preferences>,
    private val appForegroundStateService: AppForegroundStateService,
    private val networkMonitor: NetworkMonitor,
) : RoomMediaChoiceStore {
    private val refreshes = ConcurrentHashMap<RoomId, Deferred<Result<Unit>>>()

    override fun observe(roomId: RoomId): Flow<RoomMediaChoice> = channelFlow {
        launch { refreshWhileObserved(roomId) }
        choice(roomId).collect { send(it) }
    }

    override suspend fun lastKnown(roomId: RoomId): RoomMediaChoice = choice(roomId).first()

    override suspend fun refresh(roomId: RoomId): Result<Unit> = checkNotNull(
        // Once for all who ask at the same time
        refreshes.compute(roomId) { _, running ->
            running?.takeIf { it.isActive } ?: client.sessionCoroutineScope.async { fetch(roomId) }
        }
    ).awaitResult()

    /** The session's scope runs it, and can end before who asks. Then this is a failure, where await would cancel who asks. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun Deferred<Result<Unit>>.awaitResult(): Result<Unit> {
        join()
        return getCompletionExceptionOrNull()?.let { Result.failure(it) } ?: getCompleted()
    }

    private suspend fun refreshWhileObserved(roomId: RoomId) {
        combine(appForegroundStateService.isInForeground, networkMonitor.connectivity) { isInForeground, connectivity -> isInForeground to connectivity }
            .distinctUntilChanged()
            .collectLatest { (isInForeground, _) ->
                if (isInForeground) {
                    refresh(roomId)
                    delay(FIRST_RETRY)
                    while (lastKnown(roomId) == RoomMediaChoice.Unknown) {
                        refresh(roomId)
                        delay(RETRY)
                    }
                }
            }
    }

    private suspend fun fetch(roomId: RoomId): Result<Unit> = coroutineScope {
        val stable = async { client.fetchRoomAccountData(roomId, WireKeys.MEDIA_PREVIEW_CONFIG_STABLE) }
        val unstable = async { client.fetchRoomAccountData(roomId, WireKeys.MEDIA_PREVIEW_CONFIG_UNSTABLE) }
        runCatchingExceptions {
            val content = MediaPreviewContent.of(stable = stable.await().getOrThrow(), unstable = unstable.await().getOrThrow())
            val value = content?.let { mediaPreviewValueOf(MediaPreviewContent.mediaPreviews(it)) }
            dataStore.edit { it[key(roomId)] = value?.wireValue ?: SAME_AS_ACCOUNT }
        }.map { }.onFailure { Timber.w(it, "Failed to ask which media show in $roomId") }
    }

    private fun choice(roomId: RoomId): Flow<RoomMediaChoice> = dataStore.data
        .catch {
            Timber.w(it, "Failed to read which media show")
            emit(emptyPreferences())
        }
        .map { choices ->
            when (val choice = choices[key(roomId)]) {
                null -> RoomMediaChoice.Unknown
                SAME_AS_ACCOUNT -> RoomMediaChoice.SameAsAccount
                else -> mediaPreviewValueOf(choice)?.let { RoomMediaChoice.Own(it) } ?: RoomMediaChoice.Unknown
            }
        }
        .distinctUntilChanged()

    private fun key(roomId: RoomId) = stringPreferencesKey(roomId.value)

    private companion object {
        const val SAME_AS_ACCOUNT = "account"
        val FIRST_RETRY = 5.seconds
        val RETRY = 30.seconds
    }
}
