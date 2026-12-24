/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.homeserver

import io.element.android.libraries.matrix.api.core.UserId

/** The account data on the homeserver. The Rust SDK's bindings give only its own copy, which is as old as the last sync. */
internal class HomeserverAccountData(
    private val api: HomeserverApi,
    private val userId: UserId,
) {
    /** The JSON of the user's global account data of the [eventType]. Null when there is none. */
    suspend fun get(eventType: String): String? {
        return api.get(listOf("_matrix", "client", "v3", "user", userId.value, "account_data", eventType))
    }
}
