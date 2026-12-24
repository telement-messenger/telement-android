/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package dev.hloth.telement.libraries.accountdata.impl

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.services.appnavstate.test.FakeAppForegroundStateService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

private const val A_TYPE = "org.example.custom"

class DefaultGlobalAccountDataTest {
    private val changes = AccountDataChanges()
    private val appForegroundStateService = FakeAppForegroundStateService()

    @Test
    fun `read gives what was synced`() = runTest {
        val server = Server(synced = """{"a": 1}""", current = """{"a": 2}""")

        assertThat(createAccountData(server).read(A_TYPE).getOrThrow().toString()).isEqualTo("""{"a":1}""")
        assertThat(createAccountData(Server()).read(A_TYPE).getOrThrow()).isNull()
        assertThat(createAccountData(Server(synced = "[]")).read(A_TYPE).isFailure).isTrue()
    }

    @Test
    fun `update changes the homeserver's copy, not the older synced one, and keeps what it doesn't know`() = runTest {
        val server = Server(synced = """{"a": 1}""", current = """{"a": 2, "other": {"b": [1.0, null, "ü"]}}""")

        val result = createAccountData(server).update(A_TYPE) { it.with("mine", true) }

        assertThat(result.isSuccess).isTrue()
        assertThat(server.written).containsExactly("""{"a":2,"other":{"b":[1.0,null,"ü"]},"mine":true}""")
    }

    @Test
    fun `update starts from nothing only when neither the homeserver nor the sync has any`() = runTest {
        val empty = Server()
        createAccountData(empty).update(A_TYPE) { it.with("mine", 1) }
        assertThat(empty.written).containsExactly("""{"mine":1}""")

        val onlySynced = Server(synced = """{"list": ["a"]}""", current = null)
        createAccountData(onlySynced).update(A_TYPE) { it.with("mine", 1) }
        assertThat(onlySynced.written).containsExactly("""{"list":["a"],"mine":1}""")
    }

    @Test
    fun `update writes nothing without the homeserver's copy`() = runTest {
        val unreachable = Server(synced = """{"a": 1}""", fetchFailure = IllegalStateException("Offline"))
        assertThat(createAccountData(unreachable).update(A_TYPE) { it.with("mine", 1) }.isFailure).isTrue()
        assertThat(unreachable.written).isEmpty()

        for (malformed in listOf("[]", "", "<html>", "null")) {
            val server = Server(synced = """{"a": 1}""", current = malformed)
            assertThat(createAccountData(server).update(A_TYPE) { it.with("mine", 1) }.isFailure).isTrue()
            assertThat(server.written).isEmpty()
        }
    }

    @Test
    fun `update writes nothing when nothing changes`() = runTest {
        val server = Server(current = """{"a": 1}""")

        assertThat(createAccountData(server).update(A_TYPE) { null }.isSuccess).isTrue()

        assertThat(server.written).isEmpty()
    }

    @Test
    fun `update also writes what the homeserver has, as its answer can be older than the last change`() = runTest {
        val server = Server(current = """{"a": 1}""")

        assertThat(createAccountData(server).update(A_TYPE) { it.with("a", 1) }.isSuccess).isTrue()

        assertThat(server.written).containsExactly("""{"a":1}""")
    }

    @Test
    fun `two updates at once both land`() = runTest {
        val server = Server(current = """{"count": 1}""")
        val accountData = createAccountData(server, beforeFetch = { delay(100) })

        val updates = List(2) {
            async { accountData.update(A_TYPE) { content -> content.counted() } }
        }

        assertThat(updates.all { it.await().isSuccess }).isTrue()
        assertThat(server.written.last()).isEqualTo("""{"count":3}""")
    }

    @Test
    fun `an update waits for one that began before the session's graph was built again`() = runTest {
        val server = Server(current = """{"count": 1}""")
        val before = createAccountData(server, beforeFetch = { delay(100) })
        val after = createAccountData(server)

        val first = async { before.update(A_TYPE) { it.counted() } }
        runCurrent()
        after.update(A_TYPE) { it.counted() }

        assertThat(first.await().isSuccess).isTrue()
        assertThat(server.current).isEqualTo("""{"count":3}""")
    }

    @Test
    fun `a failed update doesn't stop the next one`() = runTest {
        val server = Server(current = """{"count": 1}""", writeFailure = IllegalStateException("Refused"))
        val accountData = createAccountData(server)

        assertThat(accountData.update(A_TYPE) { it.counted() }.isFailure).isTrue()
        assertThat(accountData.update(A_TYPE) { error("A change that fails") }.isFailure).isTrue()
        server.writeFailure = null
        assertThat(accountData.update(A_TYPE) { it.counted() }.isSuccess).isTrue()
        assertThat(server.current).isEqualTo("""{"count":2}""")
    }

    @Test
    fun `an answer that never comes doesn't hold up the next update forever`() = runTest {
        var isAnswering = false
        val server = Server(current = """{"count": 1}""")
        val accountData = createAccountData(server, beforeFetch = { if (!isAnswering) awaitCancellation() })

        val first = async { accountData.update(A_TYPE) { it.counted() } }
        val second = async { accountData.update(A_TYPE) { it.counted() } }
        runCurrent()
        isAnswering = true

        assertThat(first.await().isFailure).isTrue()
        assertThat(second.await().isSuccess).isTrue()
        assertThat(server.written).containsExactly("""{"count":2}""")
    }

    @Test
    fun `leaving doesn't break off a change that has begun`() = runTest {
        val fetchStarted = CompletableDeferred<Unit>()
        val server = Server(current = """{"count": 1}""")
        val accountData = createAccountData(
            server = server,
            beforeFetch = {
                fetchStarted.complete(Unit)
                delay(100)
            },
        )

        val caller = launch { accountData.update(A_TYPE) { it.counted() } }
        fetchStarted.await()
        caller.cancel()
        advanceTimeBy(1_000)

        assertThat(server.written).containsExactly("""{"count":2}""")
    }

    @Test
    fun `observe gives a change made elsewhere within half a minute`() = runTest {
        val server = Server(synced = """{"count": 1}""")

        createAccountData(server).observe(A_TYPE).distinctUntilChanged().test {
            assertThat(awaitItem().toString()).isEqualTo("""{"count":1}""")
            advanceTimeBy(31_000)
            expectNoEvents()

            server.synced = """{"count": 2}"""
            advanceTimeBy(30_000)
            assertThat(awaitItem().toString()).isEqualTo("""{"count":2}""")
        }
    }

    @Test
    fun `observe reads only in the foreground, and at once when the app comes back to it`() = runTest {
        val server = Server(synced = """{"count": 1}""")

        createAccountData(server).observe(A_TYPE).test {
            awaitItem()
            appForegroundStateService.givenIsInForeground(false)
            server.synced = """{"count": 2}"""
            advanceTimeBy(300_000)
            expectNoEvents()

            appForegroundStateService.givenIsInForeground(true)
            runCurrent()
            assertThat(awaitItem().toString()).isEqualTo("""{"count":2}""")
        }
    }

    @Test
    fun `observe gives a change made here at once, whichever graph it is from, not the older content in the store`() = runTest {
        val server = Server(synced = """{"count": 1}""", current = """{"count": 1}""")
        val before = createAccountData(server)

        createAccountData(server).observe(A_TYPE).distinctUntilChanged().test {
            awaitItem()
            advanceTimeBy(29_000)
            before.update(A_TYPE) { it.counted() }
            assertThat(awaitItem().toString()).isEqualTo("""{"count":2}""")
            advanceTimeBy(29_000)
            expectNoEvents()
        }
    }

    /** What the homeserver has of the type, and what the sync has brought of it. */
    private class Server(
        var synced: String? = null,
        var current: String? = null,
        val fetchFailure: Throwable? = null,
        var writeFailure: Throwable? = null,
    ) {
        val written = mutableListOf<String>()

        fun write(content: String): Result<Unit> {
            writeFailure?.let { return Result.failure(it) }
            written += content
            current = content
            return Result.success(Unit)
        }
    }

    private fun TestScope.createAccountData(
        server: Server,
        beforeFetch: suspend () -> Unit = {},
    ) = DefaultGlobalAccountData(
        matrixClient = FakeMatrixClient(
            getAccountDataLambda = { Result.success(server.synced) },
            fetchAccountDataLambda = {
                beforeFetch()
                server.fetchFailure?.let { failure -> Result.failure(failure) } ?: Result.success(server.current)
            },
            setAccountDataLambda = { _, content -> server.write(content) },
        ),
        sessionCoroutineScope = backgroundScope,
        changes = changes,
        appForegroundStateService = appForegroundStateService,
    )

    private fun JsonObject.with(key: String, value: Any) = JsonObject(this + (key to Json.parseToJsonElement("$value")))

    private fun JsonObject.counted() = JsonObject(this + ("count" to JsonPrimitive(getValue("count").jsonPrimitive.int + 1)))
}
