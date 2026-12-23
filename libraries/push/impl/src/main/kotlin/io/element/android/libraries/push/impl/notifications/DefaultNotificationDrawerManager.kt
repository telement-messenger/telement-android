/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.features.lockscreen.api.LockScreenLockState
import io.element.android.features.lockscreen.api.LockScreenService
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrixmedia.api.ImageLoaderHolder
import io.element.android.libraries.push.api.notifications.NotificationCleaner
import io.element.android.libraries.push.api.notifications.NotificationIdProvider
import io.element.android.libraries.push.impl.notifications.factories.NotificationCreator
import io.element.android.libraries.push.impl.notifications.model.FallbackNotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.InviteNotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableMessageEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableRingingCallEvent
import io.element.android.libraries.push.impl.notifications.model.SimpleNotifiableEvent
import io.element.android.libraries.push.impl.telement.ShownMessages
import io.element.android.libraries.push.impl.telement.eventsHiddenByPin
import io.element.android.libraries.push.impl.telement.threadId
import io.element.android.libraries.sessionstorage.api.observer.SessionListener
import io.element.android.libraries.sessionstorage.api.observer.SessionObserver
import io.element.android.services.appnavstate.api.AppNavigationState
import io.element.android.services.appnavstate.api.AppNavigationStateService
import io.element.android.services.appnavstate.api.NavigationState
import io.element.android.services.appnavstate.api.currentRoomId
import io.element.android.services.appnavstate.api.currentSessionId
import io.element.android.services.appnavstate.api.currentThreadId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * This class receives notification events as they arrive from the PushHandler calling [onNotifiableEventReceived] and
 * organise them in order to display them in the notification drawer.
 * Events can be grouped into the same notification, old (already read) events can be removed to do some cleaning.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultNotificationDrawerManager(
    private val notificationDisplayer: NotificationDisplayer,
    private val notificationRenderer: NotificationRenderer,
    private val appNavigationStateService: AppNavigationStateService,
    @AppCoroutineScope
    private val coroutineScope: CoroutineScope,
    private val matrixClientProvider: MatrixClientProvider,
    private val imageLoaderHolder: ImageLoaderHolder,
    private val activeNotificationsProvider: ActiveNotificationsProvider,
    private val lockScreenService: LockScreenService,
    private val shownMessages: ShownMessages,
    sessionObserver: SessionObserver,
) : NotificationCleaner {
    // TODO EAx add a setting per user for this
    private val useCompleteNotificationFormat = true

    private val sessionListener = object : SessionListener {
        override suspend fun onSessionDeleted(userId: String, wasLastSession: Boolean) {
            // User signed out, clear all notifications related to the session.
            clearAllEvents(SessionId(userId))
        }
    }

    init {
        // Observe application state
        coroutineScope.launch {
            combine(appNavigationStateService.appNavigationState, lockScreenService.lockState) { state, lockState -> state.seenWhen(lockState) }
                .filterNotNull()
                .collect { onAppNavigationStateChange(it) }
        }
        sessionObserver.addListener(sessionListener)
    }

    private fun onAppNavigationStateChange(navigationState: NavigationState) {
        when (navigationState) {
            NavigationState.Root -> {}
            is NavigationState.Session -> {
                // Cleanup the fallback notification
                clearFallbackForSession(navigationState.sessionId)
            }
            is NavigationState.Room -> {
                // Cleanup notification for current room
                removeSeenMessages(
                    sessionId = navigationState.parentSession.sessionId,
                    roomId = navigationState.roomId,
                    threadId = null,
                )
            }
            is NavigationState.Thread -> {
                removeSeenMessages(
                    sessionId = navigationState.parentRoom.parentSession.sessionId,
                    roomId = navigationState.parentRoom.roomId,
                    threadId = navigationState.threadId,
                )
            }
        }
    }

    // Telement: a chat's notification holds the messages of its threads too, so those of the open timeline leave it and the others stay (TL-NTF-001)
    private fun removeSeenMessages(sessionId: SessionId, roomId: RoomId, threadId: ThreadId?) {
        coroutineScope.launch {
            shownMessages.remove(sessionId, roomId) { it.threadId == threadId }
        }
    }

    /**
     * Should be called as soon as a new event is ready to be displayed, filtering out notifications that shouldn't be displayed.
     * Events might be grouped and there might not be one notification per event!
     */
    suspend fun onNotifiableEventReceived(notifiableEvent: NotifiableEvent) {
        onNotifiableEventsReceived(listOf(notifiableEvent))
    }

    suspend fun onNotifiableEventsReceived(notifiableEvents: List<NotifiableEvent>) {
        renderEvents(notifiableEvents.withoutSeen())
        replaceGeneral(notifiableEvents)
    }

    private fun List<NotifiableEvent>.withoutSeen(): List<NotifiableEvent> {
        val navigationState = appNavigationStateService.appNavigationState.value.seenWhen(lockScreenService.lockState.value)
        return filter { navigationState?.shouldIgnoreEvent(it) != true }
    }

    /** An event that couldn't be read at first leaves the general notification once it has its own. With an app PIN it never has. */
    private suspend fun replaceGeneral(notifiableEvents: List<NotifiableEvent>) {
        if (lockScreenService.isPinSetup().first()) return
        notifiableEvents.filter { it !is FallbackNotifiableEvent }.groupBy { it.sessionId }.forEach { (sessionId, events) ->
            shownMessages.removeGeneral(sessionId, events.map { it.eventId }.toSet())
        }
    }

    /**
     * Clear all known message events for a [sessionId].
     */
    override fun clearAllMessagesEvents(sessionId: SessionId) {
        notificationDisplayer.cancelNotification(null, NotificationIdProvider.getRoomMessagesNotificationId(sessionId))
        clearSummaryNotificationIfNeeded(sessionId)
    }

    /**
     * Clear all notifications related to the session.
     */
    fun clearAllEvents(sessionId: SessionId) {
        activeNotificationsProvider.getNotificationsForSession(sessionId)
            .forEach { notificationDisplayer.cancelNotification(it.tag, it.id) }
    }

    /**
     * Remove the fallback notification for the session.
     */
    fun clearFallbackForSession(sessionId: SessionId) {
        notificationDisplayer.cancelNotification(
            DefaultNotificationDataFactory.FALLBACK_NOTIFICATION_TAG,
            NotificationIdProvider.getFallbackNotificationId(sessionId),
        )
        clearSummaryNotificationIfNeeded(sessionId)
    }

    /**
     * Should be called when all the messages of the given [roomId] and of its threads have been read.
     */
    override fun clearMessagesForRoom(sessionId: SessionId, roomId: RoomId) {
        notificationDisplayer.cancelNotification(roomId.value, NotificationIdProvider.getRoomMessagesNotificationId(sessionId))
        clearSummaryNotificationIfNeeded(sessionId)
    }

    override fun clearMembershipNotificationForSession(sessionId: SessionId) {
        activeNotificationsProvider.getMembershipNotificationForSession(sessionId)
            .forEach { notificationDisplayer.cancelNotification(it.tag, it.id) }
        clearSummaryNotificationIfNeeded(sessionId)
    }

    /**
     * Clear invitation notification for the provided room.
     */
    override fun clearMembershipNotificationForRoom(sessionId: SessionId, roomId: RoomId) {
        activeNotificationsProvider.getMembershipNotificationForRoom(sessionId, roomId)
            .forEach { notificationDisplayer.cancelNotification(it.tag, it.id) }
        clearSummaryNotificationIfNeeded(sessionId)
    }

    /**
     * Clear the notifications for a single event.
     */
    override fun clearEvent(sessionId: SessionId, eventId: EventId) {
        val id = NotificationIdProvider.getRoomEventNotificationId(sessionId)
        notificationDisplayer.cancelNotification(eventId.value, id)
        clearSummaryNotificationIfNeeded(sessionId)
    }

    override fun clearReadRoomsNotifications(sessionId: SessionId) {
        val roomIds = activeNotificationsProvider.getNotificationsForSession(sessionId)
            .filter { it.id == NotificationIdProvider.getRoomMessagesNotificationId(sessionId) }
            .mapNotNull { it.tag?.let(NotificationCreator::getMessageNotificationRoomId) }

        if (roomIds.isEmpty()) return

        coroutineScope.launch {
            val client = matrixClientProvider.getOrRestore(sessionId).getOrElse { return@launch }

            roomIds.forEach { roomId ->
                val roomInfo = client.getRoomInfo(roomId).getOrNull() ?: return@forEach

                if (roomInfo.numUnreadNotifications > 0L || roomInfo.numUnreadMessages > 0 || roomInfo.numUnreadMentions > 0) {
                    return@forEach
                }

                // A room's counts leave out the messages of its threads
                shownMessages.remove(sessionId, roomId) { it.threadId == null }
            }
        }
    }

    override fun onNotificationDismissed(sessionId: SessionId) = clearSummaryNotificationIfNeeded(sessionId)

    private fun clearSummaryNotificationIfNeeded(sessionId: SessionId) {
        val summaryNotification = activeNotificationsProvider.getSummaryNotification(sessionId)
        if (summaryNotification != null && activeNotificationsProvider.count(sessionId) == 1) {
            notificationDisplayer.cancelNotification(null, summaryNotification.id)
        }
    }

    private suspend fun renderEvents(eventsToRender: List<NotifiableEvent>) {
        // Group by sessionId
        val eventsForSessions = eventsToRender.groupBy {
            it.sessionId
        }

        val isAppLocked = lockScreenService.isPinSetup().first()

        for ((sessionId, notifiableEvents) in eventsForSessions) {
            val client = matrixClientProvider.getOrRestore(sessionId).getOrThrow()
            val imageLoader = imageLoaderHolder.get(client)
            val userFromCache = client.userProfile.value
            val currentUser = if (userFromCache.avatarUrl != null && userFromCache.displayName.isNullOrEmpty().not()) {
                // We have an avatar and a display name, use it
                userFromCache
            } else {
                client.getUserProfile().getOrNull() ?: MatrixUser(sessionId)
            }
            shownMessages.whilePosting(sessionId) {
                // The chat may have been opened meanwhile
                val eventsToShow = notifiableEvents.withoutSeen()
                if (isAppLocked) {
                    // When the app is locked, show a single fallback notification with event count
                    // instead of per-room notifications with message content/sender info.
                    // The ones from before the PIN was set show what it hides, so this one takes them over (TL-NTF-001)
                    val shownBefore = activeNotificationsProvider.getNotificationsForSession(sessionId)
                        .associateWith { it.eventsHiddenByPin(sessionId) }
                        .filterValues { it.isNotEmpty() }
                    val fallbackEvents = eventsToShow.mapNotNull { it.toFallbackNotifiableEvent() } + shownBefore.values.flatten()
                    notificationRenderer.render(
                        currentUser = currentUser,
                        useCompleteNotificationFormat = false,
                        eventsToProcess = fallbackEvents,
                        imageLoader = imageLoader,
                    )
                    shownBefore.keys.forEach { notificationDisplayer.cancelNotification(it.tag, it.id) }
                } else {
                    notificationRenderer.render(
                        currentUser = currentUser,
                        useCompleteNotificationFormat = useCompleteNotificationFormat,
                        eventsToProcess = eventsToShow,
                        imageLoader = imageLoader,
                    )
                }
            }
        }
    }
}

/** Where the user is, or null while a call, the PIN or another app covers the main screen: what is behind it isn't seen (TL-NTF-001). */
private fun AppNavigationState.seenWhen(lockState: LockScreenLockState): NavigationState? {
    return navigationState.takeIf { isInForeground && lockState == LockScreenLockState.Unlocked }
}

/**
 * Used to check if a notifiableEvent should be ignored based on the current application navigation state.
 */
private fun NavigationState.shouldIgnoreEvent(event: NotifiableEvent): Boolean {
    return currentSessionId() == event.sessionId &&
        when (event) {
            is NotifiableRingingCallEvent -> {
                // Never ignore ringing call notifications
                // Note that NotifiableRingingCallEvent are not handled by DefaultNotificationDrawerManager
                false
            }
            is FallbackNotifiableEvent -> {
                // Ignore if the room list is currently displayed
                this is NavigationState.Session
            }
            is InviteNotifiableEvent,
            is SimpleNotifiableEvent -> {
                event.roomId == currentRoomId()
            }
            is NotifiableMessageEvent -> {
                event.roomId == currentRoomId() &&
                    event.threadId == currentThreadId()
            }
        }
}

/**
 * Convert a [NotifiableEvent] into a [FallbackNotifiableEvent], stripping all content and sender info.
 * Used when notification content should be hidden (app locked with PIN).
 */
private fun NotifiableEvent.toFallbackNotifiableEvent(): FallbackNotifiableEvent? {
    val timestamp = when (this) {
        is NotifiableMessageEvent -> timestamp
        is InviteNotifiableEvent -> timestamp
        is SimpleNotifiableEvent -> timestamp
        is FallbackNotifiableEvent -> timestamp
        is NotifiableRingingCallEvent -> return null
    }
    val noisy = when (this) {
        is NotifiableMessageEvent -> noisy
        is InviteNotifiableEvent -> noisy
        is SimpleNotifiableEvent -> noisy
        is FallbackNotifiableEvent -> noisy
    }
    return FallbackNotifiableEvent(
        sessionId = sessionId,
        roomId = roomId,
        eventId = eventId,
        editedEventId = null,
        description = null,
        canBeReplaced = false,
        isRedacted = false,
        isUpdated = false,
        noisy = noisy,
        timestamp = timestamp,
        cause = null,
    )
}
