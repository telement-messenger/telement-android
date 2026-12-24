/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.telement

import dev.hloth.telement.libraries.mediavisibility.api.MediaVisibility
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeImage
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeVideo
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.mediaviewer.impl.model.MediaItem
import io.element.android.libraries.mediaviewer.impl.model.eventId
import io.element.android.libraries.mediaviewer.impl.model.mediaInfo

/** Whether the picture or video shows in Media and files. Files do, as the list only names them. */
internal fun MediaVisibility.shows(item: MediaItem.Event, sessionId: SessionId): Boolean = when (item) {
    is MediaItem.Image,
    is MediaItem.Video -> showsPictureOf(item, sessionId)
    is MediaItem.Audio,
    is MediaItem.File,
    is MediaItem.Voice -> true
}

/** Whether the item may be a page of the viewer, which loads it and draws it by its MIME type, whatever it was sent as. */
internal fun MediaVisibility.showsAsPage(item: MediaItem.Event, sessionId: SessionId): Boolean {
    val mimeType = item.mediaInfo().mimeType
    val isDrawnAsPicture = mimeType.isMimeTypeImage() || mimeType.isMimeTypeVideo()
    return if (isDrawnAsPicture) showsPictureOf(item, sessionId) else shows(item, sessionId)
}

/** What nobody sent, such as an avatar, always shows. */
private fun MediaVisibility.showsPictureOf(item: MediaItem.Event, sessionId: SessionId): Boolean {
    val senderId = item.mediaInfo().senderId
    return senderId == null || isShown(item.eventId(), isMine = senderId == sessionId)
}
