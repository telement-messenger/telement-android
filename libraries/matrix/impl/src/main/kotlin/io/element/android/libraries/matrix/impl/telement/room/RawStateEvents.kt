/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.room

import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.telement.room.RawStateEvent
import io.element.android.libraries.matrix.impl.util.mxCallbackFlow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import org.matrix.rustcomponents.sdk.Room
import org.matrix.rustcomponents.sdk.RoomStateEvent
import org.matrix.rustcomponents.sdk.RoomStateEventsListener
import timber.log.Timber
import uniffi.ruma_events.StateEventType

/** The room's current state events of a type, then again whenever one changes. A redaction is no change to the SDK. */
internal fun Room.rawStateEvents(type: StateEventType): Flow<List<RawStateEvent>> = flow {
    // The subscription starts with them too, but it stays silent when they can't be read
    val events = runCatchingExceptions { stateEvents(type) }
        .onFailure { Timber.w(it, "Failed to read the state events of ${id()}") }
        .getOrDefault(emptyList())
    emit(events.map { it.toRawStateEvent() })
    emitAll(stateEventUpdates(type))
}.distinctUntilChanged()

private fun Room.stateEventUpdates(type: StateEventType): Flow<List<RawStateEvent>> = mxCallbackFlow {
    subscribeToStateEvents(
        type,
        object : RoomStateEventsListener {
            override fun onUpdate(events: List<RoomStateEvent>) {
                trySend(events.map { it.toRawStateEvent() })
            }
        },
    )
}.buffer(Channel.CONFLATED)

private fun RoomStateEvent.toRawStateEvent() = RawStateEvent(
    stateKey = stateKey,
    contentJson = contentJson,
    timestamp = timestamp?.toLong(),
)
