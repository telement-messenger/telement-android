/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.services.appnavstate.api

/**
 * A wrapper for the current navigation state of the app, along with whether the main screen, which it describes, is visible.
 */
data class AppNavigationState(
    val navigationState: NavigationState,
    val isInForeground: Boolean, // Telement: false while a call's screen or the PIN covers the main one (TL-NTF-001)
)
