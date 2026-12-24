/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.impl

import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoiceStore
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient

@BindingContainer
@ContributesTo(SessionScope::class)
object MediaVisibilityBindings {
    @Provides
    fun providesRoomMediaChoiceStore(factory: RoomMediaChoiceStore.Factory, matrixClient: MatrixClient): RoomMediaChoiceStore {
        return factory.get(matrixClient)
    }
}
