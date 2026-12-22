/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.room

import org.matrix.rustcomponents.sdk.DateDividerMode
import org.matrix.rustcomponents.sdk.ReceiptType
import org.matrix.rustcomponents.sdk.Room
import org.matrix.rustcomponents.sdk.TimelineConfiguration
import org.matrix.rustcomponents.sdk.TimelineFilter
import org.matrix.rustcomponents.sdk.TimelineFocus
import org.matrix.rustcomponents.sdk.use
import uniffi.matrix_sdk_ui.TimelineReadReceiptTracking

/**
 * Marks the messages outside threads as read (TL-LST-014). [Room.markAsRead] sends one receipt for the whole chat, on its
 * newest message. With threads on, the SDK looks for that receipt only among the messages outside threads, so one on a
 * thread message doesn't clear the chat's unread count.
 */
internal suspend fun Room.markMainTimelineAsRead(receiptType: ReceiptType) {
    timelineWithConfiguration(
        TimelineConfiguration(
            focus = TimelineFocus.Live(hideThreadedEvents = true),
            filter = TimelineFilter.All,
            internalIdPrefix = null,
            dateDividerMode = DateDividerMode.DAILY,
            trackReadReceipts = TimelineReadReceiptTracking.DISABLED,
            reportUtds = false,
        )
    ).use { it.markAsRead(receiptType) }
}
