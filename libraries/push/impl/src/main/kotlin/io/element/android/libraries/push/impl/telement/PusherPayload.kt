/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import dev.hloth.telement.libraries.pushcrypto.PushKeySet

/**
 * What the homeserver adds to every push for this device, for the gateway: whose it is, and the keys to encrypt it to (TL-NTF-016).
 * It is the pusher's `default_payload`, as the Rust SDK sets no other field of a pusher's data that the gateway gets to see.
 */
internal fun pusherPayload(clientSecret: String, keys: PushKeySet): Map<String, String> = mapOf(
    "cs" to clientSecret,
    "p256dh" to keys.p256dh,
    "auth" to keys.auth,
)
