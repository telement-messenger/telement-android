/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import dev.hloth.telement.libraries.wire.PushRules
import dev.zacsweers.metro.Inject
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.push.impl.notifications.DefaultNotificationDrawerManager
import io.element.android.libraries.push.impl.notifications.FallbackNotificationFactory

/** Stands for all chats, as long as nobody knows which ones have missed messages. */
internal val UNKNOWN_CHAT = RoomId("!unknown")

/** Stands in the general notification for the messages missed in a chat, whose event IDs aren't known. */
internal fun missedIn(roomId: RoomId) = EventId("\$$roomId:missed")

internal fun GeneralEvent.isForMissedMessages(): Boolean = eventId == missedIn(roomId)

/**
 * What the general notification stood for, without the unknown chat once [newEvents] say which chats have missed messages. That has to
 * go in the same post: the system lists a post only a moment later, so taking it out afterwards may close the notification.
 */
internal fun List<GeneralEvent>.withoutUnknownChat(newEvents: List<GeneralEvent>): List<GeneralEvent> {
    val areChatsKnown = newEvents.any { it.isForMissedMessages() && it.roomId != UNKNOWN_CHAT }
    return if (areChatsKnown) filter { it.roomId != UNKNOWN_CHAT } else this
}

/**
 * Whether an invite or a message that notifies is waiting: the SDK counts by the user's push rules, so not in a muted chat. It leaves
 * out messages in threads.
 */
internal fun RoomInfo.hasUnreadNotification(): Boolean {
    return currentUserMembership == CurrentUserMembership.INVITED ||
        currentUserMembership == CurrentUserMembership.JOINED && (numUnreadNotifications > 0 || numUnreadMentions > 0)
}

/**
 * Tells of the messages whose pushes were lost, as when Google drops them (TL-NTF-016). The SDK knows how many messages of a chat
 * notify, but not which, so the account's general notification stands for each chat that has some and no notification.
 */
@Inject
class MissedMessages(
    private val readNotifications: ReadNotifications,
    private val shownMessages: ShownMessages,
    private val deviceSilence: DeviceSilence,
    private val fallbackNotificationFactory: FallbackNotificationFactory,
    private val notificationDrawerManager: DefaultNotificationDrawerManager,
) {
    /** The chats that should have notified and didn't, by what this device has synced, the last active first. */
    fun roomIds(client: MatrixClient, withInvites: Boolean): Set<RoomId> {
        val chats = client.roomListService.allRooms.summaries.replayCache.firstOrNull().orEmpty()
        return chats
            .filter { it.info.hasUnreadNotification() && (withInvites || it.info.currentUserMembership != CurrentUserMembership.INVITED) }
            .map { it.roomId }
            .toSet() - readNotifications.roomIds(client.sessionId)
    }

    /** Without a sync there may be missed messages in any chat. What this says then is put right by the next sync. */
    suspend fun show(client: MatrixClient, hasSynced: Boolean) {
        val roomIds = if (hasSynced) roomIds(client, withInvites = client.doInvitesNotify()) else setOf(UNKNOWN_CHAT)
        if (roomIds.isNotEmpty() && !deviceSilence.isSilenced(client.sessionId)) {
            val events = roomIds.map { roomId ->
                fallbackNotificationFactory.create(client.sessionId, roomId, eventId = missedIn(roomId), cause = null, noisy = false)
            }
            // The unknown chat leaves with the same post
            notificationDrawerManager.onNotifiableEventsReceived(events)
        } else if (hasSynced) {
            shownMessages.removeGeneral(client.sessionId, setOf(missedIn(UNKNOWN_CHAT)))
        }
    }

    /** Rather one notification too many when the rules can't be read. */
    private suspend fun MatrixClient.doInvitesNotify(): Boolean {
        val areAllOff = notificationSettingsService.getRawPushRules().getOrNull()?.let(PushRules::areAllOff) == true
        return !areAllOff && notificationSettingsService.isInviteForMeEnabled().getOrDefault(true)
    }
}
