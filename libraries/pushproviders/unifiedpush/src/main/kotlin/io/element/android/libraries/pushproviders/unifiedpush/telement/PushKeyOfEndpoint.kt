/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush.telement

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val HTTPS_PORT = 443
private const val FIRST_FREE_PORT = 1024
private const val MAX_LENGTH = 1000

/** The endpoint of the push app isn't one that Telement's push gateway sends to (TL-NTF-016). */
class EndpointRefused : Exception("Telement's push gateway doesn't send to this endpoint")

/**
 * The endpoint as the homeserver gets it. Null when Telement's push gateway wouldn't send to it: the homeserver would delete the
 * pusher then, and nobody would hear of it. The gateway takes only ASCII, so the host is in Punycode by UTS 46, which leaves the
 * `ß` as its own letter.
 */
internal fun pushKeyOf(endpoint: String): String? {
    val url = endpoint.toHttpUrlOrNull() ?: return null
    val isTaken = url.isHttps && (url.port == HTTPS_PORT || url.port >= FIRST_FREE_PORT) && url.username.isEmpty() && url.password.isEmpty()
    return url.toString().takeIf { isTaken && it.length <= MAX_LENGTH }
}
