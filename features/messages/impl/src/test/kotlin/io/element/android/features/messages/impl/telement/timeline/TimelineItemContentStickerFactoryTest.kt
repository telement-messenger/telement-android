/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.timeline

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.timeline.factories.event.TimelineItemContentStickerFactory
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemFileContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemStickerContent
import io.element.android.features.messages.impl.timeline.model.event.canBeForwarded
import io.element.android.libraries.androidutils.filesize.FakeFileSizeFormatter
import io.element.android.libraries.matrix.api.media.ImageInfo
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.media.ThumbnailInfo
import io.element.android.libraries.matrix.test.timeline.aStickerContent
import io.element.android.libraries.mediaviewer.test.util.FileExtensionExtractorWithoutValidation
import org.junit.Test

class TimelineItemContentStickerFactoryTest {
    private val sut = TimelineItemContentStickerFactory(
        fileSizeFormatter = FakeFileSizeFormatter(),
        fileExtensionExtractor = FileExtensionExtractorWithoutValidation(),
    )

    @Test
    fun `a picture sticker shows as a sticker`() {
        assertThat(sut.create(aSticker(mimetype = "image/webp"))).isInstanceOf(TimelineItemStickerContent::class.java)
    }

    @Test
    fun `a video sticker with a picture as its thumbnail shows as a sticker`() {
        val sticker = aSticker(mimetype = "video/webm", thumbnailMimetype = "image/webp")
        assertThat(sut.create(sticker)).isInstanceOf(TimelineItemStickerContent::class.java)
    }

    @Test
    fun `a sticker without a mimetype shows as a sticker`() {
        assertThat(sut.create(aSticker(mimetype = null))).isInstanceOf(TimelineItemStickerContent::class.java)
    }

    @Test
    fun `a sticker that is neither a picture nor a video shows as a file`() {
        val result = sut.create(aSticker(mimetype = "application/pdf"))
        assertThat(result).isEqualTo(
            TimelineItemFileContent(
                filename = "cat.pdf",
                fileSize = 8192L,
                caption = null,
                formattedCaption = null,
                isEdited = false,
                mediaSource = MediaSource("mxc://example.org/cat"),
                thumbnailSource = null,
                formattedFileSize = "8192 Bytes",
                fileExtension = "pdf",
                mimeType = "application/pdf",
                isSticker = true,
            )
        )
    }

    @Test
    fun `a sticker shown as a file can't be forwarded, as other stickers can't`() {
        assertThat(sut.create(aSticker(mimetype = "application/pdf")).canBeForwarded()).isFalse()
        assertThat(sut.create(aSticker(mimetype = "image/webp")).canBeForwarded()).isFalse()
    }

    @Test
    fun `a sticker whose thumbnail is not a picture shows as a file`() {
        val result = sut.create(aSticker(mimetype = "video/webm", thumbnailMimetype = "video/webm"))
        assertThat(result).isInstanceOf(TimelineItemFileContent::class.java)
        assertThat((result as TimelineItemFileContent).mimeType).isEqualTo("video/webm")
    }

    @Test
    fun `a WebM sticker needs no still to show as a sticker`() {
        val result = sut.create(aSticker(mimetype = "video/webm")) as TimelineItemStickerContent
        assertThat(result.preferredMediaSource).isEqualTo(MediaSource("mxc://example.org/cat"))
        assertThat(result.stillSource).isNull()
    }

    @Test
    fun `a video sticker that doesn't play shows its still`() {
        val still = MediaSource("mxc://example.org/still")
        val result = sut.create(aSticker(mimetype = "video/mp4", thumbnailMimetype = "image/webp", thumbnailSource = still)) as TimelineItemStickerContent
        assertThat(result.preferredMediaSource).isEqualTo(still)
    }

    @Test
    fun `a video sticker that doesn't play and has no still shows as a file`() {
        listOf(null, MediaSource(""), MediaSource("mxc://example.org/cat")).forEach { thumbnailSource ->
            val result = sut.create(aSticker(mimetype = "video/mp4", thumbnailSource = thumbnailSource))
            assertThat((result as TimelineItemFileContent).isSticker).isTrue()
            assertThat(result.mimeType).isEqualTo("video/mp4")
        }
    }

    private fun aSticker(mimetype: String?, thumbnailMimetype: String? = null, thumbnailSource: MediaSource? = null) = aStickerContent(
        filename = "cat.pdf",
        info = ImageInfo(
            height = 256,
            width = 256,
            mimetype = mimetype,
            size = 8192,
            thumbnailInfo = thumbnailMimetype?.let { ThumbnailInfo(height = 256, width = 256, mimetype = it, size = 1024) },
            thumbnailSource = thumbnailSource,
            blurhash = null,
        ),
        mediaSource = MediaSource("mxc://example.org/cat"),
    )
}
