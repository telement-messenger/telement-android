/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.model.event

import dev.hloth.telement.libraries.wire.AnimatedFlags
import io.element.android.features.messages.impl.telement.timeline.isTooLargeToPlay
import io.element.android.libraries.htmlrenderer.api.DocumentNode
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.ui.messages.telement.videoStickerStill

data class TimelineItemStickerContent(
    override val filename: String,
    override val fileSize: Long?,
    override val caption: String?,
    override val formattedCaption: CharSequence?,
    override val htmlCaption: String? = null,
    override val captionTree: DocumentNode? = null,
    override val isEdited: Boolean,
    override val mediaSource: MediaSource,
    val thumbnailSource: MediaSource?,
    override val formattedFileSize: String,
    override val fileExtension: String,
    override val mimeType: String,
    val blurhash: String?,
    val width: Int?,
    val height: Int?,
    val aspectRatio: Float?
) : TimelineItemEventContentWithAttachment {
    override val type: String = "TimelineItemStickerContent"

    // Telement: a WebM sticker plays over its still, unless it is too large to (TL-STK-013)
    private val webmStill = if (AnimatedFlags.isWebmSticker(mimeType)) videoStickerStill(mediaSource, thumbnailSource) else null

    /* Stickers are supposed to be small images so
       we allow using the mediaSource (unless the url is empty, or it is a video that doesn't play as a sticker) */
    val preferredMediaSource = when {
        mediaSource.safeUrl.isEmpty() || AnimatedFlags.isUnplayableVideoSticker(mimeType) -> thumbnailSource
        webmStill != null && isTooLargeToPlay(fileSize) -> webmStill
        else -> mediaSource
    }

    /** The picture under a WebM sticker until it plays. */
    val stillSource: MediaSource? = webmStill.takeUnless { it == preferredMediaSource }
}
