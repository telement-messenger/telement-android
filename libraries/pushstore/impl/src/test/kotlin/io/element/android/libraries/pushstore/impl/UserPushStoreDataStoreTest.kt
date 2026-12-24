/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushstore.impl

import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID_2
import io.element.android.libraries.preferences.test.FakePreferenceDataStoreFactory
import io.element.android.libraries.pushstore.api.telement.NotificationSwitch
import io.element.android.libraries.pushstore.api.telement.RegisteredPusher
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class UserPushStoreDataStoreTest : RobolectricTest() {
    @Test
    fun `test getPushProviderName`() = runTest {
        val sut = createUserPushStoreDataStore()
        assertThat(sut.getPushProviderName()).isNull()
        sut.setPushProviderName("name")
        assertThat(sut.getPushProviderName()).isEqualTo("name")
    }

    @Test
    fun `test getCurrentRegisteredPushKey`() = runTest {
        val sut = createUserPushStoreDataStore()
        assertThat(sut.getCurrentRegisteredPushKey()).isNull()
        sut.setCurrentRegisteredPushKey("aKey")
        assertThat(sut.getCurrentRegisteredPushKey()).isEqualTo("aKey")
        sut.setCurrentRegisteredPushKey(null)
        assertThat(sut.getCurrentRegisteredPushKey()).isNull()
    }

    @Test
    fun `test getNotificationEnabledForDevice`() = runTest {
        val sut = createUserPushStoreDataStore()
        assertThat(sut.getNotificationEnabledForDevice().first()).isTrue()
        sut.updateNotificationSwitch { it.copy(isOnHere = false) }
        assertThat(sut.getNotificationEnabledForDevice().first()).isFalse()
        sut.updateNotificationSwitch { it.copy(isOnHere = true) }
        assertThat(sut.getNotificationEnabledForDevice().first()).isTrue()
    }

    // Telement: the switch keeps the user's last tap, which the account data may not have yet (TL-NTF-001)
    @Test
    fun `test the notification switch and its last tap`() = runTest {
        val sut = createUserPushStoreDataStore()
        assertThat(sut.getNotificationSwitch().first()).isEqualTo(NotificationSwitch(isOnHere = true, lastTap = null))
        val tapped = NotificationSwitch(isOnHere = false, lastTap = NotificationSwitch.Tap(time = 123, isTold = true))
        sut.updateNotificationSwitch { tapped }
        assertThat(sut.getNotificationSwitch().first()).isEqualTo(tapped)
        assertThat(sut.getNotificationEnabledForDevice().first()).isFalse()
        sut.updateNotificationSwitch { it.copy(lastTap = null) }
        assertThat(sut.getNotificationSwitch().first()).isEqualTo(NotificationSwitch(isOnHere = false, lastTap = null))
    }

    @Test
    fun `test the registered pusher`() = runTest {
        val sut = createUserPushStoreDataStore()
        assertThat(sut.getRegisteredPusher()).isNull()
        val pusher = RegisteredPusher(fingerprint = "aFingerprint", seenAt = 123, oldPushKeys = setOf("anOldKey"))
        sut.updateRegisteredPusher { pusher }
        assertThat(sut.getRegisteredPusher()).isEqualTo(pusher)
        sut.updateRegisteredPusher { it?.copy(oldPushKeys = emptySet()) }
        assertThat(sut.getRegisteredPusher()).isEqualTo(pusher.copy(oldPushKeys = emptySet()))
        // The homeserver has accepted none, but may have one
        sut.updateRegisteredPusher { RegisteredPusher(oldPushKeys = setOf("anOldKey")) }
        assertThat(sut.getRegisteredPusher()).isEqualTo(RegisteredPusher(fingerprint = "", seenAt = 0, oldPushKeys = setOf("anOldKey")))
        sut.updateRegisteredPusher { null }
        assertThat(sut.getRegisteredPusher()).isNull()
    }

    @Test
    fun `test useCompleteNotificationFormat`() = runTest {
        val sut = createUserPushStoreDataStore()
        assertThat(sut.useCompleteNotificationFormat()).isTrue()
    }

    @Test
    fun `test ignoreRegistrationError`() = runTest {
        val sut = createUserPushStoreDataStore()
        assertThat(sut.ignoreRegistrationError().first()).isFalse()
        sut.setIgnoreRegistrationError(true)
        assertThat(sut.ignoreRegistrationError().first()).isTrue()
        sut.setIgnoreRegistrationError(false)
        assertThat(sut.ignoreRegistrationError().first()).isFalse()
    }

    @Test
    fun `test reset`() = runTest {
        val sut = createUserPushStoreDataStore()
        sut.setPushProviderName("name")
        sut.setCurrentRegisteredPushKey("aKey")
        sut.updateNotificationSwitch { it.copy(isOnHere = false) }
        sut.setIgnoreRegistrationError(true)
        sut.updateRegisteredPusher { RegisteredPusher(fingerprint = "aFingerprint", seenAt = 123) }
        sut.reset()
        assertThat(sut.getRegisteredPusher()).isNull()
        assertThat(sut.getPushProviderName()).isNull()
        assertThat(sut.getCurrentRegisteredPushKey()).isNull()
        assertThat(sut.getNotificationEnabledForDevice().first()).isTrue()
        assertThat(sut.ignoreRegistrationError().first()).isFalse()
    }

    @Test
    fun `ensure a store is created per session`() = runTest {
        val sut1 = createUserPushStoreDataStore()
        sut1.setPushProviderName("name")
        val sut2 = createUserPushStoreDataStore(A_SESSION_ID_2)
        assertThat(sut1.getPushProviderName()).isEqualTo("name")
        assertThat(sut2.getPushProviderName()).isNull()
    }

    private fun createUserPushStoreDataStore(
        sessionId: SessionId = A_SESSION_ID,
    ) = UserPushStoreDataStore(
        context = InstrumentationRegistry.getInstrumentation().context,
        userId = sessionId,
        factory = FakePreferenceDataStoreFactory(),
    )
}
