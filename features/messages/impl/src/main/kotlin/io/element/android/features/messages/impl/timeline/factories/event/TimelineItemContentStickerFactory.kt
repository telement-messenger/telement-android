/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.factories.event

import dev.hloth.telement.libraries.wire.AnimatedFlags
import dev.hloth.telement.libraries.wire.StickerContentReader
import dev.zacsweers.metro.Inject
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemFileContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemStickerContent
import io.element.android.libraries.androidutils.filesize.FileSizeFormatter
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.matrix.api.timeline.item.event.StickerContent
import io.element.android.libraries.matrix.ui.messages.telement.videoStickerStill
import io.element.android.libraries.mediaviewer.api.util.FileExtensionExtractor

@Inject
class TimelineItemContentStickerFactory(
    private val fileSizeFormatter: FileSizeFormatter,
    private val fileExtensionExtractor: FileExtensionExtractor
) {
    private fun aspectRatioOf(width: Long?, height: Long?): Float? {
        val result = if (height != null && width != null) {
            width.toFloat() / height.toFloat()
        } else {
            null
        }

        return result?.takeIf { it.isFinite() }
    }

    fun create(content: StickerContent): TimelineItemEventContent {
        // Telement: a sticker whose media isn't a picture or a video shows as a file, as on Desktop (TL-DAT-007)
        if (!isShownAsSticker(content)) return createFile(content)
        val aspectRatio = aspectRatioOf(content.info.width, content.info.height)

        return TimelineItemStickerContent(
            filename = content.filename,
            fileSize = content.info.size ?: 0L,
            caption = content.body,
            formattedCaption = null,
            isEdited = false,
            mediaSource = content.source,
            thumbnailSource = content.info.thumbnailSource,
            mimeType = content.info.mimetype ?: MimeTypes.Images,
            blurhash = content.info.blurhash,
            width = content.info.width?.toInt(),
            height = content.info.height?.toInt(),
            aspectRatio = aspectRatio,
            formattedFileSize = fileSizeFormatter.format(content.info.size ?: 0),
            fileExtension = fileExtensionExtractor.extractFromName(content.filename)
        )
    }

    /** A video Telement can't play as a sticker (TL-STK-013) needs a still to show. */
    private fun isShownAsSticker(content: StickerContent): Boolean {
        if (!StickerContentReader.isShownAsSticker(content.info.mimetype, content.info.thumbnailInfo?.mimetype)) return false
        return !AnimatedFlags.isUnplayableVideoSticker(content.info.mimetype) || videoStickerStill(content.source, content.info.thumbnailSource) != null
    }

    private fun createFile(content: StickerContent): TimelineItemFileContent {
        val fileExtension = fileExtensionExtractor.extractFromName(content.filename)
        return TimelineItemFileContent(
            filename = content.filename,
            fileSize = content.info.size ?: 0L,
            caption = null,
            formattedCaption = null,
            isEdited = false,
            mediaSource = content.source,
            thumbnailSource = content.info.thumbnailSource,
            formattedFileSize = fileSizeFormatter.format(content.info.size ?: 0),
            fileExtension = fileExtension,
            mimeType = content.info.mimetype ?: MimeTypes.fromFileExtension(fileExtension),
            isSticker = true,
        )
    }
}
