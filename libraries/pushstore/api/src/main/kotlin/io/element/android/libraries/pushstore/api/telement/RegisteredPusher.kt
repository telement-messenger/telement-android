/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushstore.api.telement

/**
 * This device's pusher as the homeserver has last accepted it (TL-NTF-016). While it stays the same it isn't registered again, as
 * that would turn on one that another session has turned off (MSC3881).
 */
data class RegisteredPusher(
    /**
     * Another one once the session, the push key, the gateway or what the gateway is told about the account changes. Empty when it has to be
     * registered.
     */
    val fingerprint: String = "",
    /** When the homeserver last had it for sure, in milliseconds. */
    val seenAt: Long = 0,
    /** Other push keys that the homeserver may have pushers of. They would go on sending. */
    val oldPushKeys: Set<String> = emptySet(),
) {
    /** What is left to know once it is removed. */
    fun removed(): RegisteredPusher? = if (oldPushKeys.isEmpty()) null else RegisteredPusher(oldPushKeys = oldPushKeys)
}
