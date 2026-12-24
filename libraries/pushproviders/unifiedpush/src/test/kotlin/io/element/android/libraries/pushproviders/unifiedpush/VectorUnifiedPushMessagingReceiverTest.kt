/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.libraries.pushproviders.unifiedpush

import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.pushcrypto.PushKeySet
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SECRET
import io.element.android.libraries.push.test.push.FakeFetchPushForegroundServiceManager
import io.element.android.libraries.push.test.test.FakePushHandler
import io.element.android.libraries.pushproviders.api.PushData
import io.element.android.libraries.pushproviders.api.PushHandler
import io.element.android.libraries.pushproviders.api.telement.ReceivedPush
import io.element.android.libraries.pushproviders.test.aPushKeySet
import io.element.android.libraries.pushproviders.test.telement.GatewayMessages
import io.element.android.libraries.pushproviders.unifiedpush.registration.EndpointRegistrationHandler
import io.element.android.libraries.pushproviders.unifiedpush.registration.RegistrationResult
import io.element.android.libraries.pushproviders.unifiedpush.telement.FakeUnifiedPushKeys
import io.element.android.libraries.pushproviders.unifiedpush.telement.RegistrationRefused
import io.element.android.libraries.pushproviders.unifiedpush.telement.UnifiedPushKeys
import io.element.android.tests.testutils.lambda.lambdaError
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.data.PublicKeySet
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage

class VectorUnifiedPushMessagingReceiverTest : RobolectricTest() {
    @Test
    fun `onReceive does the binding`() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().context
        val vectorUnifiedPushMessagingReceiver = VectorUnifiedPushMessagingReceiver()
        // The binding is not found in the test env.
        assertThrows(IllegalStateException::class.java) {
            vectorUnifiedPushMessagingReceiver.onReceive(context, Intent())
        }
    }

    @Test
    fun `onUnregistered invokes the removedGatewayHandler`() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().context
        val handleResult = lambdaRecorder<String, Result<Unit>> {
            Result.success(Unit)
        }
        val vectorUnifiedPushMessagingReceiver = createVectorUnifiedPushMessagingReceiver(
            removedGatewayHandler = UnifiedPushRemovedGatewayHandler { handleResult(it) },
        )
        vectorUnifiedPushMessagingReceiver.onUnregistered(context, A_SECRET)
        advanceUntilIdle()
        handleResult.assertions().isCalledOnce().with(value(A_SECRET))
    }

    @Test
    fun `onRegistrationFailed passes the reason on`() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().context
        val endpointRegistrationHandler = EndpointRegistrationHandler()
        val vectorUnifiedPushMessagingReceiver = createVectorUnifiedPushMessagingReceiver(
            endpointRegistrationHandler = endpointRegistrationHandler,
        )
        endpointRegistrationHandler.state.test {
            vectorUnifiedPushMessagingReceiver.onRegistrationFailed(context, FailedReason.NETWORK, A_SECRET)
            advanceUntilIdle()
            val registration = awaitItem()
            assertThat(registration.clientSecret).isEqualTo(A_SECRET)
            assertThat((registration.result.exceptionOrNull() as RegistrationRefused).reason).isEqualTo(FailedReason.NETWORK)
        }
    }

    @Test
    fun `onMessage valid invokes the push handler`() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().context
        val pushHandlerResult = lambdaRecorder<PushData, String, Boolean> { _, _ -> true }
        val vectorUnifiedPushMessagingReceiver = createVectorUnifiedPushMessagingReceiver(
            pushHandler = FakePushHandler(
                handleResult = pushHandlerResult
            ),
        )
        vectorUnifiedPushMessagingReceiver.onMessage(context, aPushMessage(), A_SECRET)
        advanceUntilIdle()
        pushHandlerResult.assertions()
            .isCalledOnce()
            .with(
                value(
                    PushData(
                        eventId = AN_EVENT_ID,
                        roomId = A_ROOM_ID,
                        unread = 1,
                        clientSecret = A_SECRET
                    )
                ),
                value(
                    UnifiedPushConfig.NAME + " - " + A_SECRET
                )
            )
    }

    @Test
    fun `pushHandler returning true locks the wake lock but does not unlock it so it continues to run`() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().context
        val pushHandlerResult = lambdaRecorder<PushData, String, Boolean> { _, _ -> true }
        val lockLambda = lambdaRecorder<Boolean> { true }
        val unlockLambda = lambdaRecorder<Boolean> { true }
        val vectorUnifiedPushMessagingReceiver = createVectorUnifiedPushMessagingReceiver(
            pushHandler = FakePushHandler(
                handleResult = pushHandlerResult
            ),
            pushHandlingWakeLock = FakeFetchPushForegroundServiceManager(
                lock = lockLambda,
                unlock = unlockLambda,
            ),
        )
        vectorUnifiedPushMessagingReceiver.onMessage(context, aPushMessage(), A_SECRET)

        // The wakelock should be locked but not unlocked, so it should continue to run
        lockLambda.assertions().isCalledOnce()
        unlockLambda.assertions().isNeverCalled()

        advanceUntilIdle()

        // After waiting for any possible timeout, the lock is still locked
        unlockLambda.assertions().isNeverCalled()
    }

    @Test
    fun `pushHandler returning false locks and unlocks the wakelock early`() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().context
        val pushHandlerResult = lambdaRecorder<PushData, String, Boolean> { _, _ -> false }
        val lockLambda = lambdaRecorder<Boolean> { true }
        val unlockLambda = lambdaRecorder<Boolean> { true }
        val vectorUnifiedPushMessagingReceiver = createVectorUnifiedPushMessagingReceiver(
            pushHandler = FakePushHandler(
                handleResult = pushHandlerResult
            ),
            pushHandlingWakeLock = FakeFetchPushForegroundServiceManager(
                lock = lockLambda,
                unlock = unlockLambda,
            ),
        )
        vectorUnifiedPushMessagingReceiver.onMessage(context, aPushMessage(), A_SECRET)

        // The wakelock should be locked but not unlocked, so it should continue to run
        lockLambda.assertions().isCalledOnce()
        unlockLambda.assertions().isNeverCalled()

        advanceUntilIdle()

        // After waiting for a bit, the lock should have been unlocked since the handler returned false
        unlockLambda.assertions().isCalledOnce()
    }

    // Telement: a push may have only the unread count (TL-NTF-016)
    @Test
    fun `onMessage with only counts invokes the push handler counts method and lets the device sleep`() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().context
        val handleCountsResult = lambdaRecorder<ReceivedPush.Counts, String, Unit> { _, _ -> }
        val unlockLambda = lambdaRecorder<Boolean> { true }
        val vectorUnifiedPushMessagingReceiver = createVectorUnifiedPushMessagingReceiver(
            pushHandler = FakePushHandler(
                handleCountsResult = handleCountsResult,
            ),
            pushHandlingWakeLock = FakeFetchPushForegroundServiceManager(
                lock = { true },
                unlock = unlockLambda,
            ),
        )
        vectorUnifiedPushMessagingReceiver.onMessage(context, aPushMessage("""{"notification":{"id":"","counts":{"unread":0}}}"""), A_SECRET)
        advanceUntilIdle()
        handleCountsResult.assertions()
            .isCalledOnce()
            .with(value(ReceivedPush.Counts(clientSecret = A_SECRET, unread = 0)), value(UnifiedPushConfig.NAME + " - " + A_SECRET))
        unlockLambda.assertions().isCalledOnce()
    }

    @Test
    fun `onMessage invalid invokes the push handler invalid method`() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().context
        val handleInvalidResult = lambdaRecorder<String, String, Unit> { _, _ -> }
        val vectorUnifiedPushMessagingReceiver = createVectorUnifiedPushMessagingReceiver(
            pushHandler = FakePushHandler(
                handleInvalidResult = handleInvalidResult,
            ),
        )
        vectorUnifiedPushMessagingReceiver.onMessage(context, aPushMessage("secret"), A_SECRET)
        advanceUntilIdle()
        handleInvalidResult.assertions().isCalledOnce().with(value(UnifiedPushConfig.NAME + " - " + A_SECRET), value("6 bytes, decrypted: false"))
    }

    @Test
    fun `onMessage decrypted invokes the push handler of its own session only`() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().context
        val message = aPushMessage(
            data = checkNotNull(GatewayMessages.phone().decrypt(GatewayMessages.decode(GatewayMessages.EVENT))).decodeToString(),
            decrypted = true,
        )
        val handleResult = lambdaRecorder<PushData, String, Boolean> { _, _ -> true }
        val handleInvalidResult = lambdaRecorder<String, String, Unit> { _, _ -> }
        val vectorUnifiedPushMessagingReceiver = createVectorUnifiedPushMessagingReceiver(
            pushHandler = FakePushHandler(handleResult = handleResult, handleInvalidResult = handleInvalidResult),
        )
        vectorUnifiedPushMessagingReceiver.onMessage(context, message, A_SECRET)
        advanceUntilIdle()
        handleResult.assertions().isNeverCalled()
        handleInvalidResult.assertions().isCalledOnce()

        vectorUnifiedPushMessagingReceiver.onMessage(context, message, GatewayMessages.CLIENT_SECRET)
        advanceUntilIdle()
        val pushData = PushData(eventId = AN_EVENT_ID, roomId = A_ROOM_ID, unread = 3, clientSecret = GatewayMessages.CLIENT_SECRET)
        handleResult.assertions().isCalledOnce().with(value(pushData), value(UnifiedPushConfig.NAME + " - " + GatewayMessages.CLIENT_SECRET))
    }

    @Test
    fun `onNewEndpoint run the expected tasks`() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().context
        val storePushGatewayResult = lambdaRecorder<String, String?, Unit> { _, _ -> }
        val storeUpEndpointResult = lambdaRecorder<String, String?, Unit> { _, _ -> }
        val unifiedPushStore = FakeUnifiedPushStore(
            storePushGatewayResult = storePushGatewayResult,
            storeUpEndpointResult = storeUpEndpointResult,
        )
        val endpointRegistrationHandler = EndpointRegistrationHandler()
        val handleResult = lambdaRecorder<String, String, String, PushKeySet, Result<Unit>> { _, _, _, _ -> Result.success(Unit) }
        val unifiedPushNewGatewayHandler = FakeUnifiedPushNewGatewayHandler(
            handleResult = handleResult
        )
        val vectorUnifiedPushMessagingReceiver = createVectorUnifiedPushMessagingReceiver(
            unifiedPushStore = unifiedPushStore,
            unifiedPushGatewayResolver = FakeUnifiedPushGatewayResolver(
                getGatewayResult = { UnifiedPushGatewayResolverResult.Success("aGateway") }
            ),
            unifiedPushGatewayUrlResolver = FakeUnifiedPushGatewayUrlResolver(
                resolveResult = { _, _ -> "aGatewayUrl" }
            ),
            endpointRegistrationHandler = endpointRegistrationHandler,
            unifiedPushNewGatewayHandler = unifiedPushNewGatewayHandler,
        )
        endpointRegistrationHandler.state.test {
            vectorUnifiedPushMessagingReceiver.onNewEndpoint(context, aPushEndpoint("anEndpoint"), A_SECRET)
            advanceUntilIdle()
            assertThat(awaitItem()).isEqualTo(
                RegistrationResult(
                    clientSecret = A_SECRET,
                    result = Result.success(Unit)
                )
            )
        }
        storePushGatewayResult.assertions()
            .isCalledOnce()
            .with(value(A_SECRET), value("aGatewayUrl"))
        storeUpEndpointResult.assertions()
            .isCalledOnce()
            .with(value(A_SECRET), value("anEndpoint"))
        handleResult.assertions()
            .isCalledOnce()
            .with(value("anEndpoint"), value("aGatewayUrl"), value(A_SECRET), value(aPushKeySet()))
    }

    // Only this device can read its pushes (TL-NTF-016)
    @Test
    fun `onNewEndpoint makes new keys when the old ones can't be read`() = runTest {
        val newKeys = aPushKeySet(p256dh = "aNewPublicKey")
        val handleResult = lambdaRecorder<String, String, String, PushKeySet, Result<Unit>> { _, _, _, _ -> Result.success(Unit) }
        val result = registrationWithoutKeys(
            unifiedPushKeys = FakeUnifiedPushKeys(renewResult = { newKeys }),
            unifiedPushNewGatewayHandler = FakeUnifiedPushNewGatewayHandler(handleResult = handleResult),
        )
        assertThat(result.isSuccess).isTrue()
        handleResult.assertions().isCalledOnce().with(value("anEndpoint"), value("aGatewayUrl"), value(A_SECRET), value(newKeys))
    }

    @Test
    fun `onNewEndpoint registers no pusher without keys`() = runTest {
        // The default handler fails the test when it is asked to register one
        val result = registrationWithoutKeys(unifiedPushKeys = FakeUnifiedPushKeys(renewResult = { null }))
        assertThat(result.isFailure).isTrue()
    }

    private suspend fun TestScope.registrationWithoutKeys(
        unifiedPushKeys: UnifiedPushKeys,
        unifiedPushNewGatewayHandler: UnifiedPushNewGatewayHandler = FakeUnifiedPushNewGatewayHandler(),
    ): Result<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().context
        val endpointRegistrationHandler = EndpointRegistrationHandler()
        val vectorUnifiedPushMessagingReceiver = createVectorUnifiedPushMessagingReceiver(
            unifiedPushStore = FakeUnifiedPushStore(
                getEndpointResult = { null },
                storePushGatewayResult = { _, _ -> },
                storeUpEndpointResult = { _, _ -> },
            ),
            unifiedPushGatewayResolver = FakeUnifiedPushGatewayResolver(getGatewayResult = { UnifiedPushGatewayResolverResult.NoMatrixGateway }),
            unifiedPushGatewayUrlResolver = FakeUnifiedPushGatewayUrlResolver(resolveResult = { _, _ -> "aGatewayUrl" }),
            unifiedPushNewGatewayHandler = unifiedPushNewGatewayHandler,
            endpointRegistrationHandler = endpointRegistrationHandler,
            unifiedPushKeys = unifiedPushKeys,
        )
        var result: Result<Unit>? = null
        endpointRegistrationHandler.state.test {
            vectorUnifiedPushMessagingReceiver.onNewEndpoint(context, aPushEndpoint(pubKeySet = null), A_SECRET)
            advanceUntilIdle()
            result = awaitItem().result
        }
        return checkNotNull(result)
    }

    @Test
    fun `onNewEndpoint, if registration fails and the homeserver has another endpoint, a run in the background tries again`() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().context
        for ((lastEndpoint, isTriedAgain) in listOf(null to false, "anEndpoint" to false, "aReplacedEndpoint" to true)) {
            val handleCountsResult = lambdaRecorder<ReceivedPush.Counts, String, Unit> { _, _ -> }
            createVectorUnifiedPushMessagingReceiver(
                pushHandler = FakePushHandler(handleCountsResult = handleCountsResult),
                unifiedPushStore = FakeUnifiedPushStore(getEndpointResult = { lastEndpoint }, storePushGatewayResult = { _, _ -> }),
                unifiedPushGatewayResolver = FakeUnifiedPushGatewayResolver(getGatewayResult = { UnifiedPushGatewayResolverResult.NoMatrixGateway }),
                unifiedPushGatewayUrlResolver = FakeUnifiedPushGatewayUrlResolver(resolveResult = { _, _ -> "aGatewayUrl" }),
                unifiedPushNewGatewayHandler = FakeUnifiedPushNewGatewayHandler(handleResult = { _, _, _, _ -> Result.failure(AN_EXCEPTION) }),
            ).onNewEndpoint(context, aPushEndpoint("anEndpoint"), A_SECRET)
            advanceUntilIdle()
            if (isTriedAgain) {
                handleCountsResult.assertions().isCalledOnce()
                    .with(value(ReceivedPush.Counts(A_SECRET, unread = null)), value(UnifiedPushConfig.NAME + " - " + A_SECRET))
            } else {
                handleCountsResult.assertions().isNeverCalled()
            }
        }
    }

    @Test
    fun `onNewEndpoint, if registration fails, the endpoint should not be stored`() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().context
        val storePushGatewayResult = lambdaRecorder<String, String?, Unit> { _, _ -> }
        val storeUpEndpointResult = lambdaRecorder<String, String?, Unit> { _, _ -> }
        val unifiedPushStore = FakeUnifiedPushStore(
            getEndpointResult = { null },
            storePushGatewayResult = storePushGatewayResult,
            storeUpEndpointResult = storeUpEndpointResult,
        )
        val endpointRegistrationHandler = EndpointRegistrationHandler()
        val handleResult = lambdaRecorder<String, String, String, PushKeySet, Result<Unit>> { _, _, _, _ -> Result.failure(AN_EXCEPTION) }
        val unifiedPushNewGatewayHandler = FakeUnifiedPushNewGatewayHandler(
            handleResult = handleResult
        )
        val vectorUnifiedPushMessagingReceiver = createVectorUnifiedPushMessagingReceiver(
            unifiedPushStore = unifiedPushStore,
            unifiedPushGatewayResolver = FakeUnifiedPushGatewayResolver(
                getGatewayResult = { UnifiedPushGatewayResolverResult.Success("aGateway") }
            ),
            unifiedPushGatewayUrlResolver = FakeUnifiedPushGatewayUrlResolver(
                resolveResult = { _, _ -> "aGatewayUrl" }
            ),
            endpointRegistrationHandler = endpointRegistrationHandler,
            unifiedPushNewGatewayHandler = unifiedPushNewGatewayHandler,
        )
        endpointRegistrationHandler.state.test {
            vectorUnifiedPushMessagingReceiver.onNewEndpoint(context, aPushEndpoint(), A_SECRET)
            advanceUntilIdle()
            assertThat(awaitItem()).isEqualTo(
                RegistrationResult(
                    clientSecret = A_SECRET,
                    result = Result.failure(AN_EXCEPTION)
                )
            )
        }
        storePushGatewayResult.assertions()
            .isCalledOnce()
            .with(value(A_SECRET), value("aGatewayUrl"))
        storeUpEndpointResult.assertions()
            .isNeverCalled()
    }

    private fun TestScope.createVectorUnifiedPushMessagingReceiver(
        unifiedPushParser: UnifiedPushParser = createUnifiedPushParser(),
        pushHandler: PushHandler = FakePushHandler(),
        unifiedPushStore: UnifiedPushStore = FakeUnifiedPushStore(),
        unifiedPushGatewayResolver: UnifiedPushGatewayResolver = FakeUnifiedPushGatewayResolver(),
        unifiedPushGatewayUrlResolver: UnifiedPushGatewayUrlResolver = FakeUnifiedPushGatewayUrlResolver(),
        unifiedPushNewGatewayHandler: UnifiedPushNewGatewayHandler = FakeUnifiedPushNewGatewayHandler(),
        endpointRegistrationHandler: EndpointRegistrationHandler = EndpointRegistrationHandler(),
        removedGatewayHandler: UnifiedPushRemovedGatewayHandler = UnifiedPushRemovedGatewayHandler { lambdaError() },
        pushHandlingWakeLock: FakeFetchPushForegroundServiceManager = FakeFetchPushForegroundServiceManager(),
        unifiedPushKeys: UnifiedPushKeys = FakeUnifiedPushKeys(),
    ): VectorUnifiedPushMessagingReceiver {
        return VectorUnifiedPushMessagingReceiver().apply {
            this.pushParser = unifiedPushParser
            this.pushHandler = pushHandler
            this.unifiedPushStore = unifiedPushStore
            this.unifiedPushGatewayResolver = unifiedPushGatewayResolver
            this.unifiedPushGatewayUrlResolver = unifiedPushGatewayUrlResolver
            this.newGatewayHandler = unifiedPushNewGatewayHandler
            this.removedGatewayHandler = removedGatewayHandler
            this.endpointRegistrationHandler = endpointRegistrationHandler
            this.coroutineScope = this@createVectorUnifiedPushMessagingReceiver
            this.fetchPushForegroundServiceManager = pushHandlingWakeLock
            this.unifiedPushKeys = unifiedPushKeys
        }
    }
}

private fun aPushMessage(
    data: String = UnifiedPushParserTest.UNIFIED_PUSH_DATA,
    decrypted: Boolean = false,
) = PushMessage(
    content = data.toByteArray(),
    decrypted = decrypted,
)

private fun aPushEndpoint(
    url: String = "anEndpoint",
    pubKeySet: PublicKeySet? = PublicKeySet("aPublicKey", "anAuthSecret"),
    temporary: Boolean = false,
) = PushEndpoint(
    url = url,
    pubKeySet = pubKeySet,
    temporary = temporary,
)
