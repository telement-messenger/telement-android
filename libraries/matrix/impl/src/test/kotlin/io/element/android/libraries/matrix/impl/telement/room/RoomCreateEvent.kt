/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.room

import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_USER_ID
import org.matrix.rustcomponents.sdk.RoomStateEvent
import uniffi.ruma_events.StateEventType

internal fun aRustRoomCreateEvent(
    roomType: String? = null,
    contentJson: String = if (roomType == null) """{"room_version": "12"}""" else """{"room_version": "12", "type": "$roomType"}""",
    stateKey: String = "",
    eventId: String? = AN_EVENT_ID.value,
    timestamp: ULong? = 0uL,
) = RoomStateEvent(
    eventType = StateEventType.RoomCreate,
    stateKey = stateKey,
    sender = A_USER_ID.value,
    contentJson = contentJson,
    eventId = eventId,
    timestamp = timestamp,
)
