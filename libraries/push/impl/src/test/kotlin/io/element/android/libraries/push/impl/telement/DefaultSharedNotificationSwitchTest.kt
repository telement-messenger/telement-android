/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.libraries.push.impl.telement

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.accountdata.test.FakeGlobalAccountData
import dev.hloth.telement.libraries.wire.LocalNotificationSettings
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.test.A_DEVICE_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.libraries.push.test.FakePushService
import io.element.android.libraries.pushstore.api.telement.NotificationSwitch
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStore
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStoreFactory
import io.element.android.services.toolbox.test.systemclock.A_FAKE_TIMESTAMP
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Test

private val A_TYPE = LocalNotificationSettings.accountDataType(A_DEVICE_ID.value)
private const val ON = """{"is_silenced":false}"""
private const val OFF = """{"is_silenced":true}"""

/** The rows of the notification switch's states: taps here, changes from elsewhere, starts and answers that don't come. */
class DefaultSharedNotificationSwitchTest {
    private val userPushStore = FakeUserPushStore()
    private val roomListService = FakeRoomListService()
    private val clock = FakeSystemClock()
    private var registrations = 0
    private var retries = 0

    /** What the homeserver answers when it is asked, if not the account data as it was synced. */
    private var newestSettings: String? = null

    @Test
    fun `a new session tells the others whether it notifies, once it has synced`() = runTest {
        for (isOn in listOf(true, false)) {
            userPushStore.updateNotificationSwitch { NotificationSwitch(isOnHere = isOn) }
            val accountData = FakeGlobalAccountData()
            val job = backgroundScope.launch { createSwitch(accountData).follow() }
            runCurrent()
            assertThat(accountData.contents).isEmpty()

            sync()
            assertThat(accountData.contents[A_TYPE].toString()).isEqualTo(if (isOn) ON else OFF)
            job.cancel()
            roomListService.postState(RoomListService.State.Idle)
        }
        assertThat(registrations).isEqualTo(0)
    }

    @Test
    fun `a tap counts at once and is told, with what else is in the settings`() = runTest {
        val accountData = FakeGlobalAccountData(A_TYPE to """{"is_silenced":false,"other":1}""")
        val switch = createSwitch(accountData)

        switch.isOn.test {
            assertThat(awaitItem()).isTrue()
            switch.set(false)
            runCurrent()
            assertThat(awaitItem()).isFalse()
        }
        assertThat(accountData.contents[A_TYPE].toString()).isEqualTo("""{"is_silenced":true,"other":1}""")
    }

    @Test
    fun `quick taps end as the last one`() = runTest {
        val accountData = FakeGlobalAccountData(A_TYPE to ON)
        val switch = createSwitch(accountData)

        for (isOn in listOf(false, true, false)) {
            launch { switch.set(isOn) }
        }
        runCurrent()

        assertThat(switch.isOn.first()).isFalse()
        assertThat(accountData.contents[A_TYPE].toString()).isEqualTo(OFF)
    }

    @Test
    fun `a tap that couldn't be told counts after a start too, and is told once there is a sync`() = runTest {
        for (isOn in listOf(true, false)) {
            userPushStore.updateNotificationSwitch { NotificationSwitch(isOnHere = !isOn) }
            val accountData = FakeGlobalAccountData(A_TYPE to if (isOn) OFF else ON)
            accountData.updateFailure = IllegalStateException("Offline")
            createSwitch(accountData).set(isOn)
            runCurrent()

            val switch = createSwitch(accountData)
            assertThat(switch.isOn.first()).isEqualTo(isOn)

            accountData.updateFailure = null
            val job = backgroundScope.launch { switch.follow() }
            sync()
            assertThat(accountData.contents[A_TYPE].toString()).isEqualTo(if (isOn) ON else OFF)
            assertThat(switch.isOn.first()).isEqualTo(isOn)
            job.cancel()
            roomListService.postState(RoomListService.State.Idle)
        }
    }

    @Test
    fun `an on that couldn't be told outlasts the off before it, which only the homeserver has`() = runTest {
        val accountData = FakeGlobalAccountData(A_TYPE to ON)
        accountData.updateFailure = IllegalStateException("No answer")
        val switch = createSwitch(accountData)
        backgroundScope.launch { switch.follow() }
        switch.set(false)
        switch.set(true)
        // The settings here still say on, as before the off
        sync()
        accountData.givenContent(A_TYPE, settings(isSilenced = true))
        runCurrent()
        assertThat(switch.isOn.first()).isTrue()

        accountData.updateFailure = null
        roomListService.postState(RoomListService.State.Idle)
        sync()
        assertThat(accountData.contents[A_TYPE].toString()).isEqualTo(ON)
        assertThat(switch.isOn.first()).isTrue()
    }

    @Test
    fun `each start of the sync tries a failed registration of the pusher again`() = runTest {
        backgroundScope.launch { createSwitch(FakeGlobalAccountData(A_TYPE to ON)).follow() }
        sync()
        assertThat(retries).isEqualTo(1)

        roomListService.postState(RoomListService.State.Idle)
        sync()
        assertThat(retries).isEqualTo(2)
    }

    @Test
    fun `when another device turns notifications off, the pusher and the switch here stay for when they are back on`() = runTest {
        val accountData = FakeGlobalAccountData(A_TYPE to ON)
        val switch = createSwitch(accountData)
        backgroundScope.launch { switch.follow() }
        sync()

        accountData.givenContent(A_TYPE, settings(isSilenced = true))
        runCurrent()

        assertThat(switch.isOn.first()).isFalse()
        assertThat(userPushStore.getNotificationSwitch().first().isOnHere).isTrue()
        assertThat(accountData.contents[A_TYPE].toString()).isEqualTo(OFF)
    }

    @Test
    fun `when another device turns notifications on that were turned off here, the pusher is registered again`() = runTest {
        val accountData = FakeGlobalAccountData(A_TYPE to ON)
        val switch = createSwitch(accountData)
        backgroundScope.launch { switch.follow() }
        sync()
        switch.set(false)
        runCurrent()
        assertThat(registrations).isEqualTo(0)

        accountData.givenContent(A_TYPE, settings(isSilenced = false))
        runCurrent()

        assertThat(switch.isOn.first()).isTrue()
        assertThat(userPushStore.getNotificationSwitch().first().isOnHere).isTrue()
        assertThat(registrations).isEqualTo(1)
    }

    @Test
    fun `what another device sets right after a tap counts at the next look, but not what is older than the tap`() = runTest {
        val accountData = FakeGlobalAccountData(A_TYPE to ON)
        val switch = createSwitch(accountData)
        userPushStore.updateNotificationSwitch { NotificationSwitch(isOnHere = false, lastTap = NotificationSwitch.Tap(A_FAKE_TIMESTAMP, isTold = true)) }

        // The sync hasn't brought the tap yet
        newestSettings = OFF
        val job = backgroundScope.launch { switch.follow() }
        sync()
        assertThat(switch.isOn.first()).isFalse()
        assertThat(registrations).isEqualTo(0)
        job.cancel()

        // No look saw the tap before the other device was later
        newestSettings = ON
        backgroundScope.launch { switch.follow() }
        sync()
        assertThat(switch.isOn.first()).isTrue()
        assertThat(userPushStore.getNotificationSwitch().first()).isEqualTo(NotificationSwitch(isOnHere = true, lastTap = null))
        assertThat(registrations).isEqualTo(1)
    }

    @Test
    fun `where the account data can't be written, the switch still works here`() = runTest {
        val accountData = FakeGlobalAccountData()
        accountData.updateFailure = IllegalStateException("Blocked")
        val switch = createSwitch(accountData)
        backgroundScope.launch { switch.follow() }
        sync()

        switch.set(false)
        runCurrent()
        assertThat(switch.isOn.first()).isFalse()
        switch.set(true)
        runCurrent()
        assertThat(switch.isOn.first()).isTrue()
    }

    private suspend fun TestScope.sync() {
        runCurrent()
        roomListService.postState(RoomListService.State.Running)
        runCurrent()
    }

    private fun settings(isSilenced: Boolean) = LocalNotificationSettings.withSilenced(JsonObject(emptyMap()), isSilenced)

    private fun TestScope.createSwitch(accountData: FakeGlobalAccountData) = DefaultSharedNotificationSwitch(
        matrixClient = FakeMatrixClient(
            roomListService = roomListService,
            fetchAccountDataLambda = { Result.success(newestSettings ?: accountData.contents[it]?.toString()) },
        ),
        globalAccountData = accountData,
        pushService = FakePushService(
            ensurePusherIsRegisteredResult = {
                registrations++
                Result.success(Unit)
            },
            retryFailedRegistrationResult = { retries++ },
        ),
        userPushStoreFactory = FakeUserPushStoreFactory { userPushStore },
        clock = clock,
        sessionCoroutineScope = backgroundScope,
    )
}
