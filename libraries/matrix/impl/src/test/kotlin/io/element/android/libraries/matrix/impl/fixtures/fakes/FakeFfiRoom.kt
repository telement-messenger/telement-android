/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.fixtures.fakes

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustRoomInfo
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.tests.testutils.lambda.lambdaError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.matrix.rustcomponents.sdk.LatestEventValue
import org.matrix.rustcomponents.sdk.Membership
import org.matrix.rustcomponents.sdk.NoHandle
import org.matrix.rustcomponents.sdk.ReceiptThread
import org.matrix.rustcomponents.sdk.ReceiptType
import org.matrix.rustcomponents.sdk.Room
import org.matrix.rustcomponents.sdk.RoomInfo
import org.matrix.rustcomponents.sdk.RoomInfoListener
import org.matrix.rustcomponents.sdk.RoomMembersIterator
import org.matrix.rustcomponents.sdk.RoomStateEvent
import org.matrix.rustcomponents.sdk.RoomStateEventsListener
import org.matrix.rustcomponents.sdk.TaskHandle
import org.matrix.rustcomponents.sdk.ThreadListService
import org.matrix.rustcomponents.sdk.Timeline
import org.matrix.rustcomponents.sdk.TimelineConfiguration
import org.matrix.rustcomponents.sdk.TimelineEvent
import org.matrix.rustcomponents.sdk.UserReceipt
import uniffi.matrix_sdk.RoomMemberRole
import uniffi.ruma_events.StateEventType

class FakeFfiRoom(
    private val roomId: RoomId = A_ROOM_ID,
    private val getMembers: () -> RoomMembersIterator = { lambdaError() },
    private val getMembersNoSync: () -> RoomMembersIterator = { lambdaError() },
    private val leaveLambda: () -> Unit = { lambdaError() },
    private val latestEventLambda: () -> LatestEventValue = { lambdaError() },
    private val suggestedRoleForUserLambda: (String) -> RoomMemberRole = { lambdaError() },
    private val roomInfo: RoomInfo = aRustRoomInfo(id = roomId.value),
    // Required to use subscribeToRoomInfoUpdates, typically the `backgroundScope` of the test.
    private val testScope: CoroutineScope? = null,
    // Telement: the receipts for the whole room and for the messages outside threads (TL-LST-014)
    private val markAsReadLambda: (ReceiptType) -> Unit = { lambdaError() },
    private val timelineWithConfigurationLambda: (TimelineConfiguration) -> Timeline = { lambdaError() },
    private val stateEventsLambda: (StateEventType) -> List<RoomStateEvent> = { emptyList() }, // The room's type (TL-LST-023)
    // What was read elsewhere (TL-NTF-001)
    private val loadUserReceiptLambda: (ReceiptType, ReceiptThread, String) -> UserReceipt? = { _, _, _ -> lambdaError() },
    private val subscribeToStateEventsLambda: (StateEventType, RoomStateEventsListener) -> TaskHandle = { _, _ -> FakeFfiTaskHandle() },
    private val loadOrFetchEventLambda: (String) -> TimelineEvent = { lambdaError() },
    private val timelineLambda: () -> Timeline = { lambdaError() },
) : Room(NoHandle) {
    override fun id(): String {
        return roomId.value
    }

    override suspend fun membersFetchingGlobalProfiles(): RoomMembersIterator {
        return getMembers()
    }

    override suspend fun membersNoSync(): RoomMembersIterator {
        return getMembersNoSync()
    }

    override suspend fun leave() {
        leaveLambda()
    }

    override suspend fun roomInfo(): RoomInfo {
        return roomInfo
    }

    override fun membership(): Membership = roomInfo.membership

    override suspend fun markAsRead(receiptType: ReceiptType) = markAsReadLambda(receiptType)

    override suspend fun timelineWithConfiguration(configuration: TimelineConfiguration): Timeline {
        return timelineWithConfigurationLambda(configuration)
    }

    override suspend fun timeline(): Timeline = timelineLambda()

    override fun threadListService(): ThreadListService = FakeFfiThreadListService()

    override suspend fun stateEvents(eventType: StateEventType): List<RoomStateEvent> {
        return stateEventsLambda(eventType)
    }

    override fun subscribeToStateEvents(eventType: StateEventType, listener: RoomStateEventsListener): TaskHandle {
        return subscribeToStateEventsLambda(eventType, listener)
    }

    override suspend fun loadUserReceipt(receiptType: ReceiptType, thread: ReceiptThread, userId: String): UserReceipt? {
        return loadUserReceiptLambda(receiptType, thread, userId)
    }

    override suspend fun loadOrFetchEvent(eventId: String): TimelineEvent = loadOrFetchEventLambda(eventId)

    override suspend fun latestEvent(): LatestEventValue {
        return latestEventLambda()
    }

    override suspend fun suggestedRoleForUser(userId: String): RoomMemberRole {
        return suggestedRoleForUserLambda(userId)
    }

    private val roomInfoUpdatesFlow = MutableStateFlow(roomInfo)
    override fun subscribeToRoomInfoUpdates(listener: RoomInfoListener): TaskHandle {
        testScope ?: error("testScope must be provided to use subscribeToRoomInfoUpdates")
        roomInfoUpdatesFlow
            // Drop the first item to match the SDK's behavior
            .drop(1)
            .onEach { listener.call(it) }
            .launchIn(testScope)
        return FakeFfiTaskHandle()
    }

    fun givenRoomInfoUpdate(newRoomInfo: RoomInfo) {
        roomInfoUpdatesFlow.value = newRoomInfo
    }

    override fun close() {
        // No-op
    }
}
