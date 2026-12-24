/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.homeserver

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustSession
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiClient
import io.element.android.libraries.matrix.test.A_USER_ID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okhttp3.Call
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.junit.Test
import org.matrix.rustcomponents.sdk.Client
import org.matrix.rustcomponents.sdk.Session
import java.io.IOException

private const val A_TYPE = "org.example.custom"
private const val A_CONTENT = """{"key": "value"}"""
private const val A_TOKEN = "syt_the_first_token"
private const val A_REFRESHED_TOKEN = "syt_the_refreshed_token"

class HomeserverAccountDataTest {
    @Test
    fun `asks the session's homeserver, with the token in the header alone, and gives the answer as it is`() = runTest {
        val homeserver = TestHomeserver(200 to A_CONTENT)

        assertThat(homeserver.accountData().get(A_TYPE)).isEqualTo(A_CONTENT)

        val request = homeserver.requests.single()
        assertThat(request.method).isEqualTo("GET")
        assertThat(request.url.toString()).isEqualTo("https://matrix.example.org/_matrix/client/v3/user/@alice:server.org/account_data/$A_TYPE")
        assertThat(request.header("Authorization")).isEqualTo("Bearer $A_TOKEN")
    }

    @Test
    fun `keeps the homeserver's own path and encodes the type`() = runTest {
        val homeserver = TestHomeserver(200 to A_CONTENT, 200 to A_CONTENT)

        homeserver.accountData(aSession(homeserverUrl = "https://example.org/matrix")).get("a/b?c#d e%")
        homeserver.accountData(aSession(homeserverUrl = "https://example.org/matrix/?query#fragment")).get(A_TYPE)

        assertThat(homeserver.requests.map { it.url.toString() }).containsExactly(
            "https://example.org/matrix/_matrix/client/v3/user/@alice:server.org/account_data/a%2Fb%3Fc%23d%20e%25",
            "https://example.org/matrix/_matrix/client/v3/user/@alice:server.org/account_data/$A_TYPE",
        ).inOrder()
    }

    @Test
    fun `there is none only when the homeserver says so`() = runTest {
        assertThat(TestHomeserver(404 to anErrorBody("M_NOT_FOUND")).accountData().get(A_TYPE)).isNull()

        // A worker that doesn't know the path, and a proxy
        assertFailure(TestHomeserver(404 to anErrorBody("M_UNRECOGNIZED")), "The homeserver answered 404 M_UNRECOGNIZED")
        assertFailure(TestHomeserver(404 to "<html>Not found</html>"), "The homeserver answered 404")
    }

    @Test
    fun `every other answer is a failure after one request`() = runTest {
        assertFailure(TestHomeserver(302 to ""), "The homeserver answered 302")
        assertFailure(TestHomeserver(403 to anErrorBody("M_FORBIDDEN")), "The homeserver answered 403 M_FORBIDDEN")
        assertFailure(TestHomeserver(429 to anErrorBody("M_LIMIT_EXCEEDED")), "The homeserver answered 429 M_LIMIT_EXCEEDED")
        assertFailure(TestHomeserver(502 to "Bad gateway"), "The homeserver answered 502")
        assertFailure(TestHomeserver(401 to anErrorBody("M_USER_LOCKED")), "The homeserver answered 401 M_USER_LOCKED")
    }

    @Test
    fun `a failure never holds the token, even when the homeserver answers with it`() = runTest {
        val exception = assertFailure(TestHomeserver(500 to anErrorBody(A_TOKEN)), "The homeserver answered 500")

        assertThat(exception.stackTraceToString()).doesNotContain(A_TOKEN)
    }

    @Test
    fun `takes the token the SDK has refreshed meanwhile`() = runTest {
        val tokens = ArrayDeque(listOf(A_TOKEN, A_REFRESHED_TOKEN))
        val homeserver = TestHomeserver(401 to anErrorBody("M_UNKNOWN_TOKEN"), 200 to A_CONTENT)
        val client = FakeFfiClient(
            sessionResult = { aSession(accessToken = tokens.removeFirstOrNull() ?: A_REFRESHED_TOKEN) },
            ignoredUsersResult = { error("The SDK has nothing to refresh") },
        )

        assertThat(homeserver.accountData(client).get(A_TYPE)).isEqualTo(A_CONTENT)
        assertThat(homeserver.tokens()).containsExactly("Bearer $A_TOKEN", "Bearer $A_REFRESHED_TOKEN").inOrder()
    }

    @Test
    fun `has the SDK refresh the token and asks once more`() = runTest {
        var token = A_TOKEN
        val homeserver = TestHomeserver(401 to anErrorBody("M_UNKNOWN_TOKEN"), 401 to anErrorBody("M_UNKNOWN_TOKEN"))
        val client = FakeFfiClient(
            sessionResult = { aSession(accessToken = token) },
            ignoredUsersResult = {
                token = A_REFRESHED_TOKEN
                emptyList()
            },
        )

        assertFailure(homeserver, "The homeserver answered 401 M_UNKNOWN_TOKEN", client, requests = 2)
        assertThat(homeserver.tokens()).containsExactly("Bearer $A_TOKEN", "Bearer $A_REFRESHED_TOKEN").inOrder()
    }

    @Test
    fun `doesn't ask again with a token that the SDK couldn't refresh`() = runTest {
        val client = FakeFfiClient(
            session = aSession(),
            ignoredUsersResult = { error("The session has ended") },
        )

        assertFailure(TestHomeserver(401 to anErrorBody("M_UNKNOWN_TOKEN")), "The homeserver answered 401 M_UNKNOWN_TOKEN", client)
    }

    @Test
    fun `leaving stops the request`() = runTest {
        val started = CompletableDeferred<Call>()
        val callFactory = homeserverCallFactory { chain ->
            started.complete(chain.call())
            chain.call().waitUntilCanceled()
        }
        val job = launch { accountData(callFactory).get(A_TYPE) }

        val call = started.await()
        job.cancel()
        job.join()

        assertThat(call.isCanceled()).isTrue()
    }

    @Test
    fun `an answer that breaks off is a failure`() = runTest {
        val callFactory = homeserverCallFactory { chain ->
            val body = object : ForwardingSource(Buffer()) {
                override fun read(sink: Buffer, byteCount: Long): Long = throw IOException("Broken off")
            }
            chain.request().answer(200, body.buffer().asResponseBody())
        }

        val result = runCatchingExceptions { accountData(callFactory).get(A_TYPE) }

        assertThat(result.exceptionOrNull()).isInstanceOf(IOException::class.java)
    }

    private suspend fun assertFailure(
        homeserver: TestHomeserver,
        message: String,
        client: Client = FakeFfiClient(session = aSession(), ignoredUsersResult = { error("The token wasn't rejected") }),
        requests: Int = 1,
    ): Throwable {
        val exception = runCatchingExceptions { homeserver.accountData(client).get(A_TYPE) }.exceptionOrNull()
        assertThat(exception).hasMessageThat().isEqualTo(message)
        assertThat(homeserver.requests).hasSize(requests)
        return checkNotNull(exception)
    }

    private fun TestHomeserver.accountData(session: Session = aSession()) = accountData(callFactory, FakeFfiClient(session = session))

    private fun TestHomeserver.accountData(client: Client) = accountData(callFactory, client)

    private fun accountData(
        callFactory: HomeserverCallFactory,
        client: Client = FakeFfiClient(session = aSession()),
    ) = HomeserverAccountData(HomeserverApi(client, callFactory), A_USER_ID)

    private fun aSession(
        accessToken: String = A_TOKEN,
        homeserverUrl: String = "https://matrix.example.org/",
    ) = aRustSession(accessToken = accessToken).copy(homeserverUrl = homeserverUrl)
}

private fun Call.waitUntilCanceled(): Nothing {
    while (!isCanceled()) Thread.sleep(1)
    throw IOException("Canceled")
}
