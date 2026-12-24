/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.fixtures.fakes

import io.element.android.libraries.matrix.impl.fixtures.factories.aRustRoomNotificationSettings
import io.element.android.tests.testutils.lambda.lambdaError
import org.matrix.rustcomponents.sdk.NoHandle
import org.matrix.rustcomponents.sdk.NotificationSettings
import org.matrix.rustcomponents.sdk.NotificationSettingsDelegate
import org.matrix.rustcomponents.sdk.RoomNotificationMode
import org.matrix.rustcomponents.sdk.RoomNotificationSettings

class FakeFfiNotificationSettings(
    private val roomNotificationSettings: RoomNotificationSettings = aRustRoomNotificationSettings(),
    private val destroyResult: () -> Unit = {},
    // Telement: which push rules a chat's notification level writes (TL-NTF-014)
    private val setRoomNotificationModeResult: (String, RoomNotificationMode) -> Unit = { _, _ -> lambdaError() },
    private val restoreDefaultRoomNotificationModeResult: (String) -> Unit = { lambdaError() },
    private val unmuteRoomResult: (String, Boolean, Boolean) -> Unit = { _, _, _ -> lambdaError() },
) : NotificationSettings(NoHandle) {
    private var delegate: NotificationSettingsDelegate? = null

    override fun setDelegate(delegate: NotificationSettingsDelegate?) {
        this.delegate = delegate
    }

    override suspend fun getRoomNotificationSettings(
        roomId: String,
        isEncrypted: Boolean,
        isOneToOne: Boolean,
    ): RoomNotificationSettings = roomNotificationSettings

    override suspend fun setRoomNotificationMode(roomId: String, mode: RoomNotificationMode) = setRoomNotificationModeResult(roomId, mode)

    override suspend fun restoreDefaultRoomNotificationMode(roomId: String) = restoreDefaultRoomNotificationModeResult(roomId)

    override suspend fun unmuteRoom(roomId: String, isEncrypted: Boolean, isOneToOne: Boolean) = unmuteRoomResult(roomId, isEncrypted, isOneToOne)

    override fun destroy() = destroyResult()
}
