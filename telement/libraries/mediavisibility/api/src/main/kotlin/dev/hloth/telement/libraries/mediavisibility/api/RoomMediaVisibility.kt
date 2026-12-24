/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.api

import io.element.android.libraries.matrix.api.core.EventId
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.flow.StateFlow

/** Which media of the open room's messages show, one answer for everything on its screens that draws or loads them (TL-MED-009). */
interface RoomMediaVisibility {
    /** Hides everything until the choices of the room and the account are known. */
    val visibility: StateFlow<MediaVisibility>

    /** Shows or hides one message's media from now on, whatever the room and the account say. */
    fun setShown(eventId: EventId, isShown: Boolean)
}

/**
 * Which media of a room's messages show at one moment.
 *
 * @property showsByDefault whether the media of others show, without a choice for their message
 * @property messageChoices what the user chose, message by message. Null while it isn't read from the disk, and then nothing shows.
 */
data class MediaVisibility(
    val showsByDefault: Boolean,
    val messageChoices: ImmutableMap<EventId, Boolean>? = persistentMapOf(),
) {
    /** The [eventId] is null for a message that isn't sent yet, for which there can be no choice. */
    fun isShown(eventId: EventId?, isMine: Boolean): Boolean = when {
        eventId == null -> isMine || showsByDefault
        messageChoices == null -> false
        else -> messageChoices[eventId] ?: (isMine || showsByDefault)
    }
}
