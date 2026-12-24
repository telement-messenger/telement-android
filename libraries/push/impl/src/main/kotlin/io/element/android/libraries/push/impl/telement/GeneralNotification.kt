/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import android.app.Notification
import androidx.core.app.NotificationCompat
import dev.hloth.telement.libraries.uistrings.TelementStrings
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.push.impl.R
import io.element.android.libraries.push.impl.notifications.debug.annotateForDebug
import io.element.android.services.toolbox.api.strings.StringProvider

private const val ROOM_IDS_EXTRA = "ROOM_IDS"
private const val EVENT_IDS_EXTRA = "EVENT_IDS"
private const val EVENT_COUNT_EXTRA = "EVENT_COUNT"

/** A notification has to fit into Binder's 1 MB, so the oldest events beyond this are only counted. */
internal const val MAX_GENERAL_EVENTS = 500

/**
 * An event of the account's general notification, "You have new messages", which stands for events this device can't show, or
 * for all of them with an app PIN (TL-NTF-001).
 */
data class GeneralEvent(
    val roomId: RoomId,
    val eventId: EventId,
)

/** The events the general notification stands for, up to the newest [MAX_GENERAL_EVENTS]. */
internal fun Notification.generalEvents(): List<GeneralEvent> {
    val roomIds = extras.getStringArrayList(ROOM_IDS_EXTRA).orEmpty()
    val eventIds = extras.getStringArrayList(EVENT_IDS_EXTRA).orEmpty()
    return roomIds.zip(eventIds) { roomId, eventId -> GeneralEvent(RoomId(roomId), EventId(eventId)) }
}

/** How many events the general notification stands for, with those it only counts. */
internal fun Notification.generalEventCount(): Int = extras.getInt(EVENT_COUNT_EXTRA)

/** Says how many messages there are, when that is known, and, for the app's badge, in how many chats (TL-NTF-002). */
internal fun NotificationCompat.Builder.setGeneralEvents(
    events: List<GeneralEvent>,
    count: Int,
    stringProvider: StringProvider,
): NotificationCompat.Builder {
    val newest = events.takeLast(MAX_GENERAL_EVENTS)
    extras.putStringArrayList(ROOM_IDS_EXTRA, ArrayList(newest.map { it.roomId.value }))
    extras.putStringArrayList(EVENT_IDS_EXTRA, ArrayList(newest.map { it.eventId.value }))
    extras.putInt(EVENT_COUNT_EXTRA, count)
    val text = if (newest.any { it.isForMissedMessages() }) {
        stringProvider.getString(TelementStrings.telement_notification_missed_messages)
    } else {
        stringProvider.getQuantityString(R.plurals.notification_fallback_n_content, count, count)
    }
    return setContentText(text.annotateForDebug(8))
        .setNumber(newest.distinctBy { it.roomId }.size)
}
