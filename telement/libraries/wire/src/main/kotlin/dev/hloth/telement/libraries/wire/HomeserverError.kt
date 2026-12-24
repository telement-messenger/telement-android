/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonObject

/** An error as the homeserver's client-server API answers it. */
object HomeserverError {
    private val codeFormat = Regex("[A-Z][A-Z0-9_.]{0,63}")

    /** The error's code, such as `M_NOT_FOUND`. Null when the answer has none, or something that shouldn't go into a log. */
    fun code(body: String): String? = (EventJson.parse(body) as? JsonObject)?.get("errcode").stringOrNull()?.takeIf(codeFormat::matches)
}
