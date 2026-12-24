/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.libraries.pushproviders.firebase

import android.os.Bundle
import com.google.firebase.messaging.RemoteMessage
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID_2
import io.element.android.libraries.push.test.push.FakeFetchPushForegroundServiceManager
import io.element.android.libraries.push.test.test.FakePushHandler
import io.element.android.libraries.pushproviders.api.PushData
import io.element.android.libraries.pushproviders.api.PushHandler
import io.element.android.libraries.pushproviders.api.telement.ReceivedPush
import io.element.android.libraries.pushproviders.firebase.telement.DroppedPushes
import io.element.android.libraries.pushproviders.firebase.telement.FakeFirebasePushKeys
import io.element.android.libraries.pushproviders.firebase.telement.FirebasePushKeys
import io.element.android.libraries.pushproviders.firebase.telement.LostPushKeys
import io.element.android.libraries.pushproviders.test.telement.GatewayMessages
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStore
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStoreFactory
import io.element.android.libraries.pushstore.test.userpushstore.clientsecret.FakePushClientSecret
import io.element.android.libraries.sessionstorage.test.InMemorySessionStore
import io.element.android.libraries.sessionstorage.test.aSessionData
import io.element.android.services.toolbox.api.systemclock.SystemClock
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class VectorFirebaseMessagingServiceTest : RobolectricTest() {
    @Test
    fun `test receiving invalid data`() = runTest {
        val lambda = lambdaRecorder<String, String, Unit> { _, _ -> }
        val vectorFirebaseMessagingService = createVectorFirebaseMessagingService(
            firebaseNewInstallationIdHandler = FakeFirebaseNewInstallationIdHandler(handleResult = { emptyList() }),
            pushHandler = FakePushHandler(handleInvalidResult = lambda)
        )
        vectorFirebaseMessagingService.onMessageReceived(
            message = RemoteMessage(
                Bundle().apply {
                    putString("a", "A")
                    putString("b", "B")
                }
            )
        )
        runCurrent()
        lambda.assertions().isCalledOnce()
            .with(
                value(FirebaseConfig.NAME),
                value("a: 1 characters\nb: 1 characters"),
            )
    }

    @Test
    fun `test receiving valid data`() = runTest {
        val lambda = lambdaRecorder<PushData, String, Boolean> { _, _ -> true }
        val vectorFirebaseMessagingService = createVectorFirebaseMessagingService(
            pushHandler = FakePushHandler(handleResult = lambda)
        )
        vectorFirebaseMessagingService.onMessageReceived(
            message = RemoteMessage(
                Bundle().apply {
                    putString("c", GatewayMessages.EVENT_WITHOUT_UNREAD)
                },
            )
        )
        advanceUntilIdle()
        lambda.assertions()
            .isCalledOnce()
            .with(
                value(PushData(AN_EVENT_ID, A_ROOM_ID, null, GatewayMessages.CLIENT_SECRET)),
                value(FirebaseConfig.NAME)
            )
    }

    // Telement: a push may have only the unread count (TL-NTF-016)
    @Test
    fun `test receiving only counts`() = runTest {
        val lambda = lambdaRecorder<ReceivedPush.Counts, String, Unit> { _, _ -> }
        val unlockLambda = lambdaRecorder<Boolean> { true }
        val vectorFirebaseMessagingService = createVectorFirebaseMessagingService(
            pushHandler = FakePushHandler(handleCountsResult = lambda),
            pushHandlingWakeLock = FakeFetchPushForegroundServiceManager(
                lock = { true },
                unlock = unlockLambda
            )
        )
        vectorFirebaseMessagingService.onMessageReceived(
            message = RemoteMessage(
                Bundle().apply {
                    putString("c", GatewayMessages.COUNTS)
                    putString("google.priority", "high")
                },
            )
        )
        advanceUntilIdle()
        lambda.assertions()
            .isCalledOnce()
            .with(
                value(ReceivedPush.Counts(clientSecret = GatewayMessages.CLIENT_SECRET, unread = 0)),
                value(FirebaseConfig.NAME)
            )
        unlockLambda.assertions().isCalledOnce()
    }

    @Test
    fun `test pushHandler returning true locks and does not unlock the wakelock so it continues running`() = runTest {
        val lockLambda = lambdaRecorder<Boolean> { true }
        val unlockLambda = lambdaRecorder<Boolean> { true }
        val vectorFirebaseMessagingService = createVectorFirebaseMessagingService(
            pushHandler = FakePushHandler(handleResult = { _, _ -> true }),
            pushHandlingWakeLock = FakeFetchPushForegroundServiceManager(
                lock = lockLambda,
                unlock = unlockLambda
            )
        )
        vectorFirebaseMessagingService.onMessageReceived(
            message = RemoteMessage(
                Bundle().apply {
                    putString("c", GatewayMessages.EVENT_WITHOUT_UNREAD)
                    putString("google.priority", "high")
                },
            )
        )

        // The wakelock should be locked but not unlocked
        lockLambda.assertions().isCalledOnce()
        unlockLambda.assertions().isNeverCalled()

        advanceUntilIdle()

        // After handling the push, the wakelock should still not be unlocked
        unlockLambda.assertions().isNeverCalled()
    }

    @Test
    fun `test pushHandler returning false locks and unlocks the wakelock early`() = runTest {
        val lockLambda = lambdaRecorder<Boolean> { true }
        val unlockLambda = lambdaRecorder<Boolean> { true }
        val vectorFirebaseMessagingService = createVectorFirebaseMessagingService(
            pushHandler = FakePushHandler(handleResult = { _, _ -> false }),
            pushHandlingWakeLock = FakeFetchPushForegroundServiceManager(
                lock = lockLambda,
                unlock = unlockLambda
            )
        )
        vectorFirebaseMessagingService.onMessageReceived(
            message = RemoteMessage(
                Bundle().apply {
                    putString("c", GatewayMessages.EVENT_WITHOUT_UNREAD)
                    putString("google.priority", "high")
                },
            )
        )

        // The wakelock should be locked but not unlocked
        lockLambda.assertions().isCalledOnce()
        unlockLambda.assertions().isNeverCalled()

        advanceUntilIdle()

        // After handling the push, the wakelock should be unlocked
        unlockLambda.assertions().isCalledOnce()
    }

    @Test
    fun `test pushHandler with a remote message with normal priority won't lock the wakelock`() = runTest {
        val lockLambda = lambdaRecorder<Boolean> { true }
        val unlockLambda = lambdaRecorder<Boolean> { true }
        val vectorFirebaseMessagingService = createVectorFirebaseMessagingService(
            pushHandler = FakePushHandler(handleResult = { _, _ -> false }),
            pushHandlingWakeLock = FakeFetchPushForegroundServiceManager(
                lock = lockLambda,
                unlock = unlockLambda
            )
        )
        vectorFirebaseMessagingService.onMessageReceived(
            message = RemoteMessage(
                Bundle().apply {
                    putString("c", GatewayMessages.EVENT_WITHOUT_UNREAD)
                    putString("google.priority", "normal")
                },
            )
        )

        // The wakelock should not be locked
        lockLambda.assertions().isNeverCalled()
        unlockLambda.assertions().isNeverCalled()
    }

    @Test
    fun `test a message that can't be read registers the pushers again, at most once an hour`() = runTest {
        // The homeservers may have other keys than this device, also when it has some
        for (firebasePushKeys in listOf(FakeFirebasePushKeys(keys = null), FakeFirebasePushKeys())) {
            // The other accounts' homeservers had the right keys
            val registerLambda = lambdaRecorder<String, List<SessionId>> { listOf(A_SESSION_ID) }
            val handleCountsResult = lambdaRecorder<ReceivedPush.Counts, String, Unit> { _, _ -> }
            val clock = FakeSystemClock()
            val vectorFirebaseMessagingService = createVectorFirebaseMessagingService(
                firebaseNewInstallationIdHandler = FakeFirebaseNewInstallationIdHandler(handleResult = registerLambda),
                pushHandler = FakePushHandler(handleInvalidResult = { _, _ -> }, handleCountsResult = handleCountsResult),
                firebasePushKeys = firebasePushKeys,
                clock = clock,
            )
            val message = RemoteMessage(Bundle().apply { putString("c", GatewayMessages.EVENT.drop(4)) })

            repeat(2) { vectorFirebaseMessagingService.onMessageReceived(message) }
            advanceUntilIdle()
            registerLambda.assertions().isCalledOnce().with(value("anInstallationId"))
            handleCountsResult.assertions()
                .isCalledOnce()
                .with(value(ReceivedPush.Counts(clientSecret = "secret of $A_SESSION_ID", unread = null)), value(FirebaseConfig.NAME))

            clock.epochMillisResult += 60 * 60 * 1000 + 1
            repeat(2) { vectorFirebaseMessagingService.onMessageReceived(message) }
            advanceUntilIdle()
            registerLambda.assertions().isCalledExactly(2)
        }
    }

    @Test
    fun `test dropped messages have all sessions with Firebase look for what was read or missed`() = runTest {
        val pushProviderNames = mapOf(A_SESSION_ID to FirebaseConfig.NAME, A_SESSION_ID_2 to "Other")
        val handleCountsResult = lambdaRecorder<ReceivedPush.Counts, String, Unit> { _, _ -> }
        val vectorFirebaseMessagingService = createVectorFirebaseMessagingService()
        vectorFirebaseMessagingService.droppedPushes = DroppedPushes(
            sessionStore = InMemorySessionStore(initialList = pushProviderNames.keys.map { aSessionData(it.value) }),
            userPushStoreFactory = FakeUserPushStoreFactory { FakeUserPushStore(pushProviderName = pushProviderNames[it]) },
            pushClientSecret = FakePushClientSecret(getSecretForUserResult = { "secret of $it" }),
            pushHandler = FakePushHandler(handleCountsResult = handleCountsResult),
        )
        vectorFirebaseMessagingService.onDeletedMessages()
        advanceUntilIdle()
        handleCountsResult.assertions()
            .isCalledOnce()
            .with(value(ReceivedPush.Counts(clientSecret = "secret of $A_SESSION_ID", unread = null)), value(FirebaseConfig.NAME))
    }

    @Test
    fun `test new token is forwarded to the handler`() = runTest {
        val lambda = lambdaRecorder<String, List<SessionId>> { emptyList() }
        val vectorFirebaseMessagingService = createVectorFirebaseMessagingService(
            firebaseNewInstallationIdHandler = FakeFirebaseNewInstallationIdHandler(handleResult = lambda)
        )
        vectorFirebaseMessagingService.onRegistered("installationId")
        advanceUntilIdle()
        lambda.assertions()
            .isCalledOnce()
            .with(value("installationId"))
    }

    private fun TestScope.createVectorFirebaseMessagingService(
        firebaseNewInstallationIdHandler: FirebaseNewInstallationIdHandler = FakeFirebaseNewInstallationIdHandler(),
        pushHandler: PushHandler = FakePushHandler(),
        pushHandlingWakeLock: FakeFetchPushForegroundServiceManager = FakeFetchPushForegroundServiceManager(),
        firebasePushKeys: FirebasePushKeys = FakeFirebasePushKeys(),
        clock: SystemClock = FakeSystemClock(),
    ): VectorFirebaseMessagingService {
        return VectorFirebaseMessagingService().apply {
            this.firebaseNewInstallationIdHandler = firebaseNewInstallationIdHandler
            this.pushParser = FirebasePushParser(firebasePushKeys)
            this.pushHandler = pushHandler
            this.coroutineScope = this@createVectorFirebaseMessagingService
            this.fetchPushForegroundServiceManager = pushHandlingWakeLock
            this.lostPushKeys = LostPushKeys(InMemoryFirebaseStore("anInstallationId"), firebaseNewInstallationIdHandler, clock)
            this.droppedPushes = DroppedPushes(
                sessionStore = InMemorySessionStore(),
                userPushStoreFactory = FakeUserPushStoreFactory(),
                pushClientSecret = FakePushClientSecret(getSecretForUserResult = { "secret of $it" }),
                pushHandler = pushHandler,
            )
        }
    }
}
