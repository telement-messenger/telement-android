/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.viewer.telement

import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.mediaviewer.impl.viewer.MediaViewerPageData

/** What an item of the viewer is known by while the list around it changes. An event can have several, so its ID alone doesn't tell. */
internal data class ViewerItemId(val eventId: EventId?, val url: String?) {
    constructor(eventId: EventId?, mediaSource: MediaSource?) : this(eventId, mediaSource?.safeUrl)
}

/** Null for a loading page. */
internal fun MediaViewerPageData.itemId(): ViewerItemId? {
    return (this as? MediaViewerPageData.MediaViewerData)?.let { ViewerItemId(it.eventId, it.mediaSource) }
}
