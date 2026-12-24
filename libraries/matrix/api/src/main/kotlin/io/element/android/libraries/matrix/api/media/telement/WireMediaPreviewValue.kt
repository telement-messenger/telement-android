/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.media.telement

import io.element.android.libraries.matrix.api.media.MediaPreviewValue

/** The choice as MSC4278's `media_previews` has it (TL-MED-009). */
val MediaPreviewValue.wireValue: String
    get() = when (this) {
        MediaPreviewValue.On -> "on"
        MediaPreviewValue.Private -> "private"
        MediaPreviewValue.Off -> "off"
    }

/** The choice that MSC4278's `media_previews` has. Null when it is something else. */
fun mediaPreviewValueOf(wireValue: String?): MediaPreviewValue? = MediaPreviewValue.entries.find { it.wireValue == wireValue }
