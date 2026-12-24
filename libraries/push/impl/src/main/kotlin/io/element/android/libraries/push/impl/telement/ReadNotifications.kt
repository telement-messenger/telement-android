/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.room.BaseRoom
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.telement.room.OwnReadReceipt
import io.element.android.libraries.push.impl.notifications.ActiveNotificationsProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

private val MAX_WAIT_FOR_SYNC = 10.seconds

/**
 * Closes notifications as the user reads on any device (TL-NTF-001). A message leaves only when a read receipt covers it: a
 * chat without unread counts may not have synced it yet, and one that may be unread stays.
 */
@SingleIn(AppScope::class)
@Inject
class ReadNotifications(
    private val matrixClientProvider: MatrixClientProvider,
    private val activeNotificationsProvider: ActiveNotificationsProvider,
    private val shownMessages: ShownMessages,
) {
    /** The invites this device has synced since they were shown, with when their notification was posted. */
    private val syncedInvites = ConcurrentHashMap<Pair<SessionId, RoomId>, Long>()

    /** The chats of the messages and invites on the screen. */
    fun roomIds(sessionId: SessionId): Set<RoomId> {
        return shownMessages.received(sessionId).keys + shownMessages.general(sessionId).keys + invites(sessionId).keys
    }

    /** Runs [clear] once the homeserver has answered: until then, what this device knows is from before the app was opened. */
    suspend fun clearOnceSynced(sessionId: SessionId) {
        if (roomIds(sessionId).isEmpty()) return
        val client = matrixClientProvider.getOrRestore(sessionId).getOrNull() ?: return
        withTimeoutOrNull(MAX_WAIT_FOR_SYNC) { client.roomListService.state.first { it == RoomListService.State.Running } } ?: return
        clear(sessionId)
    }

    /**
     * Removes the messages the user has read and the invites they have answered, by what this device has synced.
     * @return whether other messages or invites are left.
     */
    suspend fun clear(sessionId: SessionId): Boolean {
        val messagesByRoom = shownMessages.received(sessionId)
        val generalByRoom = shownMessages.general(sessionId)
        val invites = invites(sessionId)
        if (messagesByRoom.isEmpty() && generalByRoom.isEmpty() && invites.isEmpty()) return false
        val client = matrixClientProvider.getOrRestore(sessionId).getOrNull() ?: return true
        (messagesByRoom.keys + generalByRoom.keys).forEach { roomId ->
            val readEventIds = client.findRead(roomId, messagesByRoom[roomId].orEmpty(), generalByRoom[roomId].orEmpty())
            if (readEventIds.isNotEmpty()) {
                shownMessages.remove(sessionId, roomId) { it.eventId in readEventIds }
                shownMessages.removeGeneral(sessionId, readEventIds)
            }
        }
        invites.forEach { (roomId, postedAt) ->
            if (client.isInviteAnswered(roomId, postedAt)) {
                shownMessages.closeInvite(sessionId, roomId, postedAt)
                syncedInvites.remove(sessionId to roomId, postedAt)
            }
        }
        return roomIds(sessionId).isNotEmpty()
    }

    /** The rooms of the invites on the screen, and when each notification was posted. */
    fun invites(sessionId: SessionId): Map<RoomId, Long> {
        return activeNotificationsProvider.getMembershipNotificationForSession(sessionId)
            .mapNotNull { shown -> shown.tag?.let { RoomId(it) to shown.postTime } }
            .toMap()
    }

    /** The homeserver has answered a sync that began after these [invites] were shown. */
    fun onInvitesSynced(sessionId: SessionId, invites: Map<RoomId, Long>) {
        invites.forEach { (roomId, postedAt) -> syncedInvites[sessionId to roomId] = postedAt }
    }

    /**
     * A room the user left or asked to join before keeps that membership here until the invite is synced. So it says that the
     * invite was declined only once this device has synced it, or has synced anything since it was shown.
     */
    private suspend fun MatrixClient.isInviteAnswered(roomId: RoomId, postedAt: Long): Boolean {
        val membership = getRoomInfo(roomId).getOrNull()?.currentUserMembership ?: return false
        if (membership == CurrentUserMembership.INVITED) {
            syncedInvites[sessionId to roomId] = postedAt
            return false
        }
        return membership == CurrentUserMembership.JOINED || syncedInvites[sessionId to roomId] == postedAt
    }

    private suspend fun MatrixClient.findRead(roomId: RoomId, messages: List<ShownMessage>, general: Set<EventId>): Set<EventId> {
        // getRoom waits for the whole room list when this device doesn't know the room yet, and then nothing in it is read
        val roomInfo = getRoomInfo(roomId).getOrNull() ?: return emptySet()
        // Nothing tells which messages were missed, so all of them are read or none
        val readMissed = if (roomInfo.hasUnreadNotification()) emptySet() else setOf(missedIn(roomId)) intersect general
        val room = getRoom(roomId) ?: return readMissed
        return room.use { _ ->
            val readMessages = messages.groupBy { it.threadId }.flatMap { (threadId, messagesOfTimeline) ->
                room.getOwnReadReceipts(threadId).getOrNull().orEmpty().flatMap { findReadByReceipt(room, it, messagesOfTimeline, messages) }
            }
            // The general notification doesn't know in which thread its messages are, so only a receipt on one of them counts
            val readGeneral = if (general.isEmpty()) emptyList() else room.getOwnReadReceipts(threadId = null).getOrNull().orEmpty()
            readMissed + readMessages.map { it.eventId } + readGeneral.map { it.eventId }.filter { it in general }
        }
    }

    /** The messages the receipt is on or that come before it, out of those of its timeline. */
    private suspend fun MatrixClient.findReadByReceipt(
        room: BaseRoom,
        receipt: OwnReadReceipt,
        messagesOfTimeline: List<ShownMessage>,
        shown: List<ShownMessage>,
    ): List<ShownMessage> {
        val receiptIndex = shown.indexOfFirst { it.eventId == receipt.eventId }
        if (receiptIndex != -1) {
            // They are in the order they were shown, which isn't always the chat's: where the time disagrees, the message stays
            val receiptMessage = shown[receiptIndex]
            return messagesOfTimeline.filter { shown.indexOf(it) <= receiptIndex && it.timestamp <= receiptMessage.timestamp }
        }
        // A receipt sent before a message can't be on a later one, which saves asking the server for the event it is on
        val receiptTimestamp = receipt.timestamp ?: Long.MAX_VALUE
        val candidates = messagesOfTimeline.filter { it.timestamp <= receiptTimestamp }
        if (candidates.isEmpty()) return emptyList()
        val eventTimestamp = room.getEventTimestamp(receipt.eventId).getOrNull() ?: return emptyList()
        // A message can come after the event the receipt is on and still have an earlier time, as from a bridge that was down.
        // It is counted then. The counts leave out threads, and are read last, as a sync may just have brought the message.
        val isOutsideThreads = candidates.first().threadId == null
        if (isOutsideThreads && mayHaveUnread(room.roomId)) return emptyList()
        return candidates.filter { it.timestamp < eventTimestamp }
    }

    private suspend fun MatrixClient.mayHaveUnread(roomId: RoomId): Boolean {
        val roomInfo = getRoomInfo(roomId).getOrNull() ?: return true
        return roomInfo.numUnreadNotifications > 0 || roomInfo.numUnreadMentions > 0
    }
}
