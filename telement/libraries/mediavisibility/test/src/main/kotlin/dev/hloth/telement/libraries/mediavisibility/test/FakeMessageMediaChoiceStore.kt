/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.test

import dev.hloth.telement.libraries.mediavisibility.api.MessageMediaChoiceStore
import io.element.android.libraries.matrix.api.core.EventId
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.flow.MutableStateFlow

/** Choices without a disk. */
class FakeMessageMediaChoiceStore(
    initialChoices: ImmutableMap<EventId, Boolean>? = persistentMapOf(),
) : MessageMediaChoiceStore {
    override val choices = MutableStateFlow(initialChoices)

    override fun set(eventId: EventId, isShown: Boolean) {
        choices.value = (choices.value.orEmpty() + (eventId to isShown)).toImmutableMap()
    }
}
