/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.api

import io.element.android.libraries.matrix.api.core.EventId
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.flow.StateFlow

/** Whose pictures, videos and stickers the user chose to show or hide, message by message, on this device alone (TL-MED-009). */
interface MessageMediaChoiceStore {
    /** Whether the media of a message show, for the messages with a choice. Null until they are read from the disk. */
    val choices: StateFlow<ImmutableMap<EventId, Boolean>?>

    /** Counts at once and stays after a restart. */
    fun set(eventId: EventId, isShown: Boolean)
}
