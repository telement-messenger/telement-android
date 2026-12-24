/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.pushers.FakePushersService
import io.element.android.libraries.push.impl.BuildConfig
import io.element.android.libraries.pushstore.api.telement.RegisteredPusher
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStore
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStoreFactory
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import kotlinx.coroutines.test.runTest
import org.junit.Test

private const val DAY = 24 * 60 * 60 * 1000L
private const val NOW = 100 * DAY
private const val PUSH_KEY = "aPushKey"

class LostPusherTest {
    private val userPushStore = FakeUserPushStore()

    @Test
    fun `asks the homeserver once a day, and after an update`() = runTest {
        // Seen when, installed when, and whether that is a reason to ask
        val cases = listOf(
            Triple(NOW - DAY / 2, NOW - 2 * DAY, false),
            Triple(NOW - DAY - 1, NOW - 2 * DAY, true),
            Triple(NOW - 2, NOW - 1, true),
            // Installed while the clock was wrong
            Triple(NOW - DAY / 2, NOW + DAY, false),
            // The clock was set back
            Triple(NOW + 1, NOW - 2 * DAY, true),
        )
        for ((seenAt, installedAt, isAsked) in cases) {
            val hasHttpPusherResult = lambdaRecorder<String, String, Result<Boolean>> { _, _ -> Result.success(true) }
            aPusher(seenAt)

            assertThat(createLostPusher(installedAt).isLost(aClient(hasHttpPusherResult))).isFalse()

            if (isAsked) {
                hasHttpPusherResult.assertions().isCalledOnce().with(value(PUSH_KEY), value(BuildConfig.PUSHER_APP_ID))
                assertThat(userPushStore.getRegisteredPusher()?.seenAt).isEqualTo(NOW)
            } else {
                hasHttpPusherResult.assertions().isNeverCalled()
            }
        }
    }

    @Test
    fun `a pusher that the homeserver doesn't have is lost`() = runTest {
        aPusher(seenAt = 0)
        assertThat(createLostPusher().isLost(aClient { _, _ -> Result.success(false) })).isTrue()
    }

    @Test
    fun `without an answer nothing is lost, and it is asked again`() = runTest {
        aPusher(seenAt = 0)
        assertThat(createLostPusher().isLost(aClient { _, _ -> Result.failure(AN_EXCEPTION) })).isFalse()
        assertThat(userPushStore.getRegisteredPusher()?.seenAt).isEqualTo(0)
    }

    @Test
    fun `without a pusher there is nothing to ask`() = runTest {
        // The default pushers service fails the test when it is asked
        assertThat(createLostPusher().isLost(FakeMatrixClient())).isFalse()
        // From before this was stored: the next registration tells the homeserver anyway
        userPushStore.setCurrentRegisteredPushKey(PUSH_KEY)
        assertThat(createLostPusher().isLost(FakeMatrixClient())).isFalse()
    }

    private suspend fun aPusher(seenAt: Long) {
        userPushStore.setCurrentRegisteredPushKey(PUSH_KEY)
        userPushStore.updateRegisteredPusher { RegisteredPusher(fingerprint = "aFingerprint", seenAt = seenAt) }
    }

    private fun aClient(hasHttpPusherResult: (String, String) -> Result<Boolean>) = FakeMatrixClient(
        pushersService = FakePushersService(hasHttpPusherResult = hasHttpPusherResult),
    )

    private fun createLostPusher(installedAt: Long = NOW - 2 * DAY) = LostPusher(
        userPushStoreFactory = FakeUserPushStoreFactory { userPushStore },
        appInstallTime = { installedAt },
        clock = FakeSystemClock(epochMillisResult = NOW),
    )
}
