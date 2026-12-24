/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.impl

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoice
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoiceStore
import dev.hloth.telement.libraries.wire.MediaPreviewContent
import dev.hloth.telement.libraries.wire.WireKeys
import io.element.android.features.networkmonitor.api.NetworkMonitor
import io.element.android.libraries.core.extensions.mapCatchingExceptions
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.media.MediaPreviewValue
import io.element.android.libraries.matrix.api.media.telement.mediaPreviewValueOf
import io.element.android.libraries.matrix.api.media.telement.wireValue
import io.element.android.services.appnavstate.api.AppForegroundStateService
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

internal class DefaultRoomMediaChoiceStore(
    val client: MatrixClient,
    private val dataStore: DataStore<Preferences>,
    private val appForegroundStateService: AppForegroundStateService,
    private val networkMonitor: NetworkMonitor,
) : RoomMediaChoiceStore {
    private val refreshes = ConcurrentHashMap<RoomId, Deferred<Result<Unit>>>()
    private val writing = Mutex()

    // What was chosen here and is still being written
    private val pendingChoices = MutableStateFlow(persistentMapOf<RoomId, PendingChoice>())
    private val lastNumber = AtomicInteger()

    // How many writes began or ended, by which a refresh knows that its answer is older than one
    private val writes = AtomicInteger()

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

    override suspend fun set(roomId: RoomId, value: MediaPreviewValue?): Result<Unit> {
        val pendingChoice = PendingChoice(lastNumber.incrementAndGet(), value?.let { RoomMediaChoice.Own(it) } ?: RoomMediaChoice.SameAsAccount)
        pendingChoices.update { it.putting(roomId, pendingChoice) }
        return client.sessionCoroutineScope.async {
            // On the disk too, in case the app ends before the homeserver has it
            runCatchingExceptions { dataStore.edit { it.startWrite(roomId, value) } }
            val result = writing.withLock { write(roomId, value) }
            // Unless another one was made meanwhile
            runCatchingExceptions { dataStore.edit { if (pendingChoices.value[roomId] == pendingChoice) it.endWrite(roomId) } }
            pendingChoices.update { if (it[roomId] == pendingChoice) it.removing(roomId) else it }
            // Some of it may have been written, or all of it without an answer
            result.onFailure { client.sessionCoroutineScope.launch { refresh(roomId) } }
        }.awaitResult()
    }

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
                    while (choiceOf(saved().first()[key(roomId)]) == RoomMediaChoice.Unknown) {
                        refresh(roomId)
                        delay(RETRY)
                    }
                }
            }
    }

    private suspend fun fetch(roomId: RoomId): Result<Unit> = runCatchingExceptions {
        do {
            val writesBefore = writes.get()
            val value = fetchValue(roomId)
            var isDone = resumeWrite(roomId, newest = value)
            if (!isDone) {
                dataStore.edit {
                    // An answer from before a write would undo it
                    isDone = writes.get() == writesBefore
                    if (isDone) it[key(roomId)] = value.toSaved()
                }
            }
        } while (!isDone)
    }.onFailure { Timber.w(it, "Failed to ask which media show in $roomId") }

    /**
     * Goes on with a write that the end of the app cut short, unless another device made a choice since. Without what it replaced there is nothing
     * to tell that by, and the choice made here counts. Whether it did.
     */
    private suspend fun resumeWrite(roomId: RoomId, newest: MediaPreviewValue?): Boolean {
        if (unfinishedWrite(roomId) == null) return false
        return writing.withLock {
            val choice = unfinishedWrite(roomId) ?: return false
            val replaced = dataStore.data.first()[replacedKey(roomId)]
            val goesOn = replaced == null || replaced == newest.toSaved()
            if (goesOn) write(roomId, (choice as? RoomMediaChoice.Own)?.value).getOrThrow()
            dataStore.edit { if (roomId !in pendingChoices.value) it.endWrite(roomId) }
            goesOn
        }
    }

    private suspend fun unfinishedWrite(roomId: RoomId): RoomMediaChoice? {
        return dataStore.data.first()[pendingKey(roomId)]?.takeIf { roomId !in pendingChoices.value }?.let { choiceOf(it) }
    }

    private suspend fun fetchValue(roomId: RoomId): MediaPreviewValue? = coroutineScope {
        val stable = async { client.fetchRoomAccountData(roomId, WireKeys.MEDIA_PREVIEW_CONFIG_STABLE) }
        val unstable = async { client.fetchRoomAccountData(roomId, WireKeys.MEDIA_PREVIEW_CONFIG_UNSTABLE) }
        MediaPreviewContent.of(stable = stable.await().getOrThrow(), unstable = unstable.await().getOrThrow())
            ?.let { mediaPreviewValueOf(MediaPreviewContent.mediaPreviews(it)) }
    }

    private suspend fun write(roomId: RoomId, value: MediaPreviewValue?): Result<Unit> {
        // Account data can't be deleted, but an empty one counts as none
        val empty = JsonObject(emptyMap())
        val content = (value?.let { MediaPreviewContent.withMediaPreviews(empty, it.wireValue) } ?: empty).toString()
        writes.incrementAndGet()
        val written = runCatchingExceptions {
            // Element Web reads only the unstable type, and the stable one counts wherever it exists
            val stable = client.fetchRoomAccountData(roomId, WireKeys.MEDIA_PREVIEW_CONFIG_STABLE).getOrThrow()
            client.setRoomAccountData(roomId, WireKeys.MEDIA_PREVIEW_CONFIG_UNSTABLE, content).getOrThrow()
            if (stable != null) {
                client.setRoomAccountData(roomId, WireKeys.MEDIA_PREVIEW_CONFIG_STABLE, content).getOrThrow()
            }
        }
        writes.incrementAndGet()
        return written
            .mapCatchingExceptions {
                dataStore.edit { saved ->
                    saved[key(roomId)] = value.toSaved()
                    // For another choice that waits for this write, this is what it replaces
                    if (pendingKey(roomId) in saved) saved[replacedKey(roomId)] = value.toSaved()
                }
            }
            .map { }
            .onFailure { Timber.w(it, "Failed to set which media show in $roomId") }
    }

    private fun MutablePreferences.startWrite(roomId: RoomId, value: MediaPreviewValue?) {
        this[pendingKey(roomId)] = value.toSaved()
        val replaced = this[key(roomId)]
        if (replaced == null) remove(replacedKey(roomId)) else this[replacedKey(roomId)] = replaced
    }

    private fun MutablePreferences.endWrite(roomId: RoomId) {
        remove(pendingKey(roomId))
        remove(replacedKey(roomId))
    }

    private fun choice(roomId: RoomId): Flow<RoomMediaChoice> = combine(saved(), pendingChoices) { saved, pending ->
        pending[roomId]?.choice ?: choiceOf(saved[pendingKey(roomId)] ?: saved[key(roomId)])
    }.distinctUntilChanged()

    private fun saved(): Flow<Preferences> = dataStore.data.catch {
        Timber.w(it, "Failed to read which media show")
        emit(emptyPreferences())
    }

    private fun choiceOf(saved: String?): RoomMediaChoice = when (saved) {
        null -> RoomMediaChoice.Unknown
        SAME_AS_ACCOUNT -> RoomMediaChoice.SameAsAccount
        else -> mediaPreviewValueOf(saved)?.let { RoomMediaChoice.Own(it) } ?: RoomMediaChoice.Unknown
    }

    private fun MediaPreviewValue?.toSaved() = this?.wireValue ?: SAME_AS_ACCOUNT

    private fun key(roomId: RoomId) = stringPreferencesKey(roomId.value)

    // A choice that is being written, and what it replaces. Room IDs start with "!", so these can't be one.
    private fun pendingKey(roomId: RoomId) = stringPreferencesKey("pending ${roomId.value}")
    private fun replacedKey(roomId: RoomId) = stringPreferencesKey("replaced ${roomId.value}")

    /** With a number, as the same choice can be made twice. */
    private data class PendingChoice(val number: Int, val choice: RoomMediaChoice)

    private companion object {
        const val SAME_AS_ACCOUNT = "account"
        val FIRST_RETRY = 5.seconds
        val RETRY = 30.seconds
    }
}
