/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.telement

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.modifiers.onKeyboardContextMenuAction
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.mediaviewer.impl.model.MediaItem
import io.element.android.libraries.mediaviewer.impl.model.aMediaItemImage
import io.element.android.libraries.ui.strings.CommonStrings

/** The cell of a picture or video that stays hidden until it is tapped (TL-MED-009). Nothing of it is loaded. */
@Composable
internal fun HiddenMediaItemView(
    item: MediaItem.Event,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .background(ElementTheme.colors.bgSubtleSecondary)
            .combinedClickable(
                onClick = onClick,
                onClickLabel = stringResource(CommonStrings.action_show),
                onLongClick = onLongClick,
                onLongClickLabel = stringResource(CommonStrings.action_open_context_menu),
            )
            .onKeyboardContextMenuAction(onLongClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            modifier = Modifier.size(24.dp),
            imageVector = CompoundIcons.VisibilityOn(),
            contentDescription = stringResource(if (item is MediaItem.Video) CommonStrings.common_video else CommonStrings.common_image),
            tint = ElementTheme.colors.iconSecondary,
        )
    }
}

@PreviewsDayNight
@Composable
internal fun HiddenMediaItemViewPreview() = ElementPreview {
    HiddenMediaItemView(
        item = aMediaItemImage(),
        onClick = {},
        onLongClick = {},
    )
}
