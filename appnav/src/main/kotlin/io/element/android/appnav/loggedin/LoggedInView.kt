/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav.loggedin

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import dev.hloth.telement.libraries.uistrings.TelementStrings
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.designsystem.components.dialogs.ErrorDialogWithDoNotShowAgain
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.matrix.api.exception.isNetworkError
import io.element.android.libraries.permissions.api.localnetwork.LocalNetworkPermissionDialogView
import io.element.android.libraries.push.api.PusherRegistrationFailure
import io.element.android.libraries.pushproviders.api.telement.DistributorFailure
import io.element.android.libraries.ui.strings.CommonStrings

@Composable
fun LoggedInView(
    state: LoggedInState,
    navigateToNotificationSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
    ) {
        SyncStateView(
            modifier = Modifier.align(Alignment.TopCenter),
            state = state.syncIndicatorState,
        )
    }
    when (state.pusherRegistrationState) {
        is AsyncData.Uninitialized,
        is AsyncData.Loading,
        is AsyncData.Success -> Unit
        is AsyncData.Failure -> {
            state.pusherRegistrationState.errorOrNull()
                ?.takeIf { !state.ignoreRegistrationError }
                ?.getDialogText()
                ?.let { text ->
                    ErrorDialogWithDoNotShowAgain(
                        content = text,
                        cancelText = stringResource(id = CommonStrings.common_settings),
                        onDismiss = {
                            state.eventSink(LoggedInEvent.CloseErrorDialog(it))
                        },
                        onCancel = {
                            state.eventSink(LoggedInEvent.CloseErrorDialog(false))
                            navigateToNotificationSettings()
                        }
                    )
                }
        }
    }

    LocalNetworkPermissionDialogView(
        dialog = state.localNetworkPermissionDialog,
        onSubmit = { state.eventSink(LoggedInEvent.RequestLocationNetworkPermission) },
        onDismiss = { state.eventSink(LoggedInEvent.DismissLocalNetworkPermissionPrompt) },
    )
}

// Telement: what to do about the push app, instead of a technical reason (TL-NTF-016)
@Composable
private fun Throwable.getDialogText(): String? {
    return when (this) {
        is DistributorFailure -> stringResource(reason.text, distributorName)
        is PusherRegistrationFailure.NoDistributorsAvailable -> stringResource(TelementStrings.telement_push_service_none)
        else -> getReason()?.let { stringResource(CommonStrings.common_error_registering_pusher_android, it) }
    }
}

private fun Throwable.getReason(): String? {
    return when (this) {
        is PusherRegistrationFailure.RegistrationFailure -> {
            if (isRegisteringAgain && clientException.isNetworkError()) {
                // When registering again, ignore network error
                null
            } else {
                clientException.message ?: "Unknown error"
            }
        }
        is PusherRegistrationFailure.AccountNotVerified -> null
        is PusherRegistrationFailure.NoProvidersAvailable -> "No providers available"
        else -> "Other error: $message"
    }
}

@PreviewsDayNight
@Composable
internal fun LoggedInViewPreview(@PreviewParameter(LoggedInStatePreviewParam::class) state: LoggedInState) = ElementPreview {
    LoggedInView(
        state = state,
        navigateToNotificationSettings = {},
    )
}
