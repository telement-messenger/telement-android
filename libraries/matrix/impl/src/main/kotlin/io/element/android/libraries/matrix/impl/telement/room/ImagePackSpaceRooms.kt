/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.room

import dev.hloth.telement.libraries.wire.ImagePackRoomType
import io.element.android.libraries.matrix.api.room.RoomType
import io.element.android.libraries.matrix.api.spaces.SpaceRoom

/**
 * Whether a room in a space holds image packs (TL-LST-023). The type comes from the server's list of the space's rooms,
 * so this also tells the ones the user hasn't joined.
 */
internal fun SpaceRoom.isImagePackRoom(): Boolean = ImagePackRoomType.isImagePack((roomType as? RoomType.Other)?.type)
