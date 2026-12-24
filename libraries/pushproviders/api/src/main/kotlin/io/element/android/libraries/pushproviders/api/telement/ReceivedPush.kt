/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.api.telement

import io.element.android.libraries.pushproviders.api.PushData

/** What a push from the homeserver says. */
sealed interface ReceivedPush {
    /** There is a new event to notify about. */
    data class Event(val pushData: PushData) : ReceivedPush

    /**
     * Only the number of unread chats changed, as after the user reads on another device (TL-NTF-016).
     * @property clientSecret which session the push is for.
     * @property unread the homeserver's number, to which Synapse adds chats with only unread thread messages, so it isn't
     * the app's badge (TL-NTF-002). Null when pushes were dropped, which may have been for new messages too.
     */
    data class Counts(
        val clientSecret: String,
        val unread: Int?,
    ) : ReceivedPush {
        companion object {
            /**
             * Counts, when the push names neither an event nor a chat; with only one of them it is incomplete. The push gateway
             * API leaves out a count of zero, so [unread] is missing once everything is read.
             */
            fun of(eventId: String?, roomId: String?, unread: Int?, clientSecret: String): Counts? {
                return if (eventId == null && roomId == null) Counts(clientSecret = clientSecret, unread = unread ?: 0) else null
            }
        }
    }
}
