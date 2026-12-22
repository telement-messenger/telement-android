/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.notification

import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.data.tryOrNull
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.exception.NotificationResolverException
import io.element.android.libraries.matrix.api.notification.GetNotificationDataResult
import io.element.android.libraries.matrix.api.notification.NotificationService
import io.element.android.libraries.matrix.impl.telement.room.ImagePackRoomTypes
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.withContext
import org.matrix.rustcomponents.sdk.BatchNotificationResult
import org.matrix.rustcomponents.sdk.NotificationClient
import org.matrix.rustcomponents.sdk.NotificationItemsRequest
import org.matrix.rustcomponents.sdk.NotificationStatus
import org.matrix.rustcomponents.sdk.Room
import org.matrix.rustcomponents.sdk.use
import timber.log.Timber

class RustNotificationService(
    private val sessionId: SessionId,
    private val notificationClient: NotificationClient,
    private val dispatchers: CoroutineDispatchers,
    clock: SystemClock,
    private val imagePackRoomTypes: ImagePackRoomTypes,
    private val findSyncedRoom: (RoomId) -> Room?,
) : NotificationService {
    private val notificationMapper: NotificationMapper = NotificationMapper(clock)

    override suspend fun getNotifications(
        ids: Map<RoomId, List<EventId>>
    ): GetNotificationDataResult = withContext(dispatchers.io) {
        runCatchingExceptions {
            // Telement: nothing in an image pack room notifies or rings, so its events aren't even fetched (TL-LST-023)
            val requests = ids.filterKeys { !isImagePackRoom(it) }.map { (roomId, eventIds) ->
                NotificationItemsRequest(
                    roomId = roomId.value,
                    eventIds = eventIds.map { it.value }
                )
            }
            val items = if (requests.isEmpty()) emptyMap() else notificationClient.getNotifications(requests)
            // The type of a room this device hasn't synced yet is known only now
            val imagePackRooms = ids.filterKeys { isImagePackRoom(it) }
            buildMap {
                imagePackRooms.values.flatten().forEach { eventId ->
                    put(eventId, Result.failure(NotificationResolverException.EventFilteredOut))
                }
                val eventIds = requests.filter { RoomId(it.roomId) !in imagePackRooms }.flatMap { it.eventIds }.distinct()
                for (rawEventId in eventIds) {
                    val roomId = RoomId(checkNotNull(requests.find { it.eventIds.contains(rawEventId) }).roomId)
                    val eventId = EventId(rawEventId)
                    items[rawEventId].use { result ->
                        when (result) {
                            is BatchNotificationResult.Ok -> {
                                when (val status = result.status) {
                                    is NotificationStatus.Event -> {
                                        val mappedResult = notificationMapper.map(sessionId, eventId, roomId, status.item)
                                        mappedResult.onFailure { Timber.e(it, "Could not map notification event $eventId") }
                                        put(eventId, mappedResult)
                                    }
                                    is NotificationStatus.EventNotFound -> {
                                        Timber.e("Could not retrieve event for notification with $eventId - event not found")
                                        put(eventId, Result.failure(NotificationResolverException.EventNotFound))
                                    }
                                    is NotificationStatus.EventFilteredOut -> {
                                        Timber.d("Could not retrieve event for notification with $eventId - event filtered out")
                                        put(eventId, Result.failure(NotificationResolverException.EventFilteredOut))
                                    }
                                    NotificationStatus.EventRedacted -> {
                                        Timber.d("Could not retrieve event for notification with $eventId - event redacted")
                                        put(eventId, Result.failure(NotificationResolverException.EventRedacted))
                                    }
                                }
                            }
                            is BatchNotificationResult.Error -> {
                                Timber.e("Error while retrieving notification with $rawEventId - ${result.message}")
                                put(
                                    eventId,
                                    Result.failure(NotificationResolverException.UnknownError(result.message))
                                )
                            }
                            null -> {
                                Timber.e("The notification data for $rawEventId was not in the retrieved results. This is unexpected.")
                                put(
                                    eventId,
                                    Result.failure(NotificationResolverException.UnknownError("Notification data not found"))
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Whether a room holds image packs. A room this device hasn't synced is only in the notification client's own store, which has
     * its create event once the client has fetched one of the room's events, an invite's included.
     */
    private suspend fun isImagePackRoom(roomId: RoomId): Boolean {
        val room = findSyncedRoom(roomId) ?: tryOrNull { notificationClient.getRoom(roomId.value) }
        return room?.use { imagePackRoomTypes.check(it) } == true
    }

    fun close() {
        notificationClient.close()
    }
}
