/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.accountdata.impl

import dev.hloth.telement.libraries.accountdata.api.GlobalAccountData
import dev.hloth.telement.libraries.wire.parseJsonObject
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.extensions.mapCatchingExceptions
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlin.time.Duration.Companion.minutes

@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultGlobalAccountData(
    private val matrixClient: MatrixClient,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
    private val changes: AccountDataChanges,
) : GlobalAccountData {
    override suspend fun read(type: String): Result<JsonObject?> {
        return matrixClient.getAccountData(type).mapCatchingExceptions { json -> json?.toContent(type) }
    }

    override suspend fun update(type: String, change: (JsonObject) -> JsonObject?): Result<Unit> {
        // In the session's scope, so that leaving the screen doesn't break it off
        return sessionCoroutineScope.async {
            changes.lock(matrixClient.sessionId, type).withLock {
                // The next change can't wait forever for an answer to this one
                withTimeoutOrNull(TIMEOUT) { runCatchingExceptions { fetchChangeAndWrite(type, change) } }
                    ?: Result.failure(IllegalStateException("No answer to the change of the account data $type"))
            }
        }.await()
    }

    private suspend fun fetchChangeAndWrite(type: String, change: (JsonObject) -> JsonObject?) {
        // A homeserver can say that it has none while it already sent it with the sync. What another app wrote isn't given up for that.
        val json = matrixClient.fetchAccountData(type).getOrThrow() ?: matrixClient.getAccountData(type).getOrThrow()
        val current = json?.toContent(type) ?: JsonObject(emptyMap())
        val content = change(current)
        if (content != null) {
            matrixClient.setAccountData(type, content.toString()).getOrThrow()
        }
    }

    private fun String.toContent(type: String): JsonObject {
        return checkNotNull(parseJsonObject(this)) { "The account data $type isn't a JSON object" }
    }

    private companion object {
        val TIMEOUT = 2.minutes
    }
}
