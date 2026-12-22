/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.viewer.telement

import io.element.android.libraries.matrix.ui.media.contentvalidation.ContentValidationState
import io.element.android.libraries.mediaviewer.api.MediaViewerEntryPoint
import io.element.android.libraries.mediaviewer.impl.model.GroupedMediaItems
import io.element.android.libraries.mediaviewer.impl.viewer.SingleMediaGalleryDataSource
import io.element.android.libraries.mediaviewer.impl.viewer.toMediaItem
import kotlinx.collections.immutable.persistentListOf

/**
 * The viewer's only page for a sticker shown as a file (TL-DAT-007). The room's media timelines leave stickers out, so
 * opening it among the room's files would give neighbouring pages that never load.
 */
internal fun stickerFileDataSource(
    params: MediaViewerEntryPoint.Params.RoomMedia,
    contentValidationState: ContentValidationState,
) = SingleMediaGalleryDataSource(
    data = GroupedMediaItems(
        imageAndVideoItems = persistentListOf(),
        fileItems = persistentListOf(params.toMediaItem(contentValidationState)),
    ),
)
