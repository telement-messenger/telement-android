/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.pusher.PushersService
import io.element.android.libraries.matrix.api.verification.SessionVerifiedStatus
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.matrix.test.pushers.FakePushersService
import io.element.android.libraries.matrix.test.verification.FakeSessionVerificationService
import io.element.android.libraries.push.api.GetCurrentPushProvider
import io.element.android.libraries.push.api.PusherRegistrationFailure
import io.element.android.libraries.push.api.gateway.PushGatewayFailure
import io.element.android.libraries.push.api.history.PushHistoryItem
import io.element.android.libraries.push.impl.push.FakeMutableBatteryOptimizationStore
import io.element.android.libraries.push.impl.push.MutableBatteryOptimizationStore
import io.element.android.libraries.push.impl.store.InMemoryPushDataStore
import io.element.android.libraries.push.impl.store.PushDataStore
import io.element.android.libraries.push.impl.telement.FailedRegistrations
import io.element.android.libraries.push.impl.telement.LostPusher
import io.element.android.libraries.push.impl.test.FakeTestPush
import io.element.android.libraries.push.impl.test.TestPush
import io.element.android.libraries.push.impl.unregistration.FakeServiceUnregisteredHandler
import io.element.android.libraries.push.impl.unregistration.ServiceUnregisteredHandler
import io.element.android.libraries.push.test.FakeGetCurrentPushProvider
import io.element.android.libraries.pushproviders.api.Config
import io.element.android.libraries.pushproviders.api.Distributor
import io.element.android.libraries.pushproviders.api.PushProvider
import io.element.android.libraries.pushproviders.test.FakePushProvider
import io.element.android.libraries.pushproviders.test.aSessionPushConfig
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import io.element.android.libraries.pushstore.api.clientsecret.PushClientSecretStore
import io.element.android.libraries.pushstore.api.telement.RegisteredPusher
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStore
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStoreFactory
import io.element.android.libraries.pushstore.test.userpushstore.clientsecret.InMemoryPushClientSecretStore
import io.element.android.libraries.sessionstorage.api.observer.SessionObserver
import io.element.android.libraries.sessionstorage.test.observer.FakeSessionObserver
import io.element.android.libraries.sessionstorage.test.observer.NoOpSessionObserver
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.lambda.any
import io.element.android.tests.testutils.lambda.lambdaError
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultPushServiceTest {
    @Test
    fun `test push no push provider`() = runTest {
        val defaultPushService = createDefaultPushService()
        assertThat(defaultPushService.testPush(A_SESSION_ID)).isFalse()
    }

    @Test
    fun `test push no config`() = runTest {
        val aPushProvider = FakePushProvider()
        val defaultPushService = createDefaultPushService(
            pushProviders = setOf(aPushProvider),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = aPushProvider.name),
        )
        assertThat(defaultPushService.testPush(A_SESSION_ID)).isFalse()
    }

    @Test
    fun `test push ok`() = runTest {
        val aConfig = aSessionPushConfig()
        val testPushResult = lambdaRecorder<SessionId, Config, Unit> { _, _ -> }
        val aPushProvider = FakePushProvider(
            config = aConfig
        )
        val defaultPushService = createDefaultPushService(
            pushProviders = setOf(aPushProvider),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = aPushProvider.name),
            testPush = FakeTestPush(executeResult = testPushResult),
        )
        assertThat(defaultPushService.testPush(A_SESSION_ID)).isTrue()
        testPushResult.assertions()
            .isCalledOnce()
            .with(value(A_SESSION_ID), value(aConfig))
    }

    @Test
    fun `getCurrentPushProvider null`() = runTest {
        val defaultPushService = createDefaultPushService()
        val result = defaultPushService.getCurrentPushProvider(A_SESSION_ID)
        assertThat(result).isNull()
    }

    @Test
    fun `getCurrentPushProvider ok`() = runTest {
        val aPushProvider = FakePushProvider()
        val defaultPushService = createDefaultPushService(
            pushProviders = setOf(aPushProvider),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = aPushProvider.name),
        )
        val result = defaultPushService.getCurrentPushProvider(A_SESSION_ID)
        assertThat(result).isEqualTo(aPushProvider)
    }

    @Test
    fun `getAvailablePushProviders empty`() = runTest {
        val defaultPushService = createDefaultPushService()
        val result = defaultPushService.getAvailablePushProviders()
        assertThat(result).isEmpty()
    }

    @Test
    fun `registerWith ok`() = runTest {
        val client = FakeMatrixClient()
        val aPushProvider = FakePushProvider(
            registerWithResult = { _, _ -> Result.success(Unit) },
        )
        val aDistributor = Distributor("aValue", "aName")
        val defaultPushService = createDefaultPushService()
        val result = defaultPushService.registerWith(client, aPushProvider, aDistributor)
        assertThat(result).isEqualTo(Result.success(Unit))
    }

    @Test
    fun `registerWith fail to register`() = runTest {
        val client = FakeMatrixClient()
        val aPushProvider = FakePushProvider(
            registerWithResult = { _, _ -> Result.failure(AN_EXCEPTION) },
        )
        val aDistributor = Distributor("aValue", "aName")
        val defaultPushService = createDefaultPushService()
        val result = defaultPushService.registerWith(client, aPushProvider, aDistributor)
        assertThat(result.isFailure).isTrue()
    }

    @Test
    fun `registerWith fail to unregister previous push provider`() = runTest {
        val client = FakeMatrixClient()
        val aCurrentPushProvider = FakePushProvider(
            unregisterWithResult = { Result.failure(AN_EXCEPTION) },
            name = "aCurrentPushProvider",
        )
        val aPushProvider = FakePushProvider(
            name = "aPushProvider",
        )
        val userPushStore = FakeUserPushStore().apply {
            setPushProviderName(aCurrentPushProvider.name)
        }
        val aDistributor = Distributor("aValue", "aName")
        val defaultPushService = createDefaultPushService(
            pushProviders = setOf(aCurrentPushProvider, aPushProvider),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = aCurrentPushProvider.name),
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { userPushStore },
            ),
        )
        val result = defaultPushService.registerWith(client, aPushProvider, aDistributor)
        assertThat(result.isFailure).isTrue()
        assertThat(userPushStore.getPushProviderName()).isEqualTo(aCurrentPushProvider.name)
    }

    @Test
    fun `registerWith unregister previous push provider and register new OK`() = runTest {
        val client = FakeMatrixClient()
        val unregisterLambda = lambdaRecorder<MatrixClient, Result<Unit>> { Result.success(Unit) }
        val registerLambda = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ -> Result.success(Unit) }
        val aCurrentPushProvider = FakePushProvider(
            unregisterWithResult = unregisterLambda,
            name = "aCurrentPushProvider",
        )
        val aPushProvider = FakePushProvider(
            registerWithResult = registerLambda,
            name = "aPushProvider",
        )
        val userPushStore = FakeUserPushStore().apply {
            setPushProviderName(aCurrentPushProvider.name)
        }
        val aDistributor = Distributor("aValue", "aName")
        val defaultPushService = createDefaultPushService(
            pushProviders = setOf(aCurrentPushProvider, aPushProvider),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = aCurrentPushProvider.name),
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { userPushStore },
            ),
        )
        val result = defaultPushService.registerWith(client, aPushProvider, aDistributor)
        assertThat(result.isSuccess).isTrue()
        assertThat(userPushStore.getPushProviderName()).isEqualTo(aPushProvider.name)
        unregisterLambda.assertions()
            .isCalledOnce()
            .with(value(client))
        registerLambda.assertions()
            .isCalledOnce()
            .with(value(client), value(aDistributor))
    }

    @Test
    fun `getAvailablePushProviders sorted`() = runTest {
        val aPushProvider1 = FakePushProvider(
            index = 1,
            name = "aPushProvider1",
        )
        val aPushProvider2 = FakePushProvider(
            index = 2,
            name = "aPushProvider2",
        )
        val aPushProvider3 = FakePushProvider(
            index = 3,
            name = "aPushProvider3",
        )
        val defaultPushService = createDefaultPushService(
            pushProviders = setOf(aPushProvider1, aPushProvider3, aPushProvider2),
        )
        val result = defaultPushService.getAvailablePushProviders()
        assertThat(result).containsExactly(aPushProvider1, aPushProvider2, aPushProvider3).inOrder()
    }

    @Test
    fun `test setIgnoreRegistrationError is sent to the store`() = runTest {
        val userPushStore = FakeUserPushStore().apply {
        }
        val defaultPushService = createDefaultPushService(
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { userPushStore },
            ),
        )
        assertThat(defaultPushService.ignoreRegistrationError(A_SESSION_ID).first()).isFalse()
        defaultPushService.setIgnoreRegistrationError(A_SESSION_ID, true)
        assertThat(defaultPushService.ignoreRegistrationError(A_SESSION_ID).first()).isTrue()
    }

    @Test
    fun `onSessionCreated is noop`() = runTest {
        val defaultPushService = createDefaultPushService()
        defaultPushService.onSessionCreated(A_SESSION_ID.value)
    }

    @Test
    fun `a push provider hears of a session that has left it for another one`() = runTest {
        val userPushStore = FakeUserPushStore(pushProviderName = "aProvider")
        val left = mutableListOf<Pair<SessionId, String?>>()
        val aProvider = FakePushProvider(
            name = "aProvider",
            registerWithResult = { _, _ -> Result.success(Unit) },
            unregisterWithResult = { Result.success(Unit) },
            onSessionLeftLambda = { left += it to runBlocking { userPushStore.getPushProviderName() } },
        )
        val anotherProvider = FakePushProvider(name = "anotherProvider", registerWithResult = { _, _ -> Result.success(Unit) })
        val pushService = createDefaultPushService(
            pushProviders = setOf(aProvider, anotherProvider),
            userPushStoreFactory = FakeUserPushStoreFactory(userPushStore = { userPushStore }),
        )
        val client = FakeMatrixClient()

        // Another distributor of the same provider
        pushService.registerWith(client, aProvider, Distributor("anotherDistributor", "Another distributor"))
        assertThat(left).isEmpty()

        pushService.registerWith(client, anotherProvider, Distributor("aDistributorValue", "aDistributorName"))
        assertThat(left).containsExactly(client.sessionId to "anotherProvider")
    }

    @Test
    fun `onSessionDeleted should transmit the info to the current push provider and cleanup the stores`() = runTest {
        val onSessionDeletedLambda = lambdaRecorder<SessionId, Unit> { }
        val aCurrentPushProvider = FakePushProvider(
            name = "aCurrentPushProvider",
            onSessionDeletedLambda = onSessionDeletedLambda,
        )
        val userPushStore = FakeUserPushStore(
            pushProviderName = aCurrentPushProvider.name,
        )
        val pushClientSecretStore = InMemoryPushClientSecretStore()
        val defaultPushService = createDefaultPushService(
            pushProviders = setOf(aCurrentPushProvider),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = aCurrentPushProvider.name),
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { userPushStore },
            ),
            pushClientSecretStore = pushClientSecretStore,
        )
        defaultPushService.onSessionDeleted(A_SESSION_ID.value, false)
        assertThat(userPushStore.getPushProviderName()).isNull()
        assertThat(pushClientSecretStore.getSecret(A_SESSION_ID)).isNull()
        onSessionDeletedLambda.assertions().isCalledOnce().with(value(A_SESSION_ID))
    }

    @Test
    fun `from its creation on, the service hears of a sign-out and forgets the account's pusher`() = runTest {
        val onSessionDeletedLambda = lambdaRecorder<SessionId, Unit> { }
        val userPushStore = aStoreWithPusher()
        val pushClientSecretStore = InMemoryPushClientSecretStore()
        pushClientSecretStore.storeSecret(A_SESSION_ID, "aSecret")
        val sessionObserver = FakeSessionObserver()
        createDefaultPushService(
            pushProviders = setOf(FakePushProvider(name = "aProvider", onSessionDeletedLambda = onSessionDeletedLambda)),
            userPushStoreFactory = aFactoryOf(userPushStore),
            pushClientSecretStore = pushClientSecretStore,
            sessionObserver = sessionObserver,
        )
        sessionObserver.onSessionDeleted(A_SESSION_ID.value)
        onSessionDeletedLambda.assertions().isCalledOnce().with(value(A_SESSION_ID))
        assertThat(pushClientSecretStore.getSecret(A_SESSION_ID)).isNull()
        assertThat(userPushStore.getCurrentRegisteredPushKey()).isNull()
        assertThat(userPushStore.getRegisteredPusher()).isNull()
    }

    @Test
    fun `onSessionDeleted when there is no push provider should just cleanup the stores`() = runTest {
        val userPushStore = FakeUserPushStore(
            pushProviderName = null,
        )
        val pushClientSecretStore = InMemoryPushClientSecretStore()
        val defaultPushService = createDefaultPushService(
            pushProviders = emptySet(),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = null),
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { userPushStore },
            ),
            pushClientSecretStore = pushClientSecretStore,
        )
        defaultPushService.onSessionDeleted(A_SESSION_ID.value, false)
        assertThat(userPushStore.getPushProviderName()).isNull()
        assertThat(pushClientSecretStore.getSecret(A_SESSION_ID)).isNull()
    }

    @Test
    fun `selectPushProvider should store the data in the store`() = runTest {
        val userPushStore = FakeUserPushStore()
        val defaultPushService = createDefaultPushService(
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { userPushStore },
            ),
        )
        val aPushProvider = FakePushProvider(
            name = "aCurrentPushProvider",
        )
        assertThat(userPushStore.getPushProviderName()).isNull()
        defaultPushService.selectPushProvider(A_SESSION_ID, aPushProvider)
        assertThat(userPushStore.getPushProviderName()).isEqualTo(aPushProvider.name)
    }

    @Test
    fun `resetBatteryOptimizationState invokes the store method`() = runTest {
        val resetResult = lambdaRecorder<Unit> { }
        val defaultPushService = createDefaultPushService(
            mutableBatteryOptimizationStore = FakeMutableBatteryOptimizationStore(
                resetResult = resetResult,
            ),
        )
        defaultPushService.resetBatteryOptimizationState()
        resetResult.assertions().isCalledOnce()
    }

    @Test
    fun `resetPushHistory invokes the store method`() = runTest {
        val resetResult = lambdaRecorder<Unit> { }
        val defaultPushService = createDefaultPushService(
            pushDataStore = InMemoryPushDataStore(
                resetResult = resetResult
            ),
        )
        defaultPushService.resetPushHistory()
        resetResult.assertions().isCalledOnce()
    }

    @Test
    fun `getPushHistoryItemsFlow invokes the store method`() = runTest {
        val store = InMemoryPushDataStore()
        val aPushHistoryItem = PushHistoryItem(
            pushDate = 0L,
            formattedDate = "formattedDate",
            providerInfo = "providerInfo",
            eventId = AN_EVENT_ID,
            roomId = A_ROOM_ID,
            sessionId = A_SESSION_ID,
            hasBeenResolved = false,
            comment = null,
        )
        val defaultPushService = createDefaultPushService(
            pushDataStore = store,
        )
        defaultPushService.getPushHistoryItemsFlow().test {
            assertThat(awaitItem().isEmpty()).isTrue()
            store.emitPushHistoryItems(listOf(aPushHistoryItem))
            assertThat(awaitItem().first()).isEqualTo(aPushHistoryItem)
        }
    }

    @Test
    fun `ensurePusher - error when account is not verified`() = runTest {
        val sessionVerificationService = FakeSessionVerificationService(
            initialSessionVerifiedStatus = SessionVerifiedStatus.NotVerified
        )
        val pushService = createDefaultPushService()
        val result = pushService.ensurePusherIsRegistered(
            FakeMatrixClient(
                sessionVerificationService = sessionVerificationService,
            )
        )
        assertThat(result.exceptionOrNull()!!).isInstanceOf(PusherRegistrationFailure.AccountNotVerified::class.java)
    }

    // Turning notifications off keeps the pusher off (TL-NTF-016)
    @Test
    fun `ensurePusher - nothing is registered while notifications are off on this device`() = runTest {
        val pushService = createDefaultPushService(
            userPushStoreFactory = aFactoryOf(FakeUserPushStore().apply { updateNotificationSwitch { it.copy(isOnHere = false) } }),
            pushProviders = setOf(
                FakePushProvider(
                    name = "aFakePushProvider",
                    distributors = listOf(Distributor("aDistributorValue0", "aDistributorName0")),
                    registerWithResult = { _, _ -> lambdaError() },
                    unregisterWithResult = { lambdaError() },
                )
            ),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = "aFakePushProvider"),
        )
        // The account isn't verified, which doesn't matter without a pusher
        assertThat(pushService.ensurePusherIsRegistered(FakeMatrixClient()).isSuccess).isTrue()
    }

    @Test
    fun `ensurePusher - a pusher left while notifications are off on this device is removed`() = runTest {
        for (unregisterResult in listOf(Result.success(Unit), Result.failure(AN_EXCEPTION))) {
            val unregisterLambda = lambdaRecorder<MatrixClient, Result<Unit>> { unregisterResult }
            val userPushStore = FakeUserPushStore().apply {
                updateNotificationSwitch { it.copy(isOnHere = false) }
                setCurrentRegisteredPushKey("aPushKey")
            }
            val pushService = createDefaultPushService(
                userPushStoreFactory = aFactoryOf(userPushStore),
                pushProviders = setOf(FakePushProvider(name = "aFakePushProvider", unregisterWithResult = unregisterLambda)),
                getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = "aFakePushProvider"),
            )
            assertThat(pushService.ensurePusherIsRegistered(FakeMatrixClient()).isSuccess).isTrue()
            unregisterLambda.assertions().isCalledOnce()
        }
    }

    private fun aFactoryOf(userPushStore: FakeUserPushStore) = FakeUserPushStoreFactory(userPushStore = { userPushStore })

    @Test
    fun `ensurePusher - case two push providers but first one does not have distributor - second one will be used`() = runTest {
        val lambda = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ ->
            Result.success(Unit)
        }
        val sessionVerificationService = FakeSessionVerificationService(
            initialSessionVerifiedStatus = SessionVerifiedStatus.Verified
        )
        val pushProvider0 = FakePushProvider(
            index = 0,
            name = "aFakePushProvider0",
            distributors = emptyList(),
        )
        val distributor = Distributor("aDistributorValue1", "aDistributorName1")
        val pushProvider1 = FakePushProvider(
            index = 1,
            name = "aFakePushProvider1",
            distributors = listOf(distributor),
            registerWithResult = lambda,
        )
        val pushService = createDefaultPushService(
            pushProviders = setOf(
                pushProvider0,
                pushProvider1,
            ),
        )
        val result = pushService.ensurePusherIsRegistered(
            FakeMatrixClient(
                sessionVerificationService = sessionVerificationService,
            )
        )
        assertThat(result.isSuccess).isTrue()
        lambda.assertions().isCalledOnce()
            .with(
                // MatrixClient
                any(),
                // First distributor of second push provider
                value(distributor),
            )
    }

    @Test
    fun `ensurePusher - case one push provider but no distributor available`() = runTest {
        val lambda = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ ->
            Result.success(Unit)
        }
        val sessionVerificationService = FakeSessionVerificationService(
            initialSessionVerifiedStatus = SessionVerifiedStatus.Verified
        )
        val pushProvider = FakePushProvider(
            index = 0,
            name = "aFakePushProvider",
            distributors = emptyList(),
            registerWithResult = lambda,
        )
        val pushService = createDefaultPushService(
            pushProviders = setOf(pushProvider),
        )
        val result = pushService.ensurePusherIsRegistered(
            FakeMatrixClient(
                sessionVerificationService = sessionVerificationService,
            )
        )
        assertThat(result.exceptionOrNull()).isInstanceOf(PusherRegistrationFailure.NoDistributorsAvailable::class.java)
        lambda.assertions().isNeverCalled()
    }

    @Test
    fun `ensurePusher - ensure default pusher is registered with default provider`() = runTest {
        val lambda = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ ->
            Result.success(Unit)
        }
        val sessionVerificationService = FakeSessionVerificationService(
            initialSessionVerifiedStatus = SessionVerifiedStatus.Verified
        )
        val pushService = createDefaultPushService(
            pushProviders = setOf(
                FakePushProvider(
                    index = 0,
                    name = "aFakePushProvider",
                    distributors = listOf(Distributor("aDistributorValue0", "aDistributorName0")),
                    registerWithResult = lambda,
                )
            ),
        )
        val result = pushService.ensurePusherIsRegistered(
            FakeMatrixClient(
                sessionVerificationService = sessionVerificationService,
            )
        )
        assertThat(result.isSuccess).isTrue()
        lambda.assertions()
            .isCalledOnce()
            .with(
                // MatrixClient
                any(),
                // First distributor
                value(pushService.getAvailablePushProviders()[0].getDistributors()[0]),
            )
    }

    @Test
    fun `ensurePusher - ensure default pusher is registered with default provider - fail to register`() = runTest {
        val lambda = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ ->
            Result.failure(AN_EXCEPTION)
        }
        val sessionVerificationService = FakeSessionVerificationService(
            initialSessionVerifiedStatus = SessionVerifiedStatus.Verified
        )
        val pushService = createDefaultPushService(
            pushProviders = setOf(
                FakePushProvider(
                    index = 0,
                    name = "aFakePushProvider",
                    distributors = listOf(Distributor("aDistributorValue0", "aDistributorName0")),
                    registerWithResult = lambda,
                )
            ),
        )
        val result = pushService.ensurePusherIsRegistered(
            FakeMatrixClient(
                sessionVerificationService = sessionVerificationService,
            )
        )
        assertThat(result.isFailure).isTrue()
        lambda.assertions()
            .isCalledOnce()
            .with(
                // MatrixClient
                any(),
                // First distributor
                value(pushService.getAvailablePushProviders()[0].getDistributors()[0]),
            )
    }

    @Test
    fun `ensurePusher - if current push provider does not have distributors, nothing happen`() = runTest {
        val lambda = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ ->
            Result.success(Unit)
        }
        val sessionVerificationService = FakeSessionVerificationService(
            initialSessionVerifiedStatus = SessionVerifiedStatus.Verified
        )
        val pushProvider = FakePushProvider(
            index = 0,
            name = "aFakePushProvider0",
            distributors = emptyList(),
            registerWithResult = lambda,
        )
        val pushService = createDefaultPushService(
            pushProviders = setOf(pushProvider),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = pushProvider.name),
        )
        val result = pushService.ensurePusherIsRegistered(
            FakeMatrixClient(
                sessionVerificationService = sessionVerificationService,
            )
        )
        assertThat(result.exceptionOrNull())
            .isInstanceOf(PusherRegistrationFailure.NoDistributorsAvailable::class.java)
        lambda.assertions()
            .isNeverCalled()
    }

    @Test
    fun `ensurePusher - ensure current provider is registered with current distributor`() = runTest {
        val lambda = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ ->
            Result.success(Unit)
        }
        val sessionVerificationService = FakeSessionVerificationService(
            initialSessionVerifiedStatus = SessionVerifiedStatus.Verified
        )
        val distributor = Distributor("aDistributorValue1", "aDistributorName1")
        val pushProvider = FakePushProvider(
            index = 0,
            name = "aFakePushProvider0",
            distributors = listOf(
                Distributor("aDistributorValue0", "aDistributorName0"),
                distributor,
            ),
            currentDistributor = { distributor },
            registerWithResult = lambda,
        )
        val pushService = createDefaultPushService(
            pushProviders = setOf(pushProvider),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = pushProvider.name),
        )
        val result = pushService.ensurePusherIsRegistered(
            FakeMatrixClient(
                sessionVerificationService = sessionVerificationService,
            )
        )
        assertThat(result.isSuccess).isTrue()
        lambda.assertions()
            .isCalledOnce()
            .with(
                // MatrixClient
                any(),
                // Current distributor
                value(distributor),
            )
    }

    @Test
    fun `ensurePusher - case no push provider available provider`() = runTest {
        val lambda = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ ->
            Result.success(Unit)
        }
        val sessionVerificationService = FakeSessionVerificationService(SessionVerifiedStatus.Verified)
        val pushService = createDefaultPushService(
            pushProviders = emptySet(),
        )
        val result = pushService.ensurePusherIsRegistered(
            FakeMatrixClient(
                sessionVerificationService = sessionVerificationService,
            )
        )
        assertThat(result.exceptionOrNull())
            .isInstanceOf(PusherRegistrationFailure.NoProvidersAvailable::class.java)
        lambda.assertions()
            .isNeverCalled()
    }

    @Test
    fun `ensurePusher - if current push provider does not have current distributor, the first one is used`() = runTest {
        val lambda = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ ->
            Result.success(Unit)
        }
        val sessionVerificationService = FakeSessionVerificationService(
            initialSessionVerifiedStatus = SessionVerifiedStatus.Verified
        )
        val pushProvider = FakePushProvider(
            index = 0,
            name = "aFakePushProvider0",
            distributors = listOf(
                Distributor("aDistributorValue0", "aDistributorName0"),
                Distributor("aDistributorValue1", "aDistributorName1"),
            ),
            currentDistributor = { null },
            registerWithResult = lambda,
        )
        val pushService = createDefaultPushService(
            pushProviders = setOf(pushProvider),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = pushProvider.name),
        )
        val result = pushService.ensurePusherIsRegistered(
            FakeMatrixClient(
                sessionVerificationService = sessionVerificationService,
            )
        )
        assertThat(result.isSuccess).isTrue()
        lambda.assertions()
            .isCalledOnce()
            .with(
                // MatrixClient
                any(),
                // First distributor
                value(pushService.getAvailablePushProviders()[0].getDistributors()[0]),
            )
    }

    // Telement: Google Play builds without a Firebase project don't have the provider that older ones registered with
    @Test
    fun `ensurePusher - if this build doesn't have the session's push provider, another one is registered and stored`() = runTest {
        val registerLambda = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ -> Result.success(Unit) }
        val distributor = Distributor("aDistributorValue", "aDistributorName")
        val pushProvider = FakePushProvider(
            index = 1,
            name = "UnifiedPush",
            distributors = listOf(distributor),
            registerWithResult = registerLambda,
        )
        val userPushStore = FakeUserPushStore().apply {
            setPushProviderName("Firebase")
        }
        val pushService = createDefaultPushService(
            pushProviders = setOf(pushProvider),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = "Firebase"),
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { userPushStore },
            ),
        )
        val result = pushService.ensurePusherIsRegistered(aClientWithVerifiedSession())
        assertThat(result.isSuccess).isTrue()
        assertThat(userPushStore.getPushProviderName()).isEqualTo("UnifiedPush")
        registerLambda.assertions()
            .isCalledOnce()
            .with(any(), value(distributor))
    }

    @Test
    fun `ensurePusher - a provider that never had a distributor gives way to one that has`() = runTest {
        val registerLambda = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ -> Result.success(Unit) }
        val distributor = Distributor("Firebase", "Firebase")
        val userPushStore = FakeUserPushStore().apply {
            setPushProviderName("UnifiedPush")
        }
        val pushService = createDefaultPushService(
            pushProviders = setOf(
                aUnifiedPushProviderWithoutDistributor(),
                FakePushProvider(
                    index = 0,
                    name = "Firebase",
                    distributors = listOf(distributor),
                    registerWithResult = registerLambda,
                ),
            ),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = "UnifiedPush"),
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { userPushStore },
            ),
        )
        val result = pushService.ensurePusherIsRegistered(aClientWithVerifiedSession())
        assertThat(result.isSuccess).isTrue()
        assertThat(userPushStore.getPushProviderName()).isEqualTo("Firebase")
        registerLambda.assertions()
            .isCalledOnce()
            .with(any(), value(distributor))
    }

    @Test
    fun `ensurePusher - a provider without a distributor stays while no other has one`() = runTest {
        val userPushStore = FakeUserPushStore().apply {
            setPushProviderName("UnifiedPush")
        }
        val pushService = createDefaultPushService(
            pushProviders = setOf(
                aUnifiedPushProviderWithoutDistributor(),
                FakePushProvider(index = 0, name = "Firebase", distributors = emptyList()),
            ),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = "UnifiedPush"),
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { userPushStore },
            ),
        )
        val result = pushService.ensurePusherIsRegistered(aClientWithVerifiedSession())
        assertThat(result.exceptionOrNull()).isInstanceOf(PusherRegistrationFailure.NoDistributorsAvailable::class.java)
        assertThat(userPushStore.getPushProviderName()).isEqualTo("UnifiedPush")
    }

    // Telement: a pusher that couldn't be registered gets another try, but never next to one that is under way (TL-NTF-016)
    @Test
    fun `retryFailedRegistration - only after a failure and until it succeeds`() = runTest {
        var result = Result.success(Unit)
        val registerWithResult = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ -> result }
        val pushService = createDefaultPushService(pushProviders = setOf(FakePushProvider(registerWithResult = registerWithResult)))
        val client = aClientWithVerifiedSession()
        pushService.ensurePusherIsRegistered(client)
        pushService.retryFailedRegistration(client)
        registerWithResult.assertions().isCalledOnce()

        result = Result.failure(AN_EXCEPTION)
        pushService.ensurePusherIsRegistered(client)
        pushService.retryFailedRegistration(client)
        registerWithResult.assertions().isCalledExactly(3)

        result = Result.success(Unit)
        pushService.retryFailedRegistration(client)
        pushService.retryFailedRegistration(client)
        registerWithResult.assertions().isCalledExactly(4)
    }

    @Test
    fun `retryFailedRegistration - once there is a push app`() = runTest {
        var distributors = emptyList<Distributor>()
        val registerWithResult = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ -> Result.success(Unit) }
        val pushProvider = object : PushProvider by FakePushProvider(registerWithResult = registerWithResult) {
            override fun getDistributors() = distributors
        }
        val pushService = createDefaultPushService(pushProviders = setOf(pushProvider))
        val client = aClientWithVerifiedSession()
        assertThat(pushService.ensurePusherIsRegistered(client).isFailure).isTrue()

        distributors = listOf(Distributor("aValue", "aName"))
        pushService.retryFailedRegistration(client)
        pushService.retryFailedRegistration(client)
        registerWithResult.assertions().isCalledOnce()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `retryFailedRegistration - not while the user's choice is being set up, but after it failed`() = runTest {
        val unregisterAnswers = Channel<Result<Unit>>()
        val registerWithResult = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ -> Result.failure(AN_EXCEPTION) }
        val current = object : PushProvider by FakePushProvider(name = "current", registerWithResult = registerWithResult) {
            override suspend fun unregister(matrixClient: MatrixClient) = unregisterAnswers.receive()
        }
        val chosen = FakePushProvider(name = "chosen")
        val userPushStore = FakeUserPushStore().apply { setPushProviderName(current.name) }
        val pushService = createDefaultPushService(
            pushProviders = setOf(current, chosen),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = current.name),
            userPushStoreFactory = FakeUserPushStoreFactory { userPushStore },
        )
        val client = aClientWithVerifiedSession()
        pushService.ensurePusherIsRegistered(client)
        registerWithResult.assertions().isCalledOnce()

        launch { pushService.registerWith(client, chosen, Distributor("aValue", "aName")) }
        runCurrent()
        pushService.retryFailedRegistration(client)
        registerWithResult.assertions().isCalledOnce()

        unregisterAnswers.send(Result.failure(AN_EXCEPTION))
        runCurrent()
        pushService.retryFailedRegistration(client)
        registerWithResult.assertions().isCalledExactly(2)
    }

    @Test
    fun `a pusher is registered once the homeserver has accepted the push key that the provider has now`() = runTest {
        val userPushStore = FakeUserPushStore(pushProviderName = "aProvider")
        val failedRegistrations = FailedRegistrations()
        val pushService = createDefaultPushService(
            pushProviders = setOf(FakePushProvider(name = "aProvider", config = aSessionPushConfig(pushKey = "aPushKey"))),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = "aProvider"),
            userPushStoreFactory = aFactoryOf(userPushStore),
            failedRegistrations = failedRegistrations,
        )
        // From an older version, whose pushes aren't encrypted
        userPushStore.setCurrentRegisteredPushKey("aPushKey")
        assertThat(pushService.isPusherRegistered(A_SESSION_ID)).isFalse()

        userPushStore.updateRegisteredPusher { RegisteredPusher(fingerprint = "aFingerprint") }
        for ((registeredPushKey, isRegistered) in listOf(null to false, "anotherPushKey" to false, "aPushKey" to true)) {
            userPushStore.setCurrentRegisteredPushKey(registeredPushKey)
            assertThat(pushService.isPusherRegistered(A_SESSION_ID)).isEqualTo(isRegistered)
        }

        // The push app has a new endpoint that the homeserver couldn't be told of
        failedRegistrations.add(A_SESSION_ID)
        assertThat(pushService.isPusherRegistered(A_SESSION_ID)).isFalse()
        failedRegistrations.remove(A_SESSION_ID)

        // It couldn't be removed when it should have been
        userPushStore.updateRegisteredPusher { it?.copy(fingerprint = "") }
        assertThat(pushService.isPusherRegistered(A_SESSION_ID)).isFalse()
    }

    // A homeserver drops the pusher that the push gateway rejects (TL-NTF-016)
    @Test
    fun `a pusher that the homeserver has dropped is made anew, at a start and when the sync starts`() = runTest {
        val starts = listOf<suspend DefaultPushService.(MatrixClient) -> Unit>({ ensurePusherIsRegistered(it) }, { retryFailedRegistration(it) })
        for (start in starts) {
            val calls = mutableListOf<String>()
            val userPushStore = aStoreWithPusher()
            val pushService = createDefaultPushService(
                pushProviders = setOf(aProviderThatRecords(calls, userPushStore)),
                getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = "aProvider"),
                userPushStoreFactory = aFactoryOf(userPushStore),
            )
            var isThere = true
            val client = aClientWithVerifiedSession(FakePushersService(hasHttpPusherResult = { _, _ -> Result.success(isThere) }))
            pushService.start(client)
            assertThat(calls).doesNotContain("unregister")

            calls.clear()
            isThere = false
            userPushStore.updateRegisteredPusher { it?.copy(seenAt = 0) }
            pushService.start(client)
            assertThat(calls).containsExactly("unregister", "register").inOrder()
        }
    }

    @Test
    fun `a test push that is rejected makes the pusher anew, and still fails`() = runTest {
        val calls = mutableListOf<String>()
        val userPushStore = aStoreWithPusher()
        val client = aClientWithVerifiedSession(FakePushersService(hasHttpPusherResult = { _, _ -> Result.success(true) }))
        val pushService = createDefaultPushService(
            testPush = FakeTestPush(executeResult = { _, _ -> throw PushGatewayFailure.PusherRejected() }),
            pushProviders = setOf(aProviderThatRecords(calls, userPushStore)),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = "aProvider"),
            userPushStoreFactory = aFactoryOf(userPushStore),
            matrixClientProvider = FakeMatrixClientProvider { Result.success(client) },
        )

        val result = runCatchingExceptions { pushService.testPush(A_SESSION_ID) }

        assertThat(result.exceptionOrNull()).isInstanceOf(PushGatewayFailure.PusherRejected::class.java)
        assertThat(calls).containsExactly("unregister", "register").inOrder()
    }

    @Test
    fun `a dropped pusher that can't be removed isn't registered with the same push key, and is tried again`() = runTest {
        var unregisterResult = Result.failure<Unit>(AN_EXCEPTION)
        val registerWithResult = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ -> Result.success(Unit) }
        val userPushStore = aStoreWithPusher()
        val pushService = createDefaultPushService(
            pushProviders = setOf(FakePushProvider(name = "aProvider", registerWithResult = registerWithResult, unregisterWithResult = { unregisterResult })),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = "aProvider"),
            userPushStoreFactory = aFactoryOf(userPushStore),
            serviceUnregisteredHandler = FakeServiceUnregisteredHandler {},
        )
        val client = aClientWithVerifiedSession(FakePushersService(hasHttpPusherResult = { _, _ -> Result.success(false) }))

        assertThat(pushService.ensurePusherIsRegistered(client).isFailure).isTrue()
        pushService.retryFailedRegistration(client)
        registerWithResult.assertions().isNeverCalled()

        unregisterResult = Result.success(Unit)
        pushService.retryFailedRegistration(client)
        registerWithResult.assertions().isCalledOnce()
    }

    @Test
    fun `a new endpoint that the homeserver couldn't be told of is registered when the sync starts`() = runTest {
        val registerWithResult = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ -> Result.success(Unit) }
        val failedRegistrations = FailedRegistrations()
        val pushService = createDefaultPushService(
            pushProviders = setOf(FakePushProvider(registerWithResult = registerWithResult)),
            failedRegistrations = failedRegistrations,
        )
        val client = aClientWithVerifiedSession()
        pushService.retryFailedRegistration(client)
        registerWithResult.assertions().isNeverCalled()

        // As the push app's receiver does, which the push service doesn't hear of
        failedRegistrations.add(client.sessionId)
        repeat(2) { pushService.retryFailedRegistration(client) }

        registerWithResult.assertions().isCalledOnce()
    }

    @Test
    fun `a pusher that couldn't be removed when notifications were turned off is removed when the sync starts`() = runTest {
        val failedRegistrations = FailedRegistrations()
        var unregisterResult = Result.failure<Unit>(AN_EXCEPTION)
        val unregisterWithResult = lambdaRecorder<MatrixClient, Result<Unit>> { matrixClient ->
            // As the subscriber does
            unregisterResult
                .onSuccess { failedRegistrations.remove(matrixClient.sessionId) }
                .onFailure { failedRegistrations.add(matrixClient.sessionId) }
        }
        val pushService = createDefaultPushService(
            pushProviders = setOf(FakePushProvider(name = "aProvider", unregisterWithResult = unregisterWithResult)),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = "aProvider"),
            userPushStoreFactory = aFactoryOf(aStoreWithPusher().apply { updateNotificationSwitch { it.copy(isOnHere = false) } }),
            failedRegistrations = failedRegistrations,
        )
        val client = aClientWithVerifiedSession(FakePushersService(hasHttpPusherResult = { _, _ -> Result.success(true) }))
        failedRegistrations.add(client.sessionId)

        pushService.retryFailedRegistration(client)
        unregisterResult = Result.success(Unit)
        repeat(2) { pushService.retryFailedRegistration(client) }

        unregisterWithResult.assertions().isCalledExactly(2)
    }

    @Test
    fun `the user is told when a dropped pusher can't be registered again`() = runTest {
        for (failsAt in listOf("removal", "registration", null)) {
            val told = mutableListOf<UserId>()
            val userPushStore = aStoreWithPusher()
            val pushService = createDefaultPushService(
                pushProviders = setOf(
                    object : PushProvider by FakePushProvider(name = "aProvider") {
                        override suspend fun registerWith(matrixClient: MatrixClient, distributor: Distributor): Result<Unit> {
                            return if (failsAt == "registration") Result.failure(AN_EXCEPTION) else Result.success(Unit)
                        }

                        override suspend fun unregister(matrixClient: MatrixClient): Result<Unit> {
                            if (failsAt == "removal") return Result.failure(AN_EXCEPTION)
                            userPushStore.setCurrentRegisteredPushKey(null)
                            return Result.success(Unit)
                        }
                    }
                ),
                getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = "aProvider"),
                userPushStoreFactory = aFactoryOf(userPushStore),
                serviceUnregisteredHandler = FakeServiceUnregisteredHandler { told.add(it) },
            )
            val client = aClientWithVerifiedSession(FakePushersService(hasHttpPusherResult = { _, _ -> Result.success(false) }))

            pushService.retryFailedRegistration(client)
            assertThat(told).isEqualTo(if (failsAt == null) emptyList<UserId>() else listOf(client.sessionId))
        }
    }

    @Test
    fun `a push service that is gone is registered again when the sync starts`() = runTest {
        val registerWithResult = lambdaRecorder<MatrixClient, Distributor, Result<Unit>> { _, _ -> Result.success(Unit) }
        val pushService = createDefaultPushService(
            pushProviders = setOf(FakePushProvider(registerWithResult = registerWithResult)),
            serviceUnregisteredHandler = FakeServiceUnregisteredHandler {},
        )
        val client = aClientWithVerifiedSession()
        pushService.onServiceUnregistered(client.sessionId)

        repeat(2) { pushService.retryFailedRegistration(client) }

        registerWithResult.assertions().isCalledOnce()
    }

    @Test
    fun `a failed pusher doesn't count as registered until another try has worked`() = runTest {
        val failedRegistrations = FailedRegistrations()
        val userPushStore = aStoreWithPusher()
        var registration = Result.failure<Unit>(AN_EXCEPTION)
        val pushService = createDefaultPushService(
            pushProviders = setOf(
                FakePushProvider(
                    name = "aProvider",
                    config = aSessionPushConfig(pushKey = "aPushKey"),
                    // The push app doesn't answer, so nobody asks the homeserver
                    registerWithResult = { _, _ -> registration },
                )
            ),
            getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = "aProvider"),
            userPushStoreFactory = aFactoryOf(userPushStore),
            failedRegistrations = failedRegistrations,
        )
        val client = aClientWithVerifiedSession(FakePushersService(hasHttpPusherResult = { _, _ -> Result.success(true) }))
        assertThat(pushService.isPusherRegistered(client.sessionId)).isTrue()
        // It has an endpoint that the homeserver couldn't be told of
        failedRegistrations.add(client.sessionId)

        pushService.retryFailedRegistration(client)
        assertThat(pushService.isPusherRegistered(client.sessionId)).isFalse()

        registration = Result.success(Unit)
        pushService.retryFailedRegistration(client)
        assertThat(pushService.isPusherRegistered(client.sessionId)).isTrue()
    }

    @Test
    fun `ensurePusher - if the push app is gone, its pusher is removed`() = runTest {
        for (unregisterResult in listOf(Result.success(Unit), Result.failure(AN_EXCEPTION))) {
            val unregisterWithResult = lambdaRecorder<MatrixClient, Result<Unit>> { unregisterResult }
            val pushService = createDefaultPushService(
                pushProviders = setOf(
                    FakePushProvider(
                        name = "aProvider",
                        distributors = emptyList(),
                        currentDistributorValue = { "aPushAppThatIsGone" },
                        currentDistributor = { null },
                        unregisterWithResult = unregisterWithResult,
                    )
                ),
                getCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = "aProvider"),
                userPushStoreFactory = aFactoryOf(aStoreWithPusher()),
            )
            val client = aClientWithVerifiedSession(FakePushersService(hasHttpPusherResult = { _, _ -> Result.success(true) }))
            assertThat(pushService.ensurePusherIsRegistered(client).exceptionOrNull())
                .isInstanceOf(PusherRegistrationFailure.NoDistributorsAvailable::class.java)
            unregisterWithResult.assertions().isCalledOnce()
        }
    }

    private suspend fun aStoreWithPusher() = FakeUserPushStore(pushProviderName = "aProvider").apply {
        setCurrentRegisteredPushKey("aPushKey")
        updateRegisteredPusher { RegisteredPusher(fingerprint = "aFingerprint", seenAt = 0) }
    }

    private fun aProviderThatRecords(calls: MutableList<String>, userPushStore: FakeUserPushStore) =
        object : PushProvider by FakePushProvider(name = "aProvider", config = aSessionPushConfig()) {
            override suspend fun registerWith(matrixClient: MatrixClient, distributor: Distributor): Result<Unit> {
                calls += "register"
                return Result.success(Unit)
            }

            override suspend fun unregister(matrixClient: MatrixClient): Result<Unit> {
                calls += "unregister"
                userPushStore.setCurrentRegisteredPushKey(null)
                userPushStore.updateRegisteredPusher { null }
                return Result.success(Unit)
            }
        }

    private fun aUnifiedPushProviderWithoutDistributor() = FakePushProvider(
        index = 1,
        name = "UnifiedPush",
        distributors = emptyList(),
        currentDistributorValue = { null },
        unregisterWithResult = { Result.success(Unit) },
    )

    private fun aClientWithVerifiedSession(pushersService: PushersService = FakePushersService()) = FakeMatrixClient(
        pushersService = pushersService,
        sessionVerificationService = FakeSessionVerificationService(
            initialSessionVerifiedStatus = SessionVerifiedStatus.Verified
        ),
    )

    private fun createDefaultPushService(
        testPush: TestPush = FakeTestPush(),
        userPushStoreFactory: UserPushStoreFactory = FakeUserPushStoreFactory(),
        pushProviders: Set<@JvmSuppressWildcards PushProvider> = emptySet(),
        getCurrentPushProvider: GetCurrentPushProvider = FakeGetCurrentPushProvider(currentPushProvider = null),
        sessionObserver: SessionObserver = NoOpSessionObserver(),
        pushClientSecretStore: PushClientSecretStore = InMemoryPushClientSecretStore(),
        pushDataStore: PushDataStore = InMemoryPushDataStore(),
        mutableBatteryOptimizationStore: MutableBatteryOptimizationStore = FakeMutableBatteryOptimizationStore(),
        serviceUnregisteredHandler: ServiceUnregisteredHandler = FakeServiceUnregisteredHandler(),
        matrixClientProvider: MatrixClientProvider = FakeMatrixClientProvider(),
        failedRegistrations: FailedRegistrations = FailedRegistrations(),
    ): DefaultPushService {
        return DefaultPushService(
            testPush = testPush,
            userPushStoreFactory = userPushStoreFactory,
            pushProviders = pushProviders,
            getCurrentPushProvider = getCurrentPushProvider,
            sessionObserver = sessionObserver,
            pushClientSecretStore = pushClientSecretStore,
            pushDataStore = pushDataStore,
            mutableBatteryOptimizationStore = mutableBatteryOptimizationStore,
            serviceUnregisteredHandler = serviceUnregisteredHandler,
            lostPusher = LostPusher(userPushStoreFactory, appInstallTime = { 1 }, clock = FakeSystemClock(epochMillisResult = 2)),
            matrixClientProvider = matrixClientProvider,
            failedRegistrations = failedRegistrations,
        )
    }
}
