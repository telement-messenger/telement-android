/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.network.telement

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.tracing.LogLevel
import io.element.android.libraries.network.interceptors.DynamicHttpLoggingInterceptor
import io.element.android.libraries.preferences.test.InMemoryAppPreferencesStore
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import org.junit.Test

private val json = "application/json".toMediaType()

class PushKeysInLogTest {
    @Test
    fun `a push for the gateway is logged without what it says`() {
        val log = logOf(
            url = "https://push.example.org/_matrix/push/v1/notify",
            body = """{"notification":{"devices":[{"pushkey":"anEndpoint","data":{"default_payload":{"cs":"aSecret","p256dh":"aKey","auth":"anAuth"}}}]}}""",
            answer = """{"rejected":["anEndpoint"]}""",
        )
        assertThat(log).contains("/_matrix/push/v1/notify")
        listOf("anEndpoint", "aSecret", "aKey", "anAuth").forEach { assertThat(log).doesNotContain(it) }
    }

    @Test
    fun `other requests are logged as before`() {
        val log = logOf(url = "https://push.example.org/other", body = """{"question":1}""", answer = """{"answer":2}""")
        assertThat(log).contains("question")
        assertThat(log).contains("answer")
    }

    private fun logOf(url: String, body: String, answer: String): String {
        val lines = mutableListOf<String>()
        val httpClient = OkHttpClient.Builder()
            .addInterceptor(
                DynamicHttpLoggingInterceptor(
                    appPreferencesStore = InMemoryAppPreferencesStore(logLevel = LogLevel.TRACE),
                    loggingInterceptor = HttpLoggingInterceptor { lines += it },
                )
            )
            // Answers in place of a server
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("")
                    .body(answer.toResponseBody(json))
                    .build()
            }
            .build()
        httpClient.newCall(Request.Builder().url(url).post(body.toRequestBody(json)).build()).execute().close()
        return lines.joinToString("\n")
    }
}
