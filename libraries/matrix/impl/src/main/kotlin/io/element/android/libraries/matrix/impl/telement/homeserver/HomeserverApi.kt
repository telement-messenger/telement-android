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
import okhttp3.Request
import okhttp3.Response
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
        val session = client.session()
        var answer = send(path, session)
        if (answer.isTokenRejected()) {
            sessionAfterRefresh(session)?.let { answer = send(path, it) }
        }
        return when {
            answer.status == HTTP_OK -> answer.body
            answer.status == HTTP_NOT_FOUND && answer.errorCode() == NOT_FOUND -> null
            else -> throw HomeserverException(answer.status, answer.errorCode())
        }
    }

    /** The session with the token that took the place of the [rejected] one's. Null if none did. */
    private suspend fun sessionAfterRefresh(rejected: Session): Session? {
        if (client.session().accessToken == rejected.accessToken) {
            // The Rust SDK refreshes its token when a request of its own is rejected. This is one that changes nothing.
            runCatchingExceptions { client.ignoredUsers() }.onFailure { Timber.w(it, "Failed to have the access token refreshed") }
        }
        return client.session().takeIf { it.accessToken != rejected.accessToken }
    }

    private suspend fun send(path: List<String>, session: Session): Answer {
        val request = Request.Builder()
            .url(session.urlOf(path))
            .header("Authorization", "Bearer ${session.accessToken}")
            .build()
        return callFactory.newCall(request).answer()
    }

    /** The homeserver may live under a path of its own. */
    private fun Session.urlOf(path: List<String>): HttpUrl {
        val homeserver = homeserverUrl.toHttpUrl().newBuilder().query(null).fragment(null)
        return path.fold(homeserver) { url, segment -> url.addPathSegment(segment) }.build()
    }

    private suspend fun Call.answer(): Answer = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) {
                // OkHttp only logs what is thrown here, and nobody would hear of it
                continuation.resumeWith(runCatchingExceptions { response.use { Answer(it.code, it.body.string()) } })
            }

            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
        })
    }

    private data class Answer(
        val status: Int,
        val body: String,
    ) {
        fun errorCode(): String? = HomeserverError.code(body)

        fun isTokenRejected(): Boolean = status == HTTP_UNAUTHORIZED && errorCode() == UNKNOWN_TOKEN
    }

    private companion object {
        const val NOT_FOUND = "M_NOT_FOUND"
        const val UNKNOWN_TOKEN = "M_UNKNOWN_TOKEN"
    }
}
