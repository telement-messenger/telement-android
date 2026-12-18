/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav.root

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.Presenter
import io.element.android.services.apperror.api.AppErrorStateService

@Inject
class RootPresenter(
    private val appErrorStateService: AppErrorStateService,
) : Presenter<RootState> {
    @Composable
    override fun present(): RootState {
        val appErrorState by appErrorStateService.appErrorStateFlow.collectAsState()

        return RootState(
            errorState = appErrorState,
        )
    }
}
