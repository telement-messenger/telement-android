/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.stickers.impl

import dev.hloth.telement.libraries.wire.WireKeys
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.telement.room.RawStateEvent
import io.element.android.services.appnavstate.api.AppForegroundStateService
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/**
 * The packs' state events under MSC2545's name, the only one that Cinny, FluffyChat and Nheko write (TL-DAT-001). The Rust SDK doesn't
 * sync them, so Telement asks for them while somebody listens and the app is in the foreground.
 *
 * An answer has every such pack in full, easily a megabyte. So all listeners share one loop, which asks for a room again only after a
 * while, or once the app was in the background.
 */
@SingleIn(SessionScope::class)
@Inject
class UnstablePacks(
    private val matrixClient: MatrixClient,
    private val appForegroundStateService: AppForegroundStateService,
    private val clock: SystemClock,
    @SessionCoroutineScope sessionCoroutineScope: CoroutineScope,
) {
    /** The last answers, so that the packs stay without a connection and show at once the next time. */
    private val lastEvents = MutableStateFlow(emptyMap<RoomId, List<RawStateEvent>>())

    /** The rooms of each one who listens. */
    private val listeners = MutableStateFlow(emptyList<Set<RoomId>>())

    /** When each room was asked for last, in milliseconds. Only the loop uses it. */
    private val requestTimes = mutableMapOf<RoomId, Long>()

    init {
        sessionCoroutineScope.launch { keepFetching() }
    }

    /** The events by room, at once as they were last. A room without an answer yet is missing. */
    fun observe(roomIds: Set<RoomId>): Flow<Map<RoomId, List<RawStateEvent>>> {
        if (roomIds.isEmpty()) return flowOf(emptyMap())
        return lastEvents
            .map { events -> events.filterKeys(roomIds::contains) }
            .distinctUntilChanged()
            .onStart { listeners.update { it.plusElement(roomIds) } }
            .onCompletion { listeners.update { roomGroups -> roomGroups.minusElement(roomIds) } }
    }

    @OptIn(FlowPreview::class)
    private suspend fun keepFetching() {
        // The listeners of one screen come and go one after another
        val roomGroups = listeners.debounce(SETTLE_TIME).map { it.toSet() }.distinctUntilChanged()
        combine(roomGroups, appForegroundStateService.isInForeground, ::Pair).collectLatest { (groups, isInForeground) ->
            if (!isInForeground) requestTimes.clear()
            while (isInForeground && groups.isNotEmpty()) {
                // Each listener's rooms on their own, so that a chat whose answer fails doesn't take the user's packs with it
                groups.forEach { fetchIfDue(it) }
                delay(CHECK_INTERVAL)
            }
        }
    }

    private suspend fun fetchIfDue(roomIds: Set<RoomId>) {
        val now = clock.epochMillis()
        val dueRoomIds = roomIds.filter { roomId ->
            // The clock may have been set back
            requestTimes[roomId]?.let { now - it !in 0 until FETCH_INTERVAL.inWholeMilliseconds } ?: true
        }.toSet()
        if (dueRoomIds.isEmpty()) return
        matrixClient.fetchRoomStateEvents(WireKeys.IMAGE_PACK_UNSTABLE, dueRoomIds)
            .onSuccess { events -> lastEvents.update { it + events } }
            .onFailure { Timber.w(it, "Failed to fetch the packs of ${dueRoomIds.size} rooms under their unstable name") }
        // After a failure too, as an answer that is too large or too slow would fail again
        requestTimes += dueRoomIds.associateWith { now }
    }

    private companion object {
        val SETTLE_TIME = 200.milliseconds
        val CHECK_INTERVAL = 1.minutes
        val FETCH_INTERVAL = 10.minutes
    }
}
