/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.homeserver

import dev.hloth.telement.libraries.wire.PusherList

/** The user's pushers on the homeserver, of all their devices. The Rust SDK's bindings only set and delete them (TL-NTF-016). */
internal class HomeserverPushers(
    private val api: HomeserverApi,
    private val isSessionEnding: () -> Boolean,
) {
    /** Fails unless the homeserver has answered with a list, as a pusher that is missing is registered anew. */
    suspend fun has(pushKey: String, appId: String): Boolean {
        check(!isSessionEnding()) { "The session is ending" }
        val pushers = api.get(listOf("_matrix", "client", "v3", "pushers"))?.let { PusherList.parse(it) }
        return checkNotNull(pushers) { "The homeserver didn't list the pushers" }.has(pushKey = pushKey, appId = appId)
    }
}
