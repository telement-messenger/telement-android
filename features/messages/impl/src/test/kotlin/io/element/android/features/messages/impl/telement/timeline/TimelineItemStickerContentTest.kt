/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.timeline

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemStickerContent
import io.element.android.libraries.matrix.api.media.MediaSource
import org.junit.Test

private val file = MediaSource("mxc://example.org/sticker")
private val still = MediaSource("mxc://example.org/still")

class TimelineItemStickerContentTest {
    @Test
    fun `a WebM sticker plays over its still`() {
        listOf("video/webm", "video/webm; codecs=vp9").forEach { mimeType ->
            val content = aStickerContent(mediaSource = file, thumbnailSource = still, mimeType = mimeType)
            assertThat(content.preferredMediaSource).isEqualTo(file)
            assertThat(content.stillSource).isEqualTo(still)
        }
    }

    @Test
    fun `a WebM sticker whose thumbnail is itself has no still`() {
        listOf(null, file, MediaSource("mxc://example.org/sticker#auto"), MediaSource("")).forEach { thumbnail ->
            val content = aStickerContent(mediaSource = file, thumbnailSource = thumbnail, mimeType = "video/webm")
            assertThat(content.preferredMediaSource).isEqualTo(file)
            assertThat(content.stillSource).isNull()
        }
    }

    @Test
    fun `a WebM sticker over 1 MiB isn't downloaded when it has a still`() {
        fun sticker(fileSize: Long, thumbnail: MediaSource?) =
            aStickerContent(mediaSource = file, thumbnailSource = thumbnail, mimeType = "video/webm", fileSize = fileSize)
        assertThat(sticker(1024 * 1024, still).preferredMediaSource).isEqualTo(file)
        assertThat(sticker(1024 * 1024 + 1, still).preferredMediaSource).isEqualTo(still)
        assertThat(sticker(1024 * 1024 + 1, still).stillSource).isNull()
        assertThat(sticker(1024 * 1024 + 1, null).preferredMediaSource).isEqualTo(file)
    }

    @Test
    fun `another video shows as its thumbnail`() {
        val content = aStickerContent(mediaSource = file, thumbnailSource = still, mimeType = "video/mp4")
        assertThat(content.preferredMediaSource).isEqualTo(still)
        assertThat(content.stillSource).isNull()
    }

    @Test
    fun `a picture is shown itself, and has no still`() {
        val content = aStickerContent(mediaSource = file, thumbnailSource = still, mimeType = "image/webp")
        assertThat(content.preferredMediaSource).isEqualTo(file)
        assertThat(content.stillSource).isNull()
    }

    @Test
    fun `a sticker without its file shows as its thumbnail`() {
        listOf("image/webp", "video/webm").forEach { mimeType ->
            val content = aStickerContent(mediaSource = MediaSource(""), thumbnailSource = still, mimeType = mimeType)
            assertThat(content.preferredMediaSource).isEqualTo(still)
        }
    }

    private fun aStickerContent(mediaSource: MediaSource, thumbnailSource: MediaSource?, mimeType: String, fileSize: Long = 8192) =
        aTimelineItemStickerContent(mediaSource = mediaSource, thumbnailSource = thumbnailSource, mimeType = mimeType, fileSize = fileSize)
}
