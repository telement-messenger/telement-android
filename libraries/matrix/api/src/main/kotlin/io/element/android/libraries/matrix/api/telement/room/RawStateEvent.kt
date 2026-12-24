/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telement.room

/** The current state event of a type and state key, with its content as it was sent. */
data class RawStateEvent(
    val stateKey: String,
    /** The JSON of the `content`, with what the Rust SDK doesn't know. `{}` for a redacted event. */
    val contentJson: String,
    /** When it was sent, in milliseconds (`origin_server_ts`). Null in a room the user is only invited to. */
    val timestamp: Long?,
)
