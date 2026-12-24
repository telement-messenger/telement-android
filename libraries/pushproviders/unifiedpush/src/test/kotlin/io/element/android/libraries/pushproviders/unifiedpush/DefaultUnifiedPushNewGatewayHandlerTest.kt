/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.pushcrypto.PushKeySet
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.A_SECRET
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.push.api.PushService
import io.element.android.libraries.push.test.FakePushService
import io.element.android.libraries.push.test.FakePusherSubscriber
import io.element.android.libraries.pushproviders.api.PusherSubscriber
import io.element.android.libraries.pushproviders.test.aPushKeySet
import io.element.android.libraries.pushproviders.unifiedpush.telement.EndpointRefused
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import io.element.android.libraries.pushstore.api.clientsecret.PushClientSecret
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStore
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStoreFactory
import io.element.android.libraries.pushstore.test.userpushstore.clientsecret.FakePushClientSecret
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultUnifiedPushNewGatewayHandlerTest {
    @Test
    fun `error when fail to retrieve the session`() = runTest {
        val defaultUnifiedPushNewGatewayHandler = createDefaultUnifiedPushNewGatewayHandler(
            pushClientSecret = FakePushClientSecret(
                getUserIdFromSecretResult = { null }
            )
        )
        val result = defaultUnifiedPushNewGatewayHandler.handle(
            endpoint = "aEndpoint",
            pushGateway = "aPushGateway",
            clientSecret = A_SECRET,
            keys = aPushKeySet(), // Telement: only this device can read its pushes (TL-NTF-016)
        )
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)
        assertThat(result.exceptionOrNull()?.message).isEqualTo("Unable to retrieve session")
    }

    @Test
    fun `error when the session is not using UnifiedPush`() = runTest {
        val defaultUnifiedPushNewGatewayHandler = createDefaultUnifiedPushNewGatewayHandler(
            pushClientSecret = FakePushClientSecret(
                getUserIdFromSecretResult = { A_USER_ID }
            ),
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { FakeUserPushStore(pushProviderName = "other") }
            )
        )
        val result = defaultUnifiedPushNewGatewayHandler.handle(
            endpoint = "aEndpoint",
            pushGateway = "aPushGateway",
            clientSecret = A_SECRET,
            keys = aPushKeySet(),
        )
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)
        assertThat(result.exceptionOrNull()?.message).isEqualTo("This session is not using UnifiedPush pusher")
    }

    @Test
    fun `error when the registration fails`() = runTest {
        val aMatrixClient = FakeMatrixClient()
        val defaultUnifiedPushNewGatewayHandler = createDefaultUnifiedPushNewGatewayHandler(
            pushClientSecret = FakePushClientSecret(
                getUserIdFromSecretResult = { A_USER_ID }
            ),
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { FakeUserPushStore(pushProviderName = UnifiedPushConfig.NAME) }
            ),
            pusherSubscriber = FakePusherSubscriber(
                registerPusherResult = { _, _, _, _ -> Result.failure(IllegalStateException("an error")) }
            ),
            matrixClientProvider = FakeMatrixClientProvider { Result.success(aMatrixClient) },
        )
        val result = defaultUnifiedPushNewGatewayHandler.handle(
            endpoint = "aEndpoint",
            pushGateway = "aPushGateway",
            clientSecret = A_SECRET,
            keys = aPushKeySet(),
        )
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)
        assertThat(result.exceptionOrNull()?.message).isEqualTo("an error")
    }

    @Test
    fun `happy path`() = runTest {
        val aMatrixClient = FakeMatrixClient()
        val lambda = lambdaRecorder { _: MatrixClient, _: String, _: String, _: PushKeySet ->
            Result.success(Unit)
        }
        val defaultUnifiedPushNewGatewayHandler = createDefaultUnifiedPushNewGatewayHandler(
            pushClientSecret = FakePushClientSecret(
                getUserIdFromSecretResult = { A_USER_ID }
            ),
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { FakeUserPushStore(pushProviderName = UnifiedPushConfig.NAME) }
            ),
            pusherSubscriber = FakePusherSubscriber(
                registerPusherResult = lambda
            ),
            matrixClientProvider = FakeMatrixClientProvider { Result.success(aMatrixClient) },
        )
        val result = defaultUnifiedPushNewGatewayHandler.handle(
            endpoint = "aEndpoint",
            pushGateway = "aPushGateway",
            clientSecret = A_SECRET,
            keys = aPushKeySet(),
        )
        assertThat(result).isEqualTo(Result.success(Unit))
        lambda.assertions()
            .isCalledOnce()
            .with(value(aMatrixClient), value("aEndpoint"), value("aPushGateway"), value(aPushKeySet()))
    }

    @Test
    fun `a refused endpoint takes the pusher of the one before it along, and the user is told if there was one`() = runTest {
        for ((removal, hadPusher) in listOf(Result.success(Unit), Result.failure(AN_EXCEPTION)).flatMap { listOf(it to true, it to false) }) {
            val aMatrixClient = FakeMatrixClient()
            val userPushStore = FakeUserPushStore(pushProviderName = UnifiedPushConfig.NAME)
            userPushStore.setCurrentRegisteredPushKey("aPushKey".takeIf { hadPusher })
            val told = mutableListOf<UserId>()
            val unregister = lambdaRecorder<MatrixClient, String, Boolean, Result<Unit>> { _, _, _ -> removal }
            val defaultUnifiedPushNewGatewayHandler = createDefaultUnifiedPushNewGatewayHandler(
                pushClientSecret = FakePushClientSecret(getUserIdFromSecretResult = { A_USER_ID }),
                userPushStoreFactory = FakeUserPushStoreFactory { userPushStore },
                matrixClientProvider = FakeMatrixClientProvider { Result.success(aMatrixClient) },
                unregisterUnifiedPushUseCase = FakeUnregisterUnifiedPushUseCase(unregisterLambda = unregister),
                pushService = FakePushService(onServiceUnregisteredResult = { told.add(it) }),
            )
            assertThat(defaultUnifiedPushNewGatewayHandler.refuse(A_SECRET).exceptionOrNull()).isInstanceOf(EndpointRefused::class.java)
            // The push app may send another endpoint, so it isn't told
            unregister.assertions().isCalledOnce().with(value(aMatrixClient), value(A_SECRET), value(false))
            assertThat(told).isEqualTo(if (hadPusher) listOf(A_USER_ID) else emptyList<UserId>())
        }
    }

    @Test
    fun `a refused endpoint changes nothing for a session that uses another push provider or doesn't exist`() = runTest {
        for (userId in listOf(A_USER_ID, null)) {
            val defaultUnifiedPushNewGatewayHandler = createDefaultUnifiedPushNewGatewayHandler(
                pushClientSecret = FakePushClientSecret(getUserIdFromSecretResult = { userId }),
                userPushStoreFactory = FakeUserPushStoreFactory { FakeUserPushStore(pushProviderName = "other") },
            )
            assertThat(defaultUnifiedPushNewGatewayHandler.refuse(A_SECRET).exceptionOrNull()).isInstanceOf(EndpointRefused::class.java)
        }
    }

    private fun createDefaultUnifiedPushNewGatewayHandler(
        pusherSubscriber: PusherSubscriber = FakePusherSubscriber(),
        userPushStoreFactory: UserPushStoreFactory = FakeUserPushStoreFactory(),
        pushClientSecret: PushClientSecret = FakePushClientSecret(),
        matrixClientProvider: MatrixClientProvider = FakeMatrixClientProvider(),
        unregisterUnifiedPushUseCase: UnregisterUnifiedPushUseCase = FakeUnregisterUnifiedPushUseCase(),
        pushService: PushService = FakePushService(),
    ): DefaultUnifiedPushNewGatewayHandler {
        return DefaultUnifiedPushNewGatewayHandler(
            pusherSubscriber = pusherSubscriber,
            userPushStoreFactory = userPushStoreFactory,
            pushClientSecret = pushClientSecret,
            matrixClientProvider = matrixClientProvider,
            unregisterUnifiedPushUseCase = unregisterUnifiedPushUseCase,
            pushService = pushService,
        )
    }
}
