/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.messages.telement

import io.element.android.libraries.matrix.api.media.MediaSource

/** The picture that can stand in for a video sticker (TL-STK-013): its thumbnail, unless that is the video itself. */
fun videoStickerStill(source: MediaSource, thumbnailSource: MediaSource?): MediaSource? {
    return thumbnailSource?.takeIf { it.safeUrl.isNotEmpty() && it.safeUrl != source.safeUrl }
}
