/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush.telement

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.A_SECRET
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.push.test.FakePushService
import io.element.android.libraries.push.test.test.FakePushHandler
import io.element.android.libraries.pushproviders.api.Distributor
import io.element.android.libraries.pushproviders.api.PushProvider
import io.element.android.libraries.pushproviders.api.telement.ReceivedPush
import io.element.android.libraries.pushproviders.test.FakePushProvider
import io.element.android.libraries.pushstore.api.telement.RegisteredPusher
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStore
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStoreFactory
import io.element.android.libraries.pushstore.test.userpushstore.clientsecret.FakePushClientSecret
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import kotlinx.coroutines.test.runTest
import org.junit.Test

private const val HOUR = 60 * 60 * 1000L

class UnreadablePushesTest {
    private var registrations = 0
    private val clock = FakeSystemClock()
    private val userPushStore = FakeUserPushStore()
    private val looked = mutableListOf<ReceivedPush.Counts>()

    @Test
    fun `registers the account again, at most once an hour`() = runTest {
        val sut = createUnreadablePushes()

        repeat(3) { sut.onReceived(A_SECRET) }
        assertThat(registrations).isEqualTo(1)

        clock.epochMillisResult += HOUR + 1
        repeat(3) { sut.onReceived(A_SECRET) }
        assertThat(registrations).isEqualTo(2)

        // The clock was set back
        clock.epochMillisResult -= 2 * HOUR
        sut.onReceived(A_SECRET)
        assertThat(registrations).isEqualTo(3)
    }

    @Test
    fun `does nothing for an account that isn't there any more`() = runTest {
        createUnreadablePushes().onReceived("unknown")
        assertThat(registrations).isEqualTo(0)
    }

    @Test
    fun `missed messages are looked for when the registration has changed something or failed`() = runTest {
        for ((newFingerprint, mayHaveMissed) in listOf("aFingerprint" to false, "aNewFingerprint" to true, null to true)) {
            looked.clear()
            userPushStore.updateRegisteredPusher { RegisteredPusher(fingerprint = "aFingerprint") }
            val pushProvider = object : PushProvider by FakePushProvider() {
                // Asked for right before the registration
                override suspend fun getCurrentDistributor(sessionId: SessionId): Distributor {
                    if (newFingerprint != null) userPushStore.updateRegisteredPusher { RegisteredPusher(fingerprint = newFingerprint) }
                    return Distributor("aDistributor", "aDistributor")
                }
            }
            createUnreadablePushes(
                pushProvider = pushProvider,
                registrationResult = if (newFingerprint == null) Result.failure(AN_EXCEPTION) else Result.success(Unit),
            ).onReceived(A_SECRET)
            assertThat(looked).isEqualTo(if (mayHaveMissed) listOf(ReceivedPush.Counts(A_SECRET, unread = null)) else emptyList<ReceivedPush.Counts>())
        }
    }

    private fun createUnreadablePushes(
        pushProvider: PushProvider = FakePushProvider(),
        registrationResult: Result<Unit> = Result.success(Unit),
    ) = UnreadablePushes(
        pushClientSecret = FakePushClientSecret(getUserIdFromSecretResult = { if (it == A_SECRET) A_SESSION_ID else null }),
        matrixClientProvider = FakeMatrixClientProvider { Result.success(FakeMatrixClient()) },
        pushService = FakePushService(
            currentPushProvider = { pushProvider },
            registerWithLambda = { _, _, _ ->
                registrations++
                registrationResult
            },
        ),
        userPushStoreFactory = FakeUserPushStoreFactory { userPushStore },
        pushHandler = FakePushHandler(handleCountsResult = { counts, _ -> looked.add(counts) }),
        clock = clock,
    )
}
