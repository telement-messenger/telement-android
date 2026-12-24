/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.accountdata.impl

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.matrix.api.core.SessionId
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.json.JsonObject
import java.util.concurrent.ConcurrentHashMap

/**
 * What the changes of account data know of one another. It lives as long as the app: a session's graph can be built again, as when
 * the user switches accounts, while a change made through the one before is still under way.
 */
@SingleIn(AppScope::class)
@Inject
class AccountDataChanges {
    private val locks = ConcurrentHashMap<Pair<SessionId, String>, Mutex>()

    /** What the homeserver has after a change. */
    val newestContents = MutableSharedFlow<NewestContent>(extraBufferCapacity = 16)

    /** Lets the changes of a type wait for one another. */
    fun lock(sessionId: SessionId, type: String): Mutex = locks.getOrPut(sessionId to type) { Mutex() }

    data class NewestContent(
        val sessionId: SessionId,
        val type: String,
        val content: JsonObject,
    )
}
