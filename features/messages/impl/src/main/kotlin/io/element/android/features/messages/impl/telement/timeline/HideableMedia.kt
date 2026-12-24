/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.timeline

import io.element.android.features.messages.impl.timeline.model.event.TimelineItemAttachmentsContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemGalleryContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemImageContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemVideoContent

/** Whether the message's menu can hide its pictures and videos. For stickers and files it can't, as on Desktop (TL-MED-009). */
internal fun TimelineItemEventContent.hasPicturesOrVideos(): Boolean {
    return this is TimelineItemImageContent ||
        this is TimelineItemVideoContent ||
        this is TimelineItemGalleryContent ||
        this is TimelineItemAttachmentsContent && hasPreviews
}
