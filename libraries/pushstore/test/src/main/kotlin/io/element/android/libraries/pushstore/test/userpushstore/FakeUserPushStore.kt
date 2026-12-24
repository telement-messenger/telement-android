/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushstore.test.userpushstore

import io.element.android.libraries.pushstore.api.UserPushStore
import io.element.android.libraries.pushstore.api.telement.NotificationSwitch
import io.element.android.libraries.pushstore.api.telement.RegisteredPusher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class FakeUserPushStore(
    private var pushProviderName: String? = null
) : UserPushStore {
    private var currentRegisteredPushKey: String? = null
    private val notificationSwitch = MutableStateFlow(NotificationSwitch()) // Telement: with the user's last tap (TL-NTF-001)
    private var registeredPusher: RegisteredPusher? = null
    private val ignoreRegistrationError = MutableStateFlow(false)
    override suspend fun getPushProviderName(): String? {
        return pushProviderName
    }

    override suspend fun setPushProviderName(value: String) {
        pushProviderName = value
    }

    override suspend fun getCurrentRegisteredPushKey(): String? {
        return currentRegisteredPushKey
    }

    override suspend fun setCurrentRegisteredPushKey(value: String?) {
        currentRegisteredPushKey = value
    }

    override suspend fun getRegisteredPusher(): RegisteredPusher? = registeredPusher

    override suspend fun updateRegisteredPusher(change: (RegisteredPusher?) -> RegisteredPusher?) {
        registeredPusher = change(registeredPusher)
    }

    override fun getNotificationEnabledForDevice(): Flow<Boolean> {
        return notificationSwitch.map { it.isOnHere }
    }

    override fun getNotificationSwitch(): Flow<NotificationSwitch> {
        return notificationSwitch
    }

    override suspend fun updateNotificationSwitch(change: (NotificationSwitch) -> NotificationSwitch) {
        notificationSwitch.update(change)
    }

    override fun useCompleteNotificationFormat(): Boolean {
        return true
    }

    override fun ignoreRegistrationError(): Flow<Boolean> {
        return ignoreRegistrationError
    }

    override suspend fun setIgnoreRegistrationError(ignore: Boolean) {
        ignoreRegistrationError.value = ignore
    }

    override suspend fun reset() {
        pushProviderName = null
        currentRegisteredPushKey = null
        notificationSwitch.value = NotificationSwitch()
        registeredPusher = null
        ignoreRegistrationError.value = false
    }
}
