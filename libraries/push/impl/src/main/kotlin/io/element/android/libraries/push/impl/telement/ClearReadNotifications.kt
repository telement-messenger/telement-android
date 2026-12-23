/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import dev.zacsweers.metro.Inject
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.exception.NotificationResolverException
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.push.impl.notifications.model.ResolvedPushEvent
import io.element.android.libraries.push.impl.push.OnRedactedEventReceived
import io.element.android.libraries.push.impl.push.OpportunisticSyncTracker
import io.element.android.services.appnavstate.api.AppForegroundStateService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val SYNC_TIMEOUT = 10.seconds
private val CHECK_INTERVAL = 1.seconds

/** Each message that the sync doesn't bring is a request of its own. */
private const val MAX_LOOKED_FOR = 50

/**
 * What a push with only the unread count asks for (TL-NTF-016): homeservers send one when the user reads on another device.
 * It syncs the chats with a notification, closes what was read and removes what was deleted.
 */
@Inject
class ClearReadNotifications(
    private val matrixClientProvider: MatrixClientProvider,
    private val readNotifications: ReadNotifications,
    private val shownMessages: ShownMessages,
    private val onRedactedEventReceived: OnRedactedEventReceived,
    private val opportunisticSyncTracker: OpportunisticSyncTracker,
    private val appForegroundStateService: AppForegroundStateService,
    private val dispatchers: CoroutineDispatchers,
) {
    suspend operator fun invoke(sessionId: SessionId) = withContext(dispatchers.io) {
        if (readNotifications.roomIds(sessionId).isEmpty()) return@withContext
        val client = matrixClientProvider.getOrRestore(sessionId).getOrNull() ?: return@withContext
        val isAnythingLeft = if (appForegroundStateService.isInForeground.value) {
            // The sync is already running, and its room subscriptions belong to the screen
            clearWhileSyncing(client, sessionId, invites = emptyMap())
        } else {
            syncAndClear(client, sessionId)
        }
        if (isAnythingLeft) removeDeletedMessages(client, sessionId)
    }

    /** @return whether something is left after a sync, false also when the homeserver didn't answer. */
    private suspend fun syncAndClear(client: MatrixClient, sessionId: SessionId): Boolean {
        var isAnythingLeft = false
        // Another sync of this session, up to as long, may be running: wait for its end, as only one can choose the rooms
        withTimeoutOrNull(SYNC_TIMEOUT * 2) {
            val sync = suspend {
                // A sync that is still running from before may not have brought an invite yet
                val isRunning = client.roomListService.state.value == RoomListService.State.Running
                val invites = if (isRunning) emptyMap() else readNotifications.invites(sessionId)
                // The homeserver sends read receipts only for the rooms a device subscribes to
                client.roomListService.subscribeToVisibleRooms(readNotifications.roomIds(sessionId).toList())
                isAnythingLeft = clearWhileSyncing(client, sessionId, invites)
                // Not counted as a completed sync, so that the next push with a message can sync right away
                false
            }
            while (!opportunisticSyncTracker.syncIfAllowed(sessionId, minInterval = Duration.ZERO, sync = sync)) {
                delay(CHECK_INTERVAL)
            }
        }
        return isAnythingLeft
    }

    /**
     * Decides nothing before the homeserver has answered. Nothing tells when its answer has brought the receipts, so this looks
     * again until nothing is left or time is up. The [invites] are those that were shown before the sync began.
     * @return whether something is left after a sync, false also when the homeserver didn't answer.
     */
    private suspend fun clearWhileSyncing(client: MatrixClient, sessionId: SessionId, invites: Map<RoomId, Long>): Boolean {
        var hasSynced = false
        withTimeoutOrNull(SYNC_TIMEOUT) {
            client.roomListService.state.first { it == RoomListService.State.Running }
            hasSynced = true
            readNotifications.onInvitesSynced(sessionId, invites)
            while (readNotifications.clear(sessionId)) {
                delay(CHECK_INTERVAL)
            }
        }
        // Once more, for what came last
        return hasSynced && readNotifications.clear(sessionId)
    }

    /**
     * No push rule matches a redaction, so the messages left on the screen may have been deleted unnoticed. The general
     * notification shows no text and can have any number of events, so those aren't looked for.
     */
    private suspend fun removeDeletedMessages(client: MatrixClient, sessionId: SessionId) {
        val eventIdsByRoom = shownMessages.received(sessionId)
            .flatMap { (roomId, messages) -> messages.map { roomId to it } }
            .sortedByDescending { (_, message) -> message.timestamp }
            .take(MAX_LOOKED_FOR)
            .groupBy({ (roomId, _) -> roomId }, { (_, message) -> message.eventId })
        if (eventIdsByRoom.isEmpty()) return
        val notifications = client.notificationService.getNotifications(eventIdsByRoom)
            .onFailure { Timber.w(it, "Failed to look for deleted messages") }
            .getOrNull()
            ?: return
        val redactions = eventIdsByRoom.flatMap { (roomId, eventIds) ->
            eventIds
                .filter { notifications[it]?.exceptionOrNull() == NotificationResolverException.EventRedacted }
                .map { ResolvedPushEvent.Redaction(sessionId = sessionId, roomId = roomId, redactedEventId = it, reason = null) }
        }
        if (redactions.isNotEmpty()) onRedactedEventReceived.onRedactedEventsReceived(redactions)
    }
}
