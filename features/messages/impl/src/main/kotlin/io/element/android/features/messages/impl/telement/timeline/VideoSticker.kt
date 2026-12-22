/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.timeline

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import dev.hloth.telement.libraries.webmsticker.MAX_WEBM_STICKER_BYTES
import dev.hloth.telement.libraries.webmsticker.WebmStickerDecoder
import dev.hloth.telement.libraries.webmsticker.WebmStickerException
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemStickerContent
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrixmedia.api.MediaRequestData

/** The request for a sticker's file, which plays it when it is WebM (TL-STK-013), else shows its first picture where it has no still. */
@Composable
internal fun rememberStickerRequest(content: TimelineItemStickerContent): ImageRequest {
    val context = LocalContext.current
    return remember(context, content) {
        ImageRequest.Builder(context)
            .data(
                MediaRequestData(
                    source = content.preferredMediaSource,
                    kind = MediaRequestData.Kind.File(fileName = content.filename, mimeType = content.mimeType),
                )
            )
            .decoderFactory(WebmStickerDecoder.Factory(mayPlay = !isTooLargeToPlay(content.fileSize), hasStill = content.stillSource != null))
            .build()
    }
}

/** Whether a WebM sticker is too large to play, by the size its event gives. The decoder goes by the file's own size too. */
internal fun isTooLargeToPlay(fileSize: Long?): Boolean = fileSize != null && fileSize > MAX_WEBM_STICKER_BYTES

/**
 * Asks for the picture itself, as the thumbnails Synapse makes of WebP are JPEG, which has no transparency. It goes
 * through a file, not the heap: its size is up to the sender.
 */
@Composable
internal fun StickerStill(source: MediaSource?, fileName: String, onLoad: () -> Unit) {
    if (source == null) return
    AsyncImage(
        modifier = Modifier.fillMaxSize(),
        model = MediaRequestData(source, MediaRequestData.Kind.File(fileName = fileName, mimeType = MimeTypes.WebP)),
        contentScale = ContentScale.Crop,
        contentDescription = null,
        onSuccess = { onLoad() },
    )
}

/** Whether the file was downloaded but can't be shown as a sticker. */
internal fun AsyncImagePainter.State.isUnplayable(): Boolean = this is AsyncImagePainter.State.Error && result.throwable is WebmStickerException
