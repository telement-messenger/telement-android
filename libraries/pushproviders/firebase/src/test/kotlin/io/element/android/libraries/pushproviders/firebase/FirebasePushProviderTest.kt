/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.pushcrypto.PushKeySet
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID_2
import io.element.android.libraries.matrix.test.A_USER_ID_3
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.push.test.FakePusherSubscriber
import io.element.android.libraries.pushproviders.api.Config
import io.element.android.libraries.pushproviders.api.Distributor
import io.element.android.libraries.pushproviders.api.PusherSubscriber
import io.element.android.libraries.pushproviders.firebase.telement.FakeFirebasePushKeys
import io.element.android.libraries.pushproviders.firebase.telement.FirebaseAutoInit
import io.element.android.libraries.pushproviders.firebase.telement.FirebasePushKeys
import io.element.android.libraries.pushproviders.test.telement.GatewayMessages
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStore
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStoreFactory
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.libraries.sessionstorage.test.InMemorySessionStore
import io.element.android.libraries.sessionstorage.test.aSessionData
import io.element.android.tests.testutils.lambda.lambdaError
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class FirebasePushProviderTest {
    @Test
    fun `test index and name`() {
        val firebasePushProvider = createFirebasePushProvider()
        assertThat(firebasePushProvider.name).isEqualTo(FirebaseConfig.NAME)
        assertThat(firebasePushProvider.index).isEqualTo(FirebaseConfig.INDEX)
    }

    @Test
    fun `getDistributors return the unique distributor if available`() {
        val firebasePushProvider = createFirebasePushProvider(
            isPlayServiceAvailable = FakeIsPlayServiceAvailable(isAvailable = true)
        )
        val result = firebasePushProvider.getDistributors()
        assertThat(result).containsExactly(Distributor("Firebase", "Firebase"))
    }

    @Test
    fun `getDistributors return empty list if service is not available`() {
        val firebasePushProvider = createFirebasePushProvider(
            isPlayServiceAvailable = FakeIsPlayServiceAvailable(isAvailable = false)
        )
        val result = firebasePushProvider.getDistributors()
        assertThat(result).isEmpty()
    }

    @Test
    fun `getCurrentDistributor always returns the unique distributor`() = runTest {
        val firebasePushProvider = createFirebasePushProvider()
        val result = firebasePushProvider.getCurrentDistributor(A_SESSION_ID)
        assertThat(result).isEqualTo(Distributor("Firebase", "Firebase"))
    }

    @Test
    fun `register ok`() = runTest {
        val matrixClient = FakeMatrixClient()
        val registerPusherResultLambda = lambdaRecorder<MatrixClient, String, String, PushKeySet, Result<Unit>> { _, _, _, _ -> Result.success(Unit) }
        val firebasePushProvider = createFirebasePushProvider(
            firebaseStore = InMemoryFirebaseStore(
                installationId = "aToken"
            ),
            pusherSubscriber = FakePusherSubscriber(
                registerPusherResult = registerPusherResultLambda
            )
        )
        val result = firebasePushProvider.registerWith(matrixClient, Distributor("value", "Name"))
        assertThat(result).isEqualTo(Result.success(Unit))
        registerPusherResultLambda.assertions()
            .isCalledOnce()
            .with(value(matrixClient), value("aToken"), value(A_FIREBASE_GATEWAY), value(GatewayMessages.phone().publicKeySet))
    }

    @Test
    fun `register ko no token, Firebase registration fails`() = runTest {
        val firebasePushProvider = createFirebasePushProvider(
            firebaseStore = InMemoryFirebaseStore(
                installationId = null
            ),
            registerFirebaseSession = FakeRegisterFirebaseSession { Result.failure(AN_EXCEPTION) },
            pusherSubscriber = FakePusherSubscriber(
                registerPusherResult = { _, _, _, _ -> Result.success(Unit) }
            )
        )
        val result = firebasePushProvider.registerWith(FakeMatrixClient(), Distributor("value", "Name"))
        assertThat(result.isFailure).isTrue()
    }

    @Test
    fun `register ko no token, Firebase does not deliver the installation id`() = runTest {
        val firebasePushProvider = createFirebasePushProvider(
            firebaseStore = InMemoryFirebaseStore(
                installationId = null
            ),
            registerFirebaseSession = FakeRegisterFirebaseSession { Result.success(Unit) },
            pusherSubscriber = FakePusherSubscriber(
                registerPusherResult = { _, _, _, _ -> Result.success(Unit) }
            )
        )
        val result = firebasePushProvider.registerWith(FakeMatrixClient(), Distributor("value", "Name"))
        assertThat(result.isFailure).isTrue()
    }

    @Test
    fun `register asks Firebase for the installation id when it is not known`() = runTest {
        val firebaseStore = InMemoryFirebaseStore(installationId = null)
        val registerFirebaseSessionLambda = lambdaRecorder<Result<Unit>> {
            // Firebase delivers the installation id through FirebaseMessagingService.onRegistered
            firebaseStore.storeInstallationId("aToken")
            Result.success(Unit)
        }
        val registerPusherResultLambda = lambdaRecorder<MatrixClient, String, String, PushKeySet, Result<Unit>> { _, _, _, _ -> Result.success(Unit) }
        val matrixClient = FakeMatrixClient()
        val firebasePushProvider = createFirebasePushProvider(
            firebaseStore = firebaseStore,
            registerFirebaseSession = FakeRegisterFirebaseSession(registerFirebaseSessionLambda),
            pusherSubscriber = FakePusherSubscriber(
                registerPusherResult = registerPusherResultLambda
            )
        )
        val result = firebasePushProvider.registerWith(matrixClient, Distributor("value", "Name"))
        assertThat(result).isEqualTo(Result.success(Unit))
        registerFirebaseSessionLambda.assertions().isCalledOnce()
        registerPusherResultLambda.assertions()
            .isCalledOnce()
            .with(value(matrixClient), value("aToken"), value(A_FIREBASE_GATEWAY), value(GatewayMessages.phone().publicKeySet))
    }

    @Test
    fun `register ko no token, Firebase registration does not complete`() = runTest {
        val firebasePushProvider = createFirebasePushProvider(
            firebaseStore = InMemoryFirebaseStore(
                installationId = null
            ),
            registerFirebaseSession = { awaitCancellation() },
        )
        val result = firebasePushProvider.registerWith(FakeMatrixClient(), Distributor("value", "Name"))
        assertThat(result.isFailure).isTrue()
        assertThat(currentTime).isEqualTo(15_000)
    }

    @Test
    fun `concurrent registrations ask Firebase for the installation id only once`() = runTest {
        val firebaseStore = InMemoryFirebaseStore(installationId = null)
        var registerFirebaseSessionCount = 0
        val registerPusherResultLambda = lambdaRecorder<MatrixClient, String, String, PushKeySet, Result<Unit>> { _, _, _, _ -> Result.success(Unit) }
        val firebasePushProvider = createFirebasePushProvider(
            firebaseStore = firebaseStore,
            registerFirebaseSession = {
                registerFirebaseSessionCount++
                delay(1_000)
                // Firebase delivers the installation id through FirebaseMessagingService.onRegistered
                firebaseStore.storeInstallationId("aToken")
                Result.success(Unit)
            },
            pusherSubscriber = FakePusherSubscriber(
                registerPusherResult = registerPusherResultLambda
            )
        )
        val results = List(3) {
            async { firebasePushProvider.registerWith(FakeMatrixClient(), Distributor("value", "Name")) }
        }.map { it.await() }
        assertThat(results).containsExactly(Result.success(Unit), Result.success(Unit), Result.success(Unit))
        assertThat(registerFirebaseSessionCount).isEqualTo(1)
        registerPusherResultLambda.assertions().isCalledExactly(3)
    }

    @Test
    fun `register ko error`() = runTest {
        val firebasePushProvider = createFirebasePushProvider(
            firebaseStore = InMemoryFirebaseStore(
                installationId = "aToken"
            ),
            pusherSubscriber = FakePusherSubscriber(
                registerPusherResult = { _, _, _, _ -> Result.failure(AN_EXCEPTION) }
            )
        )
        val result = firebasePushProvider.registerWith(FakeMatrixClient(), Distributor("value", "Name"))
        assertThat(result.isFailure).isTrue()
    }

    @Test
    fun `unregister ok`() = runTest {
        val matrixClient = FakeMatrixClient()
        val unregisterPusherResultLambda = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val firebasePushProvider = createFirebasePushProvider(
            firebaseStore = InMemoryFirebaseStore(
                installationId = "aToken"
            ),
            pusherSubscriber = FakePusherSubscriber(
                unregisterPusherResult = unregisterPusherResultLambda
            )
        )
        val result = firebasePushProvider.unregister(matrixClient)
        assertThat(result).isEqualTo(Result.success(Unit))
        unregisterPusherResultLambda.assertions()
            .isCalledOnce()
            .with(value(matrixClient), value("aToken"), value(A_FIREBASE_GATEWAY))
    }

    @Test
    fun `unregister no token - in this case, the error is ignored`() = runTest {
        val firebasePushProvider = createFirebasePushProvider(
            firebaseStore = InMemoryFirebaseStore(
                installationId = null
            ),
        )
        val result = firebasePushProvider.unregister(FakeMatrixClient())
        assertThat(result.isSuccess).isTrue()
    }

    @Test
    fun `unregister ko error`() = runTest {
        val firebasePushProvider = createFirebasePushProvider(
            firebaseStore = InMemoryFirebaseStore(
                installationId = "aToken"
            ),
            pusherSubscriber = FakePusherSubscriber(
                unregisterPusherResult = { _, _, _ -> Result.failure(AN_EXCEPTION) }
            )
        )
        val result = firebasePushProvider.unregister(FakeMatrixClient())
        assertThat(result.isFailure).isTrue()
    }

    @Test
    fun `getCurrentUserPushConfig no push ket`() = runTest {
        val firebasePushProvider = createFirebasePushProvider(
            firebaseStore = InMemoryFirebaseStore(
                installationId = null
            )
        )
        val result = firebasePushProvider.getPushConfig(A_SESSION_ID)
        assertThat(result).isNull()
    }

    @Test
    fun `getCurrentUserPushConfig ok`() = runTest {
        val firebasePushProvider = createFirebasePushProvider(
            firebaseStore = InMemoryFirebaseStore(
                installationId = "aToken"
            ),
        )
        val result = firebasePushProvider.getPushConfig(A_SESSION_ID)
        assertThat(result).isEqualTo(Config(A_FIREBASE_GATEWAY, "aToken", GatewayMessages.phone().publicKeySet))
    }

    @Test
    fun `getCurrentUserPushConfig no keys`() = runTest {
        val firebasePushProvider = createFirebasePushProvider(
            firebaseStore = InMemoryFirebaseStore(installationId = "aToken"),
            firebasePushKeys = FakeFirebasePushKeys(keys = null),
        )
        assertThat(firebasePushProvider.getPushConfig(A_SESSION_ID)).isNull()
    }

    @Test
    fun `rotateToken invokes the FirebaseMessagingSessionRotator`() = runTest {
        val lambda = lambdaRecorder<Result<Unit>> { Result.success(Unit) }
        val firebasePushProvider = createFirebasePushProvider(
            rotateFirebaseSession = FakeRotateFirebaseSession(lambda),
        )
        firebasePushProvider.rotateToken()
        lambda.assertions().isCalledOnce()
    }

    @Test
    fun `canRotateToken should return true`() = runTest {
        val firebasePushProvider = createFirebasePushProvider()
        assertThat(firebasePushProvider.canRotateToken()).isTrue()
    }

    // Telement: only this device can read its pushes (TL-NTF-016)
    @Test
    fun `register ko no keys`() = runTest {
        val firebasePushProvider = createFirebasePushProvider(
            firebaseStore = InMemoryFirebaseStore(installationId = "aToken"),
            firebasePushKeys = FakeFirebasePushKeys(keys = null, makeKeys = { Result.failure(AN_EXCEPTION) }),
        )
        val result = firebasePushProvider.registerWith(FakeMatrixClient(), Distributor("value", "Name"))
        assertThat(result.exceptionOrNull()).isEqualTo(AN_EXCEPTION)
    }

    @Test
    fun `Firebase registers by itself only once a session uses it`() = runTest {
        for (installationId in listOf("aToken", null)) {
            val autoInit = mutableListOf<Boolean>()
            val firebaseStore = InMemoryFirebaseStore(installationId)
            val firebasePushProvider = createFirebasePushProvider(
                firebaseStore = firebaseStore,
                registerFirebaseSession = FakeRegisterFirebaseSession {
                    assertThat(autoInit).isEmpty()
                    firebaseStore.storeInstallationId("aToken")
                    Result.success(Unit)
                },
                firebaseAutoInit = { autoInit += it },
                pusherSubscriber = FakePusherSubscriber(registerPusherResult = { _, _, _, _ -> Result.success(Unit) }),
            )
            assertThat(autoInit).isEmpty()
            firebasePushProvider.registerWith(FakeMatrixClient(), Distributor("value", "Name"))
            assertThat(autoInit).containsExactly(true)
        }
    }

    @Test
    fun `the registration with Google and the keys go with the last session that uses Firebase, also when Google can't be reached`() = runTest {
        for (unregisterResult in listOf(Result.success(Unit), Result.failure(AN_EXCEPTION), null)) {
            val pushProviderNames = mutableMapOf(A_SESSION_ID to FirebaseConfig.NAME, A_SESSION_ID_2 to FirebaseConfig.NAME, A_USER_ID_3 to "Other")
            val sessionStore = InMemorySessionStore(initialList = pushProviderNames.keys.map { aSessionData(it.value) })
            val firebasePushKeys = FakeFirebasePushKeys()
            val firebaseStore = InMemoryFirebaseStore("aToken")
            val autoInit = mutableListOf<Boolean>()
            var unregistrations = 0
            val firebasePushProvider = createFirebasePushProvider(
                appCoroutineScope = backgroundScope,
                firebaseStore = firebaseStore,
                firebasePushKeys = firebasePushKeys,
                sessionStore = sessionStore,
                userPushStoreFactory = FakeUserPushStoreFactory { FakeUserPushStore(pushProviderName = pushProviderNames[it]) },
                firebaseAutoInit = { autoInit += it },
                unregisterFirebaseSession = {
                    unregistrations++
                    unregisterResult ?: awaitCancellation()
                },
            )

            sessionStore.removeSession(A_SESSION_ID.value)
            firebasePushProvider.onSessionDeleted(A_SESSION_ID)
            runCurrent()
            assertThat(firebasePushKeys.get()).isNotNull()
            assertThat(firebaseStore.getInstallationId()).isEqualTo("aToken")
            assertThat(autoInit).isEmpty()
            assertThat(unregistrations).isEqualTo(0)

            // It chooses another push provider
            pushProviderNames[A_SESSION_ID_2] = "Other"
            firebasePushProvider.onSessionLeft(A_SESSION_ID_2)
            assertThat(firebasePushKeys.get()).isNull()
            assertThat(firebaseStore.getInstallationId()).isNull()
            assertThat(autoInit).containsExactly(false)
            // The rest of the sign-out doesn't wait for Google
            assertThat(currentTime).isEqualTo(0)
            runCurrent()
            assertThat(unregistrations).isEqualTo(1)
        }
    }

    @Test
    fun `signing out doesn't wait for Google`() = runTest {
        val firebasePushKeys = FakeFirebasePushKeys()
        val firebaseStore = InMemoryFirebaseStore("aToken")
        val autoInit = mutableListOf<Boolean>()
        val firebasePushProvider = createFirebasePushProvider(
            appCoroutineScope = backgroundScope,
            firebaseStore = firebaseStore,
            firebasePushKeys = firebasePushKeys,
            firebaseAutoInit = { autoInit += it },
            unregisterFirebaseSession = { awaitCancellation() },
        )
        firebasePushProvider.onSessionDeleted(A_SESSION_ID)
        assertThat(currentTime).isEqualTo(0)
        assertThat(firebasePushKeys.get()).isNull()
        assertThat(firebaseStore.getInstallationId()).isNull()
        assertThat(autoInit).containsExactly(false)
    }

    @Test
    fun `an account that comes back to Firebase gets a new installation ID once the old one is deleted`() = runTest {
        val firebaseStore = InMemoryFirebaseStore("aToken")
        val steps = mutableListOf<String>()
        val firebasePushProvider = createFirebasePushProvider(
            appCoroutineScope = backgroundScope,
            firebaseStore = firebaseStore,
            firebasePushKeys = FakeFirebasePushKeys(makeKeys = { Result.success(GatewayMessages.phone()) }),
            registerFirebaseSession = FakeRegisterFirebaseSession {
                steps += "registered with Google"
                firebaseStore.storeInstallationId("aNewToken")
                Result.success(Unit)
            },
            unregisterFirebaseSession = {
                steps += "unregistering"
                delay(1_000)
                steps += "unregistered"
                Result.success(Unit)
            },
            pusherSubscriber = FakePusherSubscriber(
                registerPusherResult = { _, pushKey, _, _ ->
                    steps += "pusher with $pushKey"
                    Result.success(Unit)
                },
            ),
        )
        firebasePushProvider.onSessionDeleted(A_SESSION_ID)
        runCurrent()
        firebasePushProvider.registerWith(FakeMatrixClient(), Distributor("value", "Name"))
        assertThat(steps).containsExactly("unregistering", "unregistered", "registered with Google", "pusher with aNewToken").inOrder()
    }

    @Test
    fun `the new registration of an account that comes back to Firebase at once is kept`() = runTest {
        val firebaseStore = InMemoryFirebaseStore("aToken")
        var unregistrations = 0
        val firebasePushProvider = createFirebasePushProvider(
            appCoroutineScope = backgroundScope,
            firebaseStore = firebaseStore,
            firebasePushKeys = FakeFirebasePushKeys(makeKeys = { Result.success(GatewayMessages.phone()) }),
            registerFirebaseSession = FakeRegisterFirebaseSession {
                assertThat(unregistrations).isEqualTo(0)
                firebaseStore.storeInstallationId("aNewToken")
                Result.success(Unit)
            },
            unregisterFirebaseSession = {
                unregistrations++
                Result.success(Unit)
            },
            pusherSubscriber = FakePusherSubscriber(registerPusherResult = { _, _, _, _ -> Result.success(Unit) }),
        )
        firebasePushProvider.onSessionDeleted(A_SESSION_ID)
        firebasePushProvider.registerWith(FakeMatrixClient(), Distributor("value", "Name"))
        runCurrent()
        assertThat(unregistrations).isEqualTo(0)
        assertThat(firebaseStore.getInstallationId()).isEqualTo("aNewToken")
    }

    private fun createFirebasePushProvider(
        appCoroutineScope: CoroutineScope = TestScope(),
        firebaseStore: FirebaseStore = InMemoryFirebaseStore(),
        pusherSubscriber: PusherSubscriber = FakePusherSubscriber(),
        isPlayServiceAvailable: IsPlayServiceAvailable = FakeIsPlayServiceAvailable(false),
        rotateFirebaseSession: RotateFirebaseSession = FakeRotateFirebaseSession(),
        registerFirebaseSession: RegisterFirebaseSession = FakeRegisterFirebaseSession(),
        unregisterFirebaseSession: UnregisterFirebaseSession = UnregisterFirebaseSession { lambdaError() },
        firebaseAutoInit: FirebaseAutoInit = FirebaseAutoInit {},
        firebaseGatewayProvider: FirebaseGatewayProvider = FakeFirebaseGatewayProvider(),
        firebasePushKeys: FirebasePushKeys = FakeFirebasePushKeys(),
        sessionStore: SessionStore = InMemorySessionStore(),
        userPushStoreFactory: UserPushStoreFactory = FakeUserPushStoreFactory(),
    ): FirebasePushProvider {
        return FirebasePushProvider(
            appCoroutineScope = appCoroutineScope,
            firebaseStore = firebaseStore,
            pusherSubscriber = pusherSubscriber,
            isPlayServiceAvailable = isPlayServiceAvailable,
            rotateFirebaseSession = rotateFirebaseSession,
            registerFirebaseSession = registerFirebaseSession,
            unregisterFirebaseSession = unregisterFirebaseSession,
            firebaseAutoInit = firebaseAutoInit,
            firebaseGatewayProvider = firebaseGatewayProvider,
            firebasePushKeys = firebasePushKeys,
            sessionStore = sessionStore,
            userPushStoreFactory = userPushStoreFactory,
        )
    }
}
