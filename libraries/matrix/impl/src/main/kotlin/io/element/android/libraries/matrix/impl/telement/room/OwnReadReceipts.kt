/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.room

import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.telement.room.OwnReadReceipt
import org.matrix.rustcomponents.sdk.ReceiptThread
import org.matrix.rustcomponents.sdk.ReceiptType
import org.matrix.rustcomponents.sdk.Room

/**
 * The user's receipts for a thread, or for the messages outside threads, and for the whole room. The SDK keeps its counts
 * per thread to itself, so these are the only sign that a thread's message was read elsewhere (TL-NTF-001, TL-ROM-004).
 */
internal suspend fun Room.loadOwnReadReceipts(userId: UserId, threadId: ThreadId?): List<OwnReadReceipt> {
    val timeline = if (threadId == null) ReceiptThread.Main else ReceiptThread.Thread(threadId.value)
    return listOf(timeline, ReceiptThread.Unthreaded).flatMap { receiptThread ->
        listOf(ReceiptType.READ, ReceiptType.READ_PRIVATE).mapNotNull { receiptType ->
            loadUserReceipt(receiptType, receiptThread, userId.value)?.let { userReceipt ->
                OwnReadReceipt(eventId = EventId(userReceipt.eventId), timestamp = userReceipt.receipt.timestamp?.toLong())
            }
        }
    }
}
