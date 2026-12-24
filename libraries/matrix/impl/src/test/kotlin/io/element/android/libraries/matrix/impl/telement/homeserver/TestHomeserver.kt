/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.homeserver

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody

/** Answers the requests of [HomeserverApi] without a network, each with the next of the [answers]. */
internal class TestHomeserver(
    vararg answers: Pair<Int, String>,
) {
    val requests = mutableListOf<Request>()

    val callFactory = homeserverCallFactory { chain ->
        val (status, body) = answers[requests.size]
        requests += chain.request()
        chain.request().answer(status, body.toResponseBody())
    }

    fun tokens(): List<String?> = requests.map { it.header("Authorization") }
}

internal fun homeserverCallFactory(server: Interceptor): HomeserverCallFactory {
    val httpClient = OkHttpClient.Builder().addInterceptor(server).build()
    return HomeserverCallFactory(httpClient::newCall)
}

internal fun Request.answer(status: Int, body: ResponseBody): Response = Response.Builder()
    .request(this)
    .protocol(Protocol.HTTP_1_1)
    .code(status)
    .message("")
    .body(body)
    .build()

/** The JSON of an error as the homeserver answers it. */
internal fun anErrorBody(code: String): String = """{"errcode": "$code", "error": "An error"}"""
