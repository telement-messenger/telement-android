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
import io.element.android.libraries.push.api.PushService
import io.element.android.libraries.push.api.PusherRegistrationFailure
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

/** Those that were last active. Each one brings up to 20 messages. */
private const val MAX_SYNCED_CHATS = 50

/** Each message that the sync doesn't bring is a request of its own. */
private const val MAX_LOOKED_FOR = 50

/**
 * What a push with only the unread count asks for (TL-NTF-016): homeservers send one when the user reads on another device.
 * It syncs the chats with a notification, closes what was read and removes what was deleted. After pushes were lost it also tells of
 * the messages they may have been for, and registers the pusher again, as it may be why.
 */
@Inject
class ClearReadNotifications(
    private val matrixClientProvider: MatrixClientProvider,
    private val readNotifications: ReadNotifications,
    private val shownMessages: ShownMessages,
    private val missedMessages: MissedMessages,
    private val onRedactedEventReceived: OnRedactedEventReceived,
    private val opportunisticSyncTracker: OpportunisticSyncTracker,
    private val appForegroundStateService: AppForegroundStateService,
    private val dispatchers: CoroutineDispatchers,
    private val pushService: PushService,
) {
    /** Looks for new messages too when pushes [wereDropped], which may have been for some. */
    suspend operator fun invoke(sessionId: SessionId, wereDropped: Boolean = false) = withContext(dispatchers.io) {
        val shownRoomIds = readNotifications.roomIds(sessionId)
        val mayHaveMissed = wereDropped || UNKNOWN_CHAT in shownRoomIds
        if (shownRoomIds.isEmpty() && !mayHaveMissed) return@withContext
        val client = matrixClientProvider.getOrRestore(sessionId).getOrNull() ?: return@withContext
        val hasSynced = if (appForegroundStateService.isInForeground.value) {
            // The sync is already running, and its room subscriptions belong to the screen
            clearWhileSyncing(client, invites = emptyMap(), mayHaveMissed)
        } else {
            syncAndClear(client, mayHaveMissed)
        }
        // Once more, for what came last. Not after a post, which the system lists only a moment later: closing what it lists would close that too
        val isAnythingLeft = hasSynced && readNotifications.clear(sessionId)
        if (mayHaveMissed) missedMessages.show(client, hasSynced)
        if (isAnythingLeft) removeDeletedMessages(client, sessionId)
        // Without an answer from the homeserver the user is told of messages already, and opening the app registers it
        if (wereDropped && hasSynced) ensurePusherIsRegistered(client)
    }

    /** Nothing arrives without the pusher, and nobody may be looking at the app. */
    private suspend fun ensurePusherIsRegistered(client: MatrixClient) {
        pushService.ensurePusherIsRegistered(client).onFailure { failure ->
            Timber.w(failure, "Failed to register the pusher after pushes were lost")
            // The verification may not be known yet. An account that isn't verified has no pusher
            if (failure !is PusherRegistrationFailure.AccountNotVerified) pushService.onServiceUnregistered(client.sessionId)
        }
    }

    /** @return whether the homeserver has answered. */
    private suspend fun syncAndClear(client: MatrixClient, mayHaveMissed: Boolean): Boolean {
        val sessionId = client.sessionId
        var hasSynced = false
        val sync = suspend {
            // A sync that is still running from before may not have brought an invite yet
            val isRunning = client.roomListService.state.value == RoomListService.State.Running
            val invites = if (isRunning) emptyMap() else readNotifications.invites(sessionId)
            var subscribed = emptySet<RoomId>()
            // The homeserver sends read receipts only for the rooms a device subscribes to. Those that were read make room for the next
            val subscribe = suspend {
                val roomIds = roomIdsToSync(client, mayHaveMissed)
                if (!subscribed.containsAll(roomIds) && !appForegroundStateService.isInForeground.value) {
                    client.roomListService.subscribeToVisibleRooms(roomIds.toList())
                    subscribed = roomIds
                }
            }
            subscribe()
            hasSynced = clearWhileSyncing(client, invites, mayHaveMissed, onLook = subscribe)
            // Not counted as a completed sync, so that the next push with a message can sync right away
            false
        }
        // Other syncs of this session, each up to as long, may be running: wait for their end, as only one can choose the rooms
        repeat((SYNC_TIMEOUT * 2 / CHECK_INTERVAL).toInt()) {
            if (opportunisticSyncTracker.syncIfAllowed(sessionId, minInterval = Duration.ZERO, sync = sync)) return hasSynced
            delay(CHECK_INTERVAL)
        }
        return false
    }

    /** The chats with a notification of their own, then those the general one stands for or may have to, the last active first. */
    private fun roomIdsToSync(client: MatrixClient, mayHaveMissed: Boolean): Set<RoomId> {
        val sessionId = client.sessionId
        val general = shownMessages.general(sessionId).keys - UNKNOWN_CHAT
        val own = readNotifications.roomIds(sessionId) - UNKNOWN_CHAT - general
        val others = if (mayHaveMissed) general + missedMessages.roomIds(client, withInvites = false) else general
        val lastActive = client.roomListService.allRooms.summaries.replayCache.firstOrNull().orEmpty().map { it.roomId }
        return (own + lastActive.filter { it in others } + others).take(MAX_SYNCED_CHATS).toSet()
    }

    /**
     * Decides nothing before the homeserver has answered. Nothing tells when its answer has brought the receipts, so this looks
     * again until nothing is left or time is up, and always until then with [mayHaveMissed], as chats and their receipts go on coming.
     * The [invites] are those that were shown before the sync began.
     * @return whether the homeserver has answered.
     */
    private suspend fun clearWhileSyncing(
        client: MatrixClient,
        invites: Map<RoomId, Long>,
        mayHaveMissed: Boolean,
        onLook: suspend () -> Unit = {},
    ): Boolean {
        var hasSynced = false
        withTimeoutOrNull(SYNC_TIMEOUT) {
            client.roomListService.state.first { it == RoomListService.State.Running }
            hasSynced = true
            readNotifications.onInvitesSynced(client.sessionId, invites)
            while (readNotifications.clear(client.sessionId) || mayHaveMissed) {
                onLook()
                delay(CHECK_INTERVAL)
            }
        }
        return hasSynced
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
