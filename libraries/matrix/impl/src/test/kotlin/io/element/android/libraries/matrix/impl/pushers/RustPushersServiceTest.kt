/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.pushers

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.exception.ClientException
import io.element.android.libraries.matrix.api.pusher.SetHttpPusherData
import io.element.android.libraries.matrix.api.pusher.UnsetHttpPusherData
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustSession
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiClient
import io.element.android.libraries.matrix.impl.telement.homeserver.HomeserverApi
import io.element.android.libraries.matrix.impl.telement.homeserver.HomeserverPushers
import io.element.android.libraries.matrix.impl.telement.homeserver.TestHomeserver
import io.element.android.libraries.matrix.impl.telement.homeserver.anErrorBody
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rustcomponents.sdk.Client
import org.matrix.rustcomponents.sdk.NoHandle
import org.matrix.rustcomponents.sdk.PusherIdentifiers
import org.matrix.rustcomponents.sdk.ClientException as RustClientException

class RustPushersServiceTest {
    @Test
    fun `setPusher should invoke the client method`() = runTest {
        val sut = RustPushersService(
            client = FakeFfiClient(),
            dispatchers = testCoroutineDispatchers(),
            homeserverPushers = createHomeserverPushers(),
        )
        sut.setHttpPusher(
            setHttpPusherData = aSetHttpPusherData()
        ).getOrThrow()
    }

    @Test
    fun `unsetPusher should invoke the client method`() = runTest {
        val sut = RustPushersService(
            client = FakeFfiClient(),
            dispatchers = testCoroutineDispatchers(),
            homeserverPushers = createHomeserverPushers(),
        )
        sut.unsetHttpPusher(
            unsetHttpPusherData = aUnsetHttpPusherData(),
        ).getOrThrow()
    }

    // Telement: the settings say why the push app can't be changed (TL-NTF-016)
    @Test
    fun `unsetPusher should map the client's exception`() = runTest {
        val sut = RustPushersService(
            client = object : Client(NoHandle) {
                override suspend fun deletePusher(identifiers: PusherIdentifiers): Unit = throw RustClientException.Generic("message", "details")
            },
            dispatchers = testCoroutineDispatchers(),
            homeserverPushers = createHomeserverPushers(),
        )
        val result = sut.unsetHttpPusher(
            unsetHttpPusherData = aUnsetHttpPusherData(),
        )
        assertThat(result.exceptionOrNull()).isInstanceOf(ClientException::class.java)
    }

    @Test
    fun `hasPusher asks the homeserver`() = runTest {
        val list = """{"pushers":[{"app_id":"appId","pushkey":"pushKey","enabled":false}]}"""
        val homeserver = TestHomeserver(200 to list, 200 to list)
        val sut = RustPushersService(
            client = FakeFfiClient(),
            dispatchers = testCoroutineDispatchers(),
            homeserverPushers = createHomeserverPushers(homeserver),
        )
        assertThat(sut.hasHttpPusher(pushKey = "pushKey", appId = "appId")).isEqualTo(Result.success(true))
        assertThat(sut.hasHttpPusher(pushKey = "another", appId = "appId")).isEqualTo(Result.success(false))
        assertThat(homeserver.requests.first().url.encodedPath).isEqualTo("/_matrix/client/v3/pushers")
    }

    @Test
    fun `hasPusher fails when the homeserver gives no list, so that nothing counts as missing`() = runTest {
        for (answer in listOf(200 to "<html></html>", 404 to anErrorBody("M_NOT_FOUND"), 404 to anErrorBody("M_UNRECOGNIZED"), 502 to "")) {
            val sut = RustPushersService(
                client = FakeFfiClient(),
                dispatchers = testCoroutineDispatchers(),
                homeserverPushers = createHomeserverPushers(TestHomeserver(answer)),
            )
            assertThat(sut.hasHttpPusher(pushKey = "pushKey", appId = "appId").isFailure).isTrue()
        }
    }

    @Test
    fun `hasPusher makes no request while the session ends`() = runTest {
        val homeserver = TestHomeserver()
        val sut = RustPushersService(
            client = FakeFfiClient(),
            dispatchers = testCoroutineDispatchers(),
            homeserverPushers = createHomeserverPushers(homeserver, isSessionEnding = true),
        )
        assertThat(sut.hasHttpPusher(pushKey = "pushKey", appId = "appId").isFailure).isTrue()
        assertThat(homeserver.requests).isEmpty()
    }

    private fun createHomeserverPushers(
        homeserver: TestHomeserver = TestHomeserver(),
        isSessionEnding: Boolean = false,
    ) = HomeserverPushers(
        api = HomeserverApi(
            client = FakeFfiClient(session = aRustSession().copy(homeserverUrl = "https://matrix.example.org")),
            callFactory = homeserver.callFactory,
        ),
        isSessionEnding = { isSessionEnding },
    )
}

private fun aSetHttpPusherData(
    pushKey: String = "pushKey",
    appId: String = "appId",
    url: String = "url",
    defaultPayload: String = "defaultPayload",
    appDisplayName: String = "appDisplayName",
    deviceDisplayName: String = "deviceDisplayName",
    profileTag: String = "profileTag",
    lang: String = "lang",
    append: Boolean = false,
) = SetHttpPusherData(
    pushKey = pushKey,
    appId = appId,
    url = url,
    defaultPayload = defaultPayload,
    appDisplayName = appDisplayName,
    deviceDisplayName = deviceDisplayName,
    profileTag = profileTag,
    lang = lang,
    append = append,
)

private fun aUnsetHttpPusherData(
    pushKey: String = "pushKey",
    appId: String = "appId",
) = UnsetHttpPusherData(
    pushKey = pushKey,
    appId = appId,
)
