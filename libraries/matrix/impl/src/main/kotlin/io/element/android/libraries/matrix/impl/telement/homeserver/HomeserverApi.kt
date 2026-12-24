/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.homeserver

import dev.hloth.telement.libraries.wire.HomeserverError
import io.element.android.libraries.core.extensions.runCatchingExceptions
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import org.matrix.rustcomponents.sdk.Client
import org.matrix.rustcomponents.sdk.Session
import timber.log.Timber
import java.io.IOException
import java.net.HttpURLConnection.HTTP_NOT_FOUND
import java.net.HttpURLConnection.HTTP_OK
import java.net.HttpURLConnection.HTTP_UNAUTHORIZED
import kotlin.coroutines.resumeWithException

/**
 * Telement's own requests to the homeserver as the signed-in user, for what the Rust SDK's bindings lack (TL-DAT-013).
 *
 * The access token is the user's whole account. It goes into the header of requests to the session's own homeserver and nowhere
 * else: not into a URL, a log or an exception. The Rust SDK alone refreshes it and tells when the session has ended.
 */
internal class HomeserverApi(
    private val client: Client,
    private val callFactory: HomeserverCallFactory,
) {
    /**
     * The body of the answer to a GET request of the [path], whose segments are encoded here. Null when the homeserver says that
     * there is no such thing. Any other answer fails, a 404 of a proxy or of a server without this API included, as what is
     * taken for missing may be written anew.
     */
    suspend fun get(path: List<String>): String? {
        val answer = answer(path) { get() }
        return when {
            answer.status == HTTP_OK -> answer.body
            answer.status == HTTP_NOT_FOUND && answer.errorCode() == NOT_FOUND -> null
            else -> throw HomeserverException(answer.status, answer.errorCode())
        }
    }

    /** The body of the answer to a PUT request of the [path] with the JSON [body]. Any answer but success fails. */
    suspend fun put(path: List<String>, body: String): String {
        val answer = answer(path) { put(body.toRequestBody(json)) }
        if (answer.status != HTTP_OK) throw HomeserverException(answer.status, answer.errorCode())
        return answer.body
    }

    /** The body of the answer to a POST request of the [path] with the JSON [body]. Any answer but success fails. */
    suspend fun post(path: List<String>, query: Map<String, String>, body: String): String {
        val answer = answer(path, query) { post(body.toRequestBody(json)) }
        if (answer.status != HTTP_OK) throw HomeserverException(answer.status, answer.errorCode())
        return answer.body
    }

    private suspend fun answer(
        path: List<String>,
        query: Map<String, String> = emptyMap(),
        prepare: Request.Builder.() -> Request.Builder,
    ): Answer {
        val session = client.session()
        val answer = send(path, query, session, prepare)
        if (!answer.isTokenRejected()) return answer
        return sessionAfterRefresh(session)?.let { send(path, query, it, prepare) } ?: answer
    }

    /** The session with the token that took the place of the [rejected] one's. Null if none did. */
    private suspend fun sessionAfterRefresh(rejected: Session): Session? {
        if (client.session().accessToken == rejected.accessToken) {
            // The Rust SDK refreshes its token when a request of its own is rejected. This is one that changes nothing.
            runCatchingExceptions { client.ignoredUsers() }.onFailure { Timber.w(it, "Failed to have the access token refreshed") }
        }
        return client.session().takeIf { it.accessToken != rejected.accessToken }
    }

    private suspend fun send(
        path: List<String>,
        query: Map<String, String>,
        session: Session,
        prepare: Request.Builder.() -> Request.Builder,
    ): Answer {
        val request = Request.Builder()
            .url(session.urlOf(path, query))
            .prepare()
            .header("Authorization", "Bearer ${session.accessToken}")
            .build()
        return callFactory.newCall(request).answer()
    }

    /** The homeserver may live under a path of its own. */
    private fun Session.urlOf(path: List<String>, query: Map<String, String>): HttpUrl {
        val url = homeserverUrl.toHttpUrl().newBuilder().query(null).fragment(null)
        path.forEach { url.addPathSegment(it) }
        query.forEach { (name, value) -> url.addQueryParameter(name, value) }
        return url.build()
    }

    private suspend fun Call.answer(): Answer = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) {
                // OkHttp only logs what is thrown here, and nobody would hear of it
                continuation.resumeWith(runCatchingExceptions { response.use { Answer(it.code, it.body.limitedString()) } })
            }

            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
        })
    }

    /** The whole body, unless it is so large that it could use up the phone's memory. */
    private fun ResponseBody.limitedString(): String {
        if (source().request(MAX_ANSWER_SIZE + 1)) throw IOException("The homeserver's answer is too large")
        return string()
    }

    private data class Answer(
        val status: Int,
        val body: String,
    ) {
        fun errorCode(): String? = HomeserverError.code(body)

        fun isTokenRejected(): Boolean = status == HTTP_UNAUTHORIZED && errorCode() == UNKNOWN_TOKEN
    }

    private companion object {
        val json = "application/json".toMediaType()
        const val MAX_ANSWER_SIZE = 8L * 1024 * 1024
        const val NOT_FOUND = "M_NOT_FOUND"
        const val UNKNOWN_TOKEN = "M_UNKNOWN_TOKEN"
    }
}
