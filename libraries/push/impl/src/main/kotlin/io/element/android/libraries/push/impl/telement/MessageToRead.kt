/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import android.content.Intent
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.ThreadId

private const val KEY_EVENT_IDS = "messagesToReadEventIDs"
private const val KEY_THREAD_IDS = "messagesToReadThreadIDs"
private const val KEY_TIMESTAMPS = "messagesToReadTimestamps"

/** A message from others in a notification, for Mark as read to cover (TL-NTF-002). Its time is the one that its sender's homeserver gave it. */
data class MessageToRead(
    val eventId: EventId,
    val threadId: ThreadId?,
    val timestamp: Long,
)

fun Intent.putMessagesToRead(messages: List<MessageToRead>) {
    putExtra(KEY_EVENT_IDS, messages.map { it.eventId.value }.toTypedArray())
    putExtra(KEY_THREAD_IDS, messages.map { it.threadId?.value }.toTypedArray())
    putExtra(KEY_TIMESTAMPS, messages.map { it.timestamp }.toLongArray())
}

/** Empty for a notification from before an update of the app. */
fun Intent.getMessagesToRead(): List<MessageToRead> {
    val threadIds = getStringArrayExtra(KEY_THREAD_IDS).orEmpty()
    val timestamps = getLongArrayExtra(KEY_TIMESTAMPS) ?: longArrayOf()
    return getStringArrayExtra(KEY_EVENT_IDS).orEmpty().mapIndexed { index, eventId ->
        MessageToRead(EventId(eventId), threadIds[index]?.let(::ThreadId), timestamps[index])
    }
}
