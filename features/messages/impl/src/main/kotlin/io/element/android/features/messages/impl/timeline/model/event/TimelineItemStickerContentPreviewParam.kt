/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.model.event

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.media3.common.MimeTypes
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.ui.components.A_BLUR_HASH

open class TimelineItemStickerContentPreviewParam : PreviewParameterProvider<TimelineItemStickerContent> {
    override val values: Sequence<TimelineItemStickerContent>
        get() = sequenceOf(
            aTimelineItemStickerContent(),
            aTimelineItemStickerContent(aspectRatio = 1.0f),
            aTimelineItemStickerContent(aspectRatio = 1.5f),
            aTimelineItemStickerContent(blurhash = null),
            // Telement: a WebM sticker with a still (TL-STK-013)
            aTimelineItemStickerContent(
                aspectRatio = 1.0f,
                blurhash = null,
                mediaSource = MediaSource("mxc://example.org/sticker"),
                thumbnailSource = MediaSource("mxc://example.org/still"),
                mimeType = MimeTypes.VIDEO_WEBM,
                fileSize = 200 * 1024L,
            ),
        )
}

fun aTimelineItemStickerContent(
    aspectRatio: Float = 0.5f,
    blurhash: String? = A_BLUR_HASH,
    mediaSource: MediaSource = MediaSource(""),
    thumbnailSource: MediaSource? = null,
    mimeType: String = MimeTypes.IMAGE_JPEG,
    fileSize: Long = 4 * 1024 * 1024L,
) = TimelineItemStickerContent(
    filename = "a sticker.gif",
    fileSize = fileSize,
    caption = "a body",
    formattedCaption = null,
    isEdited = false,
    mediaSource = mediaSource,
    thumbnailSource = thumbnailSource,
    mimeType = mimeType,
    blurhash = blurhash,
    width = null,
    height = 128,
    aspectRatio = aspectRatio,
    formattedFileSize = "4MB",
    fileExtension = "jpg"
)
