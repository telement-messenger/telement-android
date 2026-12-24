/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.pushcrypto

import io.element.android.libraries.core.data.tryOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true }

/** What Telement's push gateway puts into a push (TL-NTF-016), as the phone reads it once it is decrypted. */
@Serializable
data class PushPayload(
    /** The client secret, which says whose push it is. */
    @SerialName("cs") val clientSecret: String,
    @SerialName("room_id") val roomId: String? = null,
    @SerialName("event_id") val eventId: String? = null,
    /** How many chats are unread. A push with an event may not say it. Null then, and not zero. */
    @SerialName("unread") val unread: Int? = null,
) {
    override fun toString() = "PushPayload"

    companion object {
        /** Null when the [plaintext] is something else. */
        fun parse(plaintext: ByteArray): PushPayload? = tryOrNull { json.decodeFromString(serializer(), plaintext.decodeToString()) }
    }
}
