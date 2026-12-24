/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.pushcrypto.PushKeySet
import io.element.android.libraries.androidutils.metadata.withReleaseBehavior
import io.element.android.libraries.matrix.api.core.DeviceId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.pusher.PushersService
import io.element.android.libraries.matrix.api.pusher.SetHttpPusherData
import io.element.android.libraries.matrix.api.pusher.UnsetHttpPusherData
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.A_DEVICE_ID
import io.element.android.libraries.matrix.test.A_SECRET
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID_2
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.pushers.FakePushersService
import io.element.android.libraries.push.impl.telement.FailedRegistrations
import io.element.android.libraries.pushproviders.test.aPushKeySet
import io.element.android.libraries.pushstore.api.UserPushStore
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import io.element.android.libraries.pushstore.api.clientsecret.PushClientSecret
import io.element.android.libraries.pushstore.api.telement.RegisteredPusher
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStore
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStoreFactory
import io.element.android.libraries.pushstore.test.userpushstore.clientsecret.FakePushClientSecret
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.libraries.sessionstorage.test.InMemorySessionStore
import io.element.android.libraries.sessionstorage.test.aSessionData
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import kotlinx.coroutines.test.runTest
import org.junit.Test

private const val A_TIME = 123L

class DefaultPusherSubscriberTest {
    private val failedRegistrations = FailedRegistrations()

    @Test
    fun `test register pusher OK`() = runTest {
        testRegisterPusher(
            currentPushKey = null,
            registerResult = Result.success(Unit),
        )
    }

    @Test
    fun `test re-register pusher OK`() = runTest {
        testRegisterPusher(
            currentPushKey = "aPushKey",
            registerResult = Result.success(Unit),
        )
    }

    @Test
    fun `test register pusher error`() = runTest {
        testRegisterPusher(
            currentPushKey = null,
            registerResult = Result.failure(AN_EXCEPTION),
        )
    }

    @Test
    fun `test re-register pusher error`() = runTest {
        testRegisterPusher(
            currentPushKey = "aPushKey",
            registerResult = Result.failure(AN_EXCEPTION),
        )
    }

    @Test
    fun `test register pusher with another session on the same server using the same push key uses append true`() = runTest {
        testRegisterPusher(
            currentPushKey = null,
            registerResult = Result.success(Unit),
            otherSessionPushKeys = mapOf(A_SESSION_ID_2 to "aPushKey"),
            expectedAppend = true,
        )
    }

    @Test
    fun `test register pusher with another session on the same server using another push key uses append false`() = runTest {
        testRegisterPusher(
            currentPushKey = null,
            registerResult = Result.success(Unit),
            otherSessionPushKeys = mapOf(A_SESSION_ID_2 to "anotherPushKey"),
            expectedAppend = false,
        )
    }

    @Test
    fun `test register pusher with another session on another server using the same push key uses append false`() = runTest {
        testRegisterPusher(
            currentPushKey = null,
            registerResult = Result.success(Unit),
            otherSessionPushKeys = mapOf(SessionId("@bob:other.org") to "aPushKey"),
            expectedAppend = false,
        )
    }

    @Test
    fun `test register pusher for a session without server name uses append false`() = runTest {
        var sessionIdWithoutServerName = A_SESSION_ID
        withReleaseBehavior {
            sessionIdWithoutServerName = SessionId("@alice:")
        }
        testRegisterPusher(
            currentPushKey = null,
            registerResult = Result.success(Unit),
            sessionId = sessionIdWithoutServerName,
            otherSessionPushKeys = mapOf(A_SESSION_ID_2 to "aPushKey"),
            expectedAppend = false,
        )
    }

    // Telement: turning notifications off keeps the pusher off (TL-NTF-016)
    @Test
    fun `test register pusher does nothing while notifications are off on this device`() = runTest {
        val userPushStore = FakeUserPushStore().apply { updateNotificationSwitch { it.copy(isOnHere = false) } }
        val result = createDefaultPusherSubscriber(
            userPushStoreFactory = FakeUserPushStoreFactory(userPushStore = { userPushStore }),
        ).registerPusher(
            // The default pushers service fails the test when it is asked for a pusher
            matrixClient = FakeMatrixClient(),
            pushKey = "aPushKey",
            gateway = "aGateway",
            keys = aPushKeySet(),
        )
        assertThat(result.isSuccess).isTrue()
        assertThat(userPushStore.getCurrentRegisteredPushKey()).isNull()
    }

    // Registering a pusher again would turn on one that another session has turned off (TL-NTF-016)
    @Test
    fun `a pusher that hasn't changed isn't registered again, and any change registers it`() = runTest {
        val setHttpPusherResult = lambdaRecorder<SetHttpPusherData, Result<Unit>> { Result.success(Unit) }
        val userPushStore = FakeUserPushStore()
        val register = registrationWith(
            userPushStore,
            FakePushersService(setHttpPusherResult = setHttpPusherResult, unsetHttpPusherResult = { Result.success(Unit) }),
        )

        repeat(2) { register("aPushKey", "aGateway", aPushKeySet()) }
        setHttpPusherResult.assertions().isCalledOnce()
        assertThat(userPushStore.getRegisteredPusher()?.seenAt).isEqualTo(A_TIME)

        repeat(2) { register("aPushKey", "anotherGateway", aPushKeySet()) }
        setHttpPusherResult.assertions().isCalledExactly(2)
        repeat(2) { register("aPushKey", "anotherGateway", aPushKeySet(p256dh = "anotherPublicKey")) }
        setHttpPusherResult.assertions().isCalledExactly(3)
        repeat(2) { register("anotherPushKey", "anotherGateway", aPushKeySet(p256dh = "anotherPublicKey")) }
        setHttpPusherResult.assertions().isCalledExactly(4)
    }

    @Test
    fun `a pusher that the homeserver didn't accept is registered again`() = runTest {
        var result = Result.failure<Unit>(AN_EXCEPTION)
        val setHttpPusherResult = lambdaRecorder<SetHttpPusherData, Result<Unit>> { result }
        val userPushStore = FakeUserPushStore()
        val register = registrationWith(userPushStore, FakePushersService(setHttpPusherResult = setHttpPusherResult))

        assertThat(register("aPushKey", "aGateway", aPushKeySet()).isFailure).isTrue()
        assertThat(userPushStore.getRegisteredPusher()?.fingerprint).isEmpty()
        assertThat(A_SESSION_ID in failedRegistrations).isTrue()

        result = Result.success(Unit)
        assertThat(register("aPushKey", "aGateway", aPushKeySet()).isSuccess).isTrue()
        setHttpPusherResult.assertions().isCalledExactly(2)
        assertThat(A_SESSION_ID in failedRegistrations).isFalse()
    }

    @Test
    fun `a late success with the registered pusher ends a failure`() = runTest {
        var result = Result.success(Unit)
        val register = registrationWith(FakeUserPushStore(), FakePushersService(setHttpPusherResult = { result }, unsetHttpPusherResult = { result }))
        register("aPushKey", "aGateway", aPushKeySet())
        result = Result.failure(AN_EXCEPTION)
        register("aNewPushKey", "aGateway", aPushKeySet())
        assertThat(A_SESSION_ID in failedRegistrations).isTrue()

        register("aPushKey", "aGateway", aPushKeySet())
        assertThat(A_SESSION_ID in failedRegistrations).isFalse()
    }

    @Test
    fun `a pusher that the homeserver may have though registering it failed is removed`() = runTest {
        val unset = mutableListOf<String>()
        var result = Result.failure<Unit>(AN_EXCEPTION)
        val userPushStore = FakeUserPushStore()
        val pushersService = FakePushersService(
            setHttpPusherResult = { result },
            unsetHttpPusherResult = {
                unset += it.pushKey
                Result.success(Unit)
            },
        )
        val register = registrationWith(userPushStore, pushersService)
        register("aLostPushKey", "aGateway", aPushKeySet())

        // The push app has another endpoint by now
        result = Result.success(Unit)
        register("aPushKey", "aGateway", aPushKeySet())
        assertThat(unset).containsExactly("aLostPushKey")

        // A new one fails, and the old one comes back
        result = Result.failure(AN_EXCEPTION)
        register("anotherPushKey", "aGateway", aPushKeySet())
        result = Result.success(Unit)
        register("aPushKey", "aGateway", aPushKeySet())
        assertThat(unset).containsExactly("aLostPushKey", "anotherPushKey").inOrder()
        assertThat(userPushStore.getCurrentRegisteredPushKey()).isEqualTo("aPushKey")
        assertThat(userPushStore.getRegisteredPusher()?.oldPushKeys).isEmpty()
    }

    @Test
    fun `a pusher that couldn't be removed is registered again, as another session may have turned it off`() = runTest {
        val setHttpPusherResult = lambdaRecorder<SetHttpPusherData, Result<Unit>> { Result.success(Unit) }
        val userPushStore = FakeUserPushStore()
        val pushersService = FakePushersService(setHttpPusherResult = setHttpPusherResult, unsetHttpPusherResult = { Result.failure(AN_EXCEPTION) })
        val register = registrationWith(userPushStore, pushersService)
        register("aPushKey", "aGateway", aPushKeySet())

        createDefaultPusherSubscriber(userPushStoreFactory = FakeUserPushStoreFactory { userPushStore })
            .unregisterPusher(FakeMatrixClient(pushersService = pushersService), "aPushKey", "aGateway")
        register("aPushKey", "aGateway", aPushKeySet())

        setHttpPusherResult.assertions().isCalledExactly(2)
    }

    @Test
    fun `the pusher of an old push key is removed after the new one is there, and tried again when that fails`() = runTest {
        val requests = mutableListOf<String>()
        var unsetResult = Result.failure<Unit>(AN_EXCEPTION)
        val pushersService = FakePushersService(
            setHttpPusherResult = {
                requests += "set ${it.pushKey}"
                Result.success(Unit)
            },
            unsetHttpPusherResult = {
                requests += "unset ${it.pushKey}"
                unsetResult
            },
        )
        val userPushStore = FakeUserPushStore().apply { setCurrentRegisteredPushKey("anOldPushKey") }
        val register = registrationWith(userPushStore, pushersService)

        assertThat(register("aPushKey", "aGateway", aPushKeySet()).isSuccess).isTrue()
        assertThat(requests).containsExactly("set aPushKey", "unset anOldPushKey").inOrder()
        assertThat(userPushStore.getCurrentRegisteredPushKey()).isEqualTo("aPushKey")

        unsetResult = Result.success(Unit)
        repeat(2) { register("aPushKey", "aGateway", aPushKeySet()) }
        assertThat(requests).containsExactly("set aPushKey", "unset anOldPushKey", "unset anOldPushKey").inOrder()
    }

    @Test
    fun `a push key that comes back isn't removed`() = runTest {
        val unsetHttpPusherResult = lambdaRecorder<UnsetHttpPusherData, Result<Unit>> { Result.failure(AN_EXCEPTION) }
        val userPushStore = FakeUserPushStore()
        val register = registrationWith(
            userPushStore,
            FakePushersService(setHttpPusherResult = { Result.success(Unit) }, unsetHttpPusherResult = unsetHttpPusherResult),
        )

        listOf("aPushKey", "anotherPushKey", "aPushKey").forEach { register(it, "aGateway", aPushKeySet()) }

        assertThat(userPushStore.getRegisteredPusher()?.oldPushKeys).containsExactly("anotherPushKey")
    }

    @Test
    fun `a new session registers its pusher, though the last one's store is left`() = runTest {
        val setHttpPusherResult = lambdaRecorder<SetHttpPusherData, Result<Unit>> { Result.success(Unit) }
        val userPushStore = FakeUserPushStore()
        val pushersService = FakePushersService(setHttpPusherResult = setHttpPusherResult)
        registrationWith(userPushStore, pushersService)("aPushKey", "aGateway", aPushKeySet())

        val register = registrationWith(userPushStore, pushersService, deviceId = DeviceId("ANOTHERDEVICE"))
        repeat(2) { register("aPushKey", "aGateway", aPushKeySet()) }

        setHttpPusherResult.assertions().isCalledExactly(2)
    }

    private fun registrationWith(
        userPushStore: UserPushStore,
        pushersService: PushersService,
        deviceId: DeviceId = A_DEVICE_ID,
    ): suspend (pushKey: String, gateway: String, keys: PushKeySet) -> Result<Unit> {
        val pusherSubscriber = createDefaultPusherSubscriber(
            pushClientSecret = FakePushClientSecret(getSecretForUserResult = { A_SECRET }),
            userPushStoreFactory = FakeUserPushStoreFactory(userPushStore = { userPushStore }),
        )
        val matrixClient = FakeMatrixClient(deviceId = deviceId, pushersService = pushersService)
        return { pushKey, gateway, keys -> pusherSubscriber.registerPusher(matrixClient, pushKey, gateway, keys) }
    }

    private suspend fun testRegisterPusher(
        currentPushKey: String?,
        registerResult: Result<Unit>,
        sessionId: SessionId = A_SESSION_ID,
        otherSessionPushKeys: Map<SessionId, String?> = emptyMap(),
        expectedAppend: Boolean = false,
    ) {
        val setHttpPusherResult = lambdaRecorder<SetHttpPusherData, Result<Unit>> { registerResult }
        val userPushStore = FakeUserPushStore().apply {
            setCurrentRegisteredPushKey(currentPushKey)
        }
        assertThat(userPushStore.getCurrentRegisteredPushKey()).isEqualTo(currentPushKey)
        val otherUserPushStores = otherSessionPushKeys.mapValues { (_, pushKey) ->
            FakeUserPushStore().apply {
                setCurrentRegisteredPushKey(pushKey)
            }
        }

        val matrixClient = FakeMatrixClient(
            sessionId = sessionId,
            pushersService = FakePushersService(
                setHttpPusherResult = setHttpPusherResult,
            ),
        )
        val defaultPusherSubscriber = createDefaultPusherSubscriber(
            pushClientSecret = FakePushClientSecret(
                getSecretForUserResult = { A_SECRET },
            ),
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { otherUserPushStores[it] ?: userPushStore },
            ),
            sessionStore = InMemorySessionStore(
                initialList = (listOf(sessionId) + otherSessionPushKeys.keys).map {
                    aSessionData(sessionId = it.value)
                },
            ),
        )
        val result = defaultPusherSubscriber.registerPusher(
            matrixClient = matrixClient,
            pushKey = "aPushKey",
            gateway = "aGateway",
            keys = aPushKeySet(p256dh = "aPublicKey", auth = "anAuthSecret"),
        )
        assertThat(result).isEqualTo(registerResult)
        setHttpPusherResult.assertions()
            .isCalledOnce()
            .with(
                value(
                    SetHttpPusherData(
                        pushKey = "aPushKey",
                        appId = BuildConfig.PUSHER_APP_ID,
                        url = "aGateway",
                        appDisplayName = "Telement",
                        deviceDisplayName = "Telement Android",
                        profileTag = null,
                        lang = "en",
                        defaultPayload = """{"cs":"$A_SECRET","p256dh":"aPublicKey","auth":"anAuthSecret"}""",
                        append = expectedAppend,
                    ),
                )
            )
        assertThat(userPushStore.getCurrentRegisteredPushKey()).isEqualTo(
            if (registerResult.isSuccess) "aPushKey" else currentPushKey
        )
    }

    @Test
    fun `test unregister pusher OK`() = runTest {
        testUnregisterPusher(
            currentPushKey = "aPushKey",
            unregisterResult = Result.success(Unit),
        )
    }

    @Test
    fun `test unregister pusher error`() = runTest {
        testUnregisterPusher(
            currentPushKey = "aPushKey",
            unregisterResult = Result.failure(AN_EXCEPTION),
        )
    }

    private suspend fun testUnregisterPusher(
        currentPushKey: String?,
        unregisterResult: Result<Unit>,
    ) {
        val unsetHttpPusherResult = lambdaRecorder<UnsetHttpPusherData, Result<Unit>> { unregisterResult }
        val pusher = RegisteredPusher(fingerprint = "aFingerprint", seenAt = A_TIME)
        val userPushStore = FakeUserPushStore().apply {
            setCurrentRegisteredPushKey(currentPushKey)
            updateRegisteredPusher { pusher }
        }
        assertThat(userPushStore.getCurrentRegisteredPushKey()).isEqualTo(currentPushKey)

        val matrixClient = FakeMatrixClient(
            pushersService = FakePushersService(
                unsetHttpPusherResult = unsetHttpPusherResult,
            ),
        )
        val defaultPusherSubscriber = createDefaultPusherSubscriber(
            pushClientSecret = FakePushClientSecret(
                getSecretForUserResult = { A_SECRET },
            ),
            userPushStoreFactory = FakeUserPushStoreFactory(
                userPushStore = { userPushStore },
            ),
        )
        val result = defaultPusherSubscriber.unregisterPusher(
            matrixClient = matrixClient,
            pushKey = "aPushKey",
            gateway = "aGateway",
        )
        assertThat(result).isEqualTo(unregisterResult)
        unsetHttpPusherResult.assertions()
            .isCalledOnce()
            .with(
                value(
                    UnsetHttpPusherData(
                        pushKey = "aPushKey",
                        appId = BuildConfig.PUSHER_APP_ID,
                    ),
                )
            )
        assertThat(userPushStore.getCurrentRegisteredPushKey()).isEqualTo(
            if (unregisterResult.isSuccess) null else currentPushKey
        )
        assertThat(userPushStore.getRegisteredPusher()).isEqualTo(if (unregisterResult.isSuccess) null else pusher.copy(fingerprint = ""))
        assertThat(matrixClient.sessionId in failedRegistrations).isEqualTo(unregisterResult.isFailure)
    }

    private fun createDefaultPusherSubscriber(
        userPushStoreFactory: UserPushStoreFactory = FakeUserPushStoreFactory(),
        pushClientSecret: PushClientSecret = FakePushClientSecret(),
        sessionStore: SessionStore = InMemorySessionStore(),
    ): DefaultPusherSubscriber {
        return DefaultPusherSubscriber(
            pushClientSecret = pushClientSecret,
            userPushStoreFactory = userPushStoreFactory,
            sessionStore = sessionStore,
            clock = FakeSystemClock(epochMillisResult = A_TIME),
            failedRegistrations = failedRegistrations,
        )
    }
}
