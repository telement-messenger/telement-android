/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.login.impl.screens.onboarding

import androidx.annotation.DrawableRes
import io.element.android.features.login.impl.login.LoginModeState

data class OnBoardingState(
    val isAddingAccount: Boolean,
    val showBackButton: Boolean,
    val showDeveloperSettings: Boolean,
    val productionApplicationName: String,
    val canLoginWithQrCode: Boolean,
    val canCreateAccount: Boolean,
    val version: String,
    @DrawableRes
    val onBoardingLogoResId: Int?,
    val loginModeState: LoginModeState,
    val eventSink: (OnBoardingEvent) -> Unit,
) // Telement: no account provider to sign in to directly (TL-FND-002)
