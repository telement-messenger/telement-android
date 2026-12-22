/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.fixtures.fakes

import org.matrix.rustcomponents.sdk.BatchNotificationResult
import org.matrix.rustcomponents.sdk.NoHandle
import org.matrix.rustcomponents.sdk.NotificationClient
import org.matrix.rustcomponents.sdk.NotificationItemsRequest
import org.matrix.rustcomponents.sdk.Room

class FakeFfiNotificationClient(
    var notificationItemResult: Map<String, BatchNotificationResult> = emptyMap(),
    val closeResult: () -> Unit = { },
    private val getRoomResult: (String) -> Room? = { null }, // Telement: a room only this client has synced (TL-LST-023)
) : NotificationClient(NoHandle) {
    // Which rooms were asked for, as image pack rooms the app has synced never are
    val requestedRoomIds = mutableListOf<List<String>>()

    override suspend fun getNotifications(requests: List<NotificationItemsRequest>): Map<String, BatchNotificationResult> {
        requestedRoomIds.add(requests.map { it.roomId })
        return notificationItemResult
    }

    override fun getRoom(roomId: String): Room? = getRoomResult(roomId)

    override fun close() = closeResult()
}
