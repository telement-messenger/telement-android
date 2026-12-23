/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telement.room

import io.element.android.libraries.matrix.api.core.EventId

/**
 * One of the user's own read receipts, from any of their devices.
 * @property eventId the event it is on: it and the events before it are read.
 * @property timestamp when it was sent, if the server says.
 */
data class OwnReadReceipt(
    val eventId: EventId,
    val timestamp: Long?,
)
