/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.accountdata.api

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject

/** The account data that the user's apps share, for the types the Rust SDK doesn't know (TL-DAT-011, TL-DAT-013). */
interface GlobalAccountData {
    /** The content of a [type] as of the last sync. Null when there is none. */
    suspend fun read(type: String): Result<JsonObject?>

    /**
     * The content of a [type] while the app is in the foreground, read again and again, whether it has changed or not. A change shows at
     * once when it is made here, and within half a minute when it is made elsewhere.
     */
    fun observe(type: String): Flow<JsonObject?>

    /**
     * Changes the content of a [type], which other apps change too. The [change] gets what the homeserver has at that moment, empty
     * when there is none, and gives back all of it, so also what it doesn't know. The changes of a type wait for one another.
     *
     * Null writes nothing. Anything else is written, also when the homeserver already has it: its answer can be older than the last change.
     *
     * It returns once the homeserver has the change, which [read] gives only after the next sync. After a failure nothing was written,
     * or the homeserver didn't answer whether it was. Nothing tries again.
     */
    suspend fun update(type: String, change: (JsonObject) -> JsonObject?): Result<Unit>
}
