/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.matrix.api.core.SessionId
import java.util.concurrent.ConcurrentHashMap

/**
 * The sessions whose homeserver couldn't be told of a new or a removed pusher, whoever tried, and those that have lost their push
 * service (TL-NTF-016). They don't count as registered, and are tried again when the sync starts. A push app can hand out a new
 * endpoint at any time, also without a connection to the homeserver, and the old one may be dead then. Kept in memory, as each start
 * of the app registers anyway.
 */
@SingleIn(AppScope::class)
@Inject
class FailedRegistrations {
    private val sessionIds = ConcurrentHashMap.newKeySet<SessionId>()

    operator fun contains(sessionId: SessionId): Boolean = sessionId in sessionIds

    fun add(sessionId: SessionId) {
        sessionIds += sessionId
    }

    fun remove(sessionId: SessionId) {
        sessionIds -= sessionId
    }
}
