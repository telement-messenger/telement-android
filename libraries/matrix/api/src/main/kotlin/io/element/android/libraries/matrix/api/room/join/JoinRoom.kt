/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.room.join

import io.element.android.libraries.matrix.api.core.RoomIdOrAlias

/**
 * Joins a room and translates the server's refusal into [Failures.UnauthorizedJoin].
 */
interface JoinRoom {
    /**
     * Joins the room, picking the right SDK call depending on whether an id or an alias was given.
     * A `Forbidden` answer from the server is translated into [Failures.UnauthorizedJoin] so callers can tell it apart from other errors.
     *
     * @param roomIdOrAlias the id or the alias of the room to join.
     * @param serverNames servers to ask about the room, ignored when joining by alias.
     */
    suspend operator fun invoke(
        roomIdOrAlias: RoomIdOrAlias,
        serverNames: List<String>, // Telement: no analytics event, so no trigger to report (TL-FND-015)
    ): Result<Unit>

    sealed class Failures : Exception() {
        data object UnauthorizedJoin : Failures()
    }
}
