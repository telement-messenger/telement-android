/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.notificationsettings.telement

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoice
import dev.hloth.telement.libraries.uistrings.TelementStrings
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.ListSectionHeader
import io.element.android.libraries.designsystem.theme.components.ListSupportingText
import io.element.android.libraries.designsystem.theme.components.ListSupportingTextDefaults
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.media.MediaPreviewValue

@Composable
internal fun RoomMediaPreviewView(
    state: RoomMediaPreviewState,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        ListSectionHeader(
            title = stringResource(TelementStrings.telement_media_preview_title),
            description = {
                ListSupportingText(
                    text = stringResource(TelementStrings.telement_media_preview_help),
                    contentPadding = ListSupportingTextDefaults.Padding.None,
                )
            },
        )
        val isKnown = state.choice != RoomMediaChoice.Unknown
        ChoiceItem(
            title = stringResource(TelementStrings.telement_media_preview_same_as_account, state.accountValue.title()),
            isSelected = state.choice == RoomMediaChoice.SameAsAccount,
            isEnabled = isKnown,
            onClick = { state.eventSink(RoomMediaPreviewEvent.SetChoice(null)) },
        )
        for (value in listOf(MediaPreviewValue.Off, MediaPreviewValue.On)) {
            ChoiceItem(
                title = value.title(),
                isSelected = state.choice == RoomMediaChoice.Own(value),
                isEnabled = isKnown,
                onClick = { state.eventSink(RoomMediaPreviewEvent.SetChoice(value)) },
            )
        }
    }
}

@Composable
private fun ChoiceItem(
    title: String,
    isSelected: Boolean,
    isEnabled: Boolean,
    onClick: () -> Unit,
) {
    ListItem(
        content = { Text(title) },
        trailingContent = ListItemContent.RadioButton(selected = isSelected),
        enabled = isEnabled,
        onClick = onClick,
    )
}

@Composable
@ReadOnlyComposable
private fun MediaPreviewValue.title() = stringResource(
    when (this) {
        MediaPreviewValue.On -> TelementStrings.telement_media_preview_always_show
        MediaPreviewValue.Private -> TelementStrings.telement_media_preview_in_private_rooms
        MediaPreviewValue.Off -> TelementStrings.telement_media_preview_always_hide
    }
)

@PreviewsDayNight
@Composable
internal fun RoomMediaPreviewViewPreview(
    @PreviewParameter(RoomMediaPreviewStatePreviewParam::class) state: RoomMediaPreviewState,
) = ElementPreview {
    RoomMediaPreviewView(state = state)
}
