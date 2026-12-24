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
import dev.hloth.telement.libraries.pushcrypto.WebPushKeys
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.A_USER_ID_3
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.push.test.FakePusherSubscriber
import io.element.android.libraries.pushproviders.api.PusherSubscriber
import io.element.android.libraries.pushproviders.firebase.telement.FakeFirebasePushKeys
import io.element.android.libraries.pushproviders.firebase.telement.FirebasePushKeys
import io.element.android.libraries.pushproviders.test.telement.GatewayMessages
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import io.element.android.libraries.pushstore.api.telement.RegisteredPusher
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStore
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStoreFactory
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.libraries.sessionstorage.test.InMemorySessionStore
import io.element.android.libraries.sessionstorage.test.aSessionData
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultFirebaseNewInstallationIdHandlerTest {
    @Test
    fun `when a new token is received it is stored in the firebase store`() = runTest {
        val firebaseStore = InMemoryFirebaseStore()
        assertThat(firebaseStore.getInstallationId()).isNull()
        val firebaseNewTokenHandler = createDefaultFirebaseNewTokenHandler(
            firebaseStore = firebaseStore,
        )
        firebaseNewTokenHandler.handle("aToken")
        assertThat(firebaseStore.getInstallationId()).isEqualTo("aToken")
    }

    @Test
    fun `when a new token is received, the handler registers the pusher again to all sessions using Firebase`() = runTest {
        val aMatrixClient1 = FakeMatrixClient(A_USER_ID)
        val aMatrixClient2 = FakeMatrixClient(A_USER_ID_2)
        val aMatrixClient3 = FakeMatrixClient(A_USER_ID_3)
        val registerPusherResult = lambdaRecorder<MatrixClient, String, String, PushKeySet, Result<Unit>> { _, _, _, _ -> Result.success(Unit) }
        val pusherSubscriber = FakePusherSubscriber(registerPusherResult = registerPusherResult)
        val firebaseNewTokenHandler = createDefaultFirebaseNewTokenHandler(
            sessionStore = InMemorySessionStore(
                initialList = listOf(
                    aSessionData(A_USER_ID.value),
                    aSessionData(A_USER_ID_2.value),
                    aSessionData(A_USER_ID_3.value),
                )
            ),
            matrixClientProvider = FakeMatrixClientProvider { sessionId ->
                when (sessionId) {
                    A_USER_ID -> Result.success(aMatrixClient1)
                    A_USER_ID_2 -> Result.success(aMatrixClient2)
                    A_USER_ID_3 -> Result.success(aMatrixClient3)
                    else -> Result.failure(IllegalStateException())
                }
            },
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { sessionId ->
                    when (sessionId) {
                        A_USER_ID -> FakeUserPushStore(pushProviderName = FirebaseConfig.NAME)
                        A_USER_ID_2 -> FakeUserPushStore(pushProviderName = "Other")
                        A_USER_ID_3 -> FakeUserPushStore(pushProviderName = FirebaseConfig.NAME)
                        else -> error("Unexpected sessionId: $sessionId")
                    }
                }
            ),
            pusherSubscriber = pusherSubscriber,
        )
        firebaseNewTokenHandler.handle("aToken")
        registerPusherResult.assertions()
            .isCalledExactly(2)
            .withSequence(
                listOf(value(aMatrixClient1), value("aToken"), value(A_FIREBASE_GATEWAY), value(GatewayMessages.phone().publicKeySet)),
                listOf(value(aMatrixClient3), value("aToken"), value(A_FIREBASE_GATEWAY), value(GatewayMessages.phone().publicKeySet)),
            )
    }

    @Test
    fun `when a new token is received, if the session cannot be restore, nothing happen`() = runTest {
        val registerPusherResult = lambdaRecorder<MatrixClient, String, String, PushKeySet, Result<Unit>> { _, _, _, _ -> Result.success(Unit) }
        val pusherSubscriber = FakePusherSubscriber(registerPusherResult = registerPusherResult)
        val firebaseNewTokenHandler = createDefaultFirebaseNewTokenHandler(
            sessionStore = InMemorySessionStore(
                initialList = listOf(aSessionData(A_USER_ID.value))
            ),
            matrixClientProvider = FakeMatrixClientProvider {
                Result.failure(IllegalStateException())
            },
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { _ ->
                    FakeUserPushStore(pushProviderName = FirebaseConfig.NAME)
                }
            ),
            pusherSubscriber = pusherSubscriber,
        )
        firebaseNewTokenHandler.handle("aToken")
        registerPusherResult.assertions()
            .isNeverCalled()
    }

    @Test
    fun `when a new token is received, error when registering the pusher is ignored`() = runTest {
        val aMatrixClient1 = FakeMatrixClient(A_USER_ID)
        val registerPusherResult = lambdaRecorder<MatrixClient, String, String, PushKeySet, Result<Unit>> { _, _, _, _ -> Result.failure(AN_EXCEPTION) }
        val pusherSubscriber = FakePusherSubscriber(registerPusherResult = registerPusherResult)
        val firebaseNewTokenHandler = createDefaultFirebaseNewTokenHandler(
            sessionStore = InMemorySessionStore(
                initialList = listOf(aSessionData(A_USER_ID.value))
            ),
            matrixClientProvider = FakeMatrixClientProvider {
                Result.success(aMatrixClient1)
            },
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { _ ->
                    FakeUserPushStore(pushProviderName = FirebaseConfig.NAME)
                }
            ),
            pusherSubscriber = pusherSubscriber,
        )
        firebaseNewTokenHandler.handle("aToken")
        registerPusherResult.assertions()
        registerPusherResult.assertions()
            .isCalledOnce()
            .with(value(aMatrixClient1), value("aToken"), value(A_FIREBASE_GATEWAY), value(GatewayMessages.phone().publicKeySet))
    }

    // Telement: the sessions share the keys, so new ones made for one of them have to reach all homeservers (TL-NTF-016)
    @Test
    fun `new keys go to every session that uses Firebase`() = runTest {
        val newKeys = WebPushKeys.generate()
        val firebasePushKeys = FakeFirebasePushKeys(keys = null, makeKeys = { Result.success(newKeys) })
        val registered = mutableMapOf<SessionId, PushKeySet>()
        val firebaseNewTokenHandler = createDefaultFirebaseNewTokenHandler(
            sessionStore = InMemorySessionStore(initialList = listOf(aSessionData(A_USER_ID.value), aSessionData(A_USER_ID_2.value))),
            matrixClientProvider = FakeMatrixClientProvider { Result.success(FakeMatrixClient(it)) },
            userPushStoreFactory = FakeUserPushStoreFactory { FakeUserPushStore(pushProviderName = FirebaseConfig.NAME) },
            pusherSubscriber = FakePusherSubscriber(
                registerPusherResult = { client, _, _, keys ->
                    registered[client.sessionId] = keys
                    Result.success(Unit)
                },
            ),
            firebasePushKeys = firebasePushKeys,
        )

        firebasePushKeys.getOrCreate()
        firebaseNewTokenHandler.handle("aToken")

        assertThat(registered).containsExactly(A_USER_ID, newKeys.publicKeySet, A_USER_ID_2, newKeys.publicKeySet)
    }

    @Test
    fun `sessions whose pusher has changed or can't be registered may have missed pushes`() = runTest {
        val fingerprint = "aFingerprint"
        for ((newFingerprint, mayHaveMissed) in listOf(fingerprint to false, "aNewFingerprint" to true, null to true)) {
            for (hadPusher in listOf(true, false)) {
                val userPushStore = FakeUserPushStore(pushProviderName = FirebaseConfig.NAME)
                if (hadPusher) userPushStore.updateRegisteredPusher { RegisteredPusher(fingerprint = fingerprint) }
                val firebaseNewTokenHandler = createDefaultFirebaseNewTokenHandler(
                    sessionStore = InMemorySessionStore(initialList = listOf(aSessionData(A_USER_ID.value))),
                    matrixClientProvider = FakeMatrixClientProvider { Result.success(FakeMatrixClient(it)) },
                    userPushStoreFactory = FakeUserPushStoreFactory { userPushStore },
                    pusherSubscriber = object : PusherSubscriber by FakePusherSubscriber() {
                        override suspend fun registerPusher(matrixClient: MatrixClient, pushKey: String, gateway: String, keys: PushKeySet): Result<Unit> {
                            if (newFingerprint == null) return Result.failure(AN_EXCEPTION)
                            userPushStore.updateRegisteredPusher { RegisteredPusher(fingerprint = newFingerprint) }
                            return Result.success(Unit)
                        }
                    },
                )
                val sessionIds = firebaseNewTokenHandler.handle("aToken")
                assertThat(sessionIds).isEqualTo(if (hadPusher && mayHaveMissed) listOf(A_USER_ID) else emptyList<SessionId>())
            }
        }
    }

    private fun createDefaultFirebaseNewTokenHandler(
        pusherSubscriber: PusherSubscriber = FakePusherSubscriber(),
        sessionStore: SessionStore = InMemorySessionStore(),
        userPushStoreFactory: UserPushStoreFactory = FakeUserPushStoreFactory(),
        matrixClientProvider: MatrixClientProvider = FakeMatrixClientProvider(),
        firebaseStore: FirebaseStore = InMemoryFirebaseStore(),
        firebaseGatewayProvider: FirebaseGatewayProvider = FakeFirebaseGatewayProvider(),
        firebasePushKeys: FirebasePushKeys = FakeFirebasePushKeys(),
    ): FirebaseNewInstallationIdHandler {
        return DefaultFirebaseNewInstallationIdHandler(
            pusherSubscriber = pusherSubscriber,
            sessionStore = sessionStore,
            userPushStoreFactory = userPushStoreFactory,
            matrixClientProvider = matrixClientProvider,
            firebaseStore = firebaseStore,
            firebaseGatewayProvider = firebaseGatewayProvider,
            firebasePushKeys = firebasePushKeys,
        )
    }
}
