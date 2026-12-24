/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.pushcrypto

/**
 * What the homeserver gets to have pushes encrypted to this device (RFC 8291, TL-NTF-016), in base64url without padding. Not even
 * these belong in a log: whoever has both can write pushes to the device.
 */
data class PushKeySet(
    /** The P-256 public key, as an uncompressed point. */
    val p256dh: String,
    /** The 16-byte authentication secret. */
    val auth: String,
) {
    override fun toString() = "PushKeySet"
}
