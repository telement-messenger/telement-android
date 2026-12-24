/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.homeserver

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.wire.RoomStateSync
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.telement.room.RawStateEvent
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustSession
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiClient
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID_3
import kotlinx.coroutines.test.runTest
import okhttp3.Request
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.junit.Test
import org.matrix.rustcomponents.sdk.Client

private const val A_TYPE = "im.ponies.room_emotes"
private const val A_TOKEN = "syt_the_first_token"
private const val A_REFRESHED_TOKEN = "syt_the_refreshed_token"

class HomeserverRoomStateTest {
    private val answer = """
        {
            "pos": "1",
            "rooms": {
                "$A_ROOM_ID": {"required_state": [{"type": "$A_TYPE", "state_key": "cats", "origin_server_ts": 1000, "content": {"images": {}}}]},
                "$A_ROOM_ID_2": {}
            }
        }
    """.trimIndent()

    @Test
    fun `asks for the rooms in one request that waits for nothing, and leaves out those without an answer`() = runTest {
        val homeserver = TestHomeserver(200 to answer)
        val roomIds = setOf(A_ROOM_ID, A_ROOM_ID_2, A_ROOM_ID_3)

        val events = homeserver.roomState().get(A_TYPE, roomIds)

        assertThat(events).containsExactly(
            A_ROOM_ID,
            listOf(RawStateEvent(stateKey = "cats", contentJson = """{"images":{}}""", timestamp = 1_000)),
            A_ROOM_ID_2,
            emptyList<RawStateEvent>(),
        )
        val request = homeserver.requests.single()
        assertThat(request.method).isEqualTo("POST")
        assertThat(request.url.toString()).isEqualTo("https://matrix.example.org/_matrix/client/unstable/org.matrix.simplified_msc3575/sync?timeout=0")
        assertThat(request.header("Authorization")).isEqualTo("Bearer $A_TOKEN")
        assertThat(request.bodyText()).isEqualTo(RoomStateSync.request(A_TYPE, roomIds.map { it.value }))
    }

    @Test
    fun `sends the same request once more with the refreshed token`() = runTest {
        var token = A_TOKEN
        val homeserver = TestHomeserver(401 to anErrorBody("M_UNKNOWN_TOKEN"), 200 to answer)
        val client = FakeFfiClient(
            sessionResult = { aSession(token) },
            ignoredUsersResult = {
                token = A_REFRESHED_TOKEN
                emptyList()
            },
        )

        assertThat(homeserver.roomState(client).get(A_TYPE, setOf(A_ROOM_ID)).keys).containsExactly(A_ROOM_ID)
        assertThat(homeserver.tokens()).containsExactly("Bearer $A_TOKEN", "Bearer $A_REFRESHED_TOKEN").inOrder()
        assertThat(homeserver.requests.map { it.bodyText() }.distinct()).hasSize(1)
    }

    @Test
    fun `every other answer is a failure after one request`() = runTest {
        val answers = listOf(
            "The homeserver answered 404 M_NOT_FOUND" to (404 to anErrorBody("M_NOT_FOUND")),
            "The homeserver answered 400 M_UNKNOWN_POS" to (400 to anErrorBody("M_UNKNOWN_POS")),
            "The homeserver answered 429 M_LIMIT_EXCEEDED" to (429 to anErrorBody("M_LIMIT_EXCEEDED")),
            "The homeserver answered 500" to (500 to anErrorBody(A_TOKEN)),
            "The homeserver's answer isn't a sync" to (200 to "{}"),
            "The homeserver's answer isn't a sync" to (200 to "<html>"),
        )
        for ((message, other) in answers) {
            val homeserver = TestHomeserver(other)

            val exception = runCatchingExceptions { homeserver.roomState().get(A_TYPE, setOf(A_ROOM_ID)) }.exceptionOrNull()

            assertThat(exception).hasMessageThat().isEqualTo(message)
            assertThat(homeserver.requests).hasSize(1)
        }
    }

    @Test
    fun `gives up on an answer without end`() = runTest {
        val callFactory = homeserverCallFactory { chain ->
            val endlessBody = object : ForwardingSource(Buffer()) {
                override fun read(sink: Buffer, byteCount: Long): Long {
                    sink.write(ByteArray(byteCount.toInt()))
                    return byteCount
                }
            }
            chain.request().answer(200, endlessBody.buffer().asResponseBody())
        }

        val exception = runCatchingExceptions {
            HomeserverRoomState(HomeserverApi(FakeFfiClient(session = aSession(A_TOKEN)), callFactory)).get(A_TYPE, setOf(A_ROOM_ID))
        }.exceptionOrNull()

        assertThat(exception).hasMessageThat().isEqualTo("The homeserver's answer is too large")
    }

    private fun TestHomeserver.roomState(client: Client = FakeFfiClient(session = aSession(A_TOKEN))) = HomeserverRoomState(HomeserverApi(client, callFactory))

    private fun aSession(accessToken: String) = aRustSession(accessToken = accessToken).copy(homeserverUrl = "https://matrix.example.org/")

    private fun Request.bodyText(): String = Buffer().also { checkNotNull(body).writeTo(it) }.readUtf8()
}
