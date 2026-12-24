/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.reactions

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.timeline.model.AggregatedReaction
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon

/** Whether the key is a picture (MSC4027) and not an emoji or a text. */
internal fun isPictureReaction(key: String) = key.startsWith("mxc://")

/**
 * Whether the reaction is a picture that is hidden until a tap shows it (TL-MED-009). The user's own shows. A choice for the message it is on
 * doesn't count, as anyone can add a reaction after it was made.
 *
 * @param showsMedia whether the media of others show in the room
 */
internal fun AggregatedReaction.isHiddenPicture(showsMedia: Boolean) = isPictureReaction(key) && !showsMedia && !isHighlighted

/** Stands for a picture that is hidden and not loaded. The reaction's button tells a screen reader that it is an image. */
@Composable
internal fun HiddenReactionPicture(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Icon(
        modifier = modifier.size(size),
        imageVector = CompoundIcons.Image(),
        contentDescription = null,
        tint = ElementTheme.colors.iconSecondary,
    )
}

@PreviewsDayNight
@Composable
internal fun HiddenReactionPicturePreview() = ElementPreview {
    HiddenReactionPicture(size = 20.dp)
}
