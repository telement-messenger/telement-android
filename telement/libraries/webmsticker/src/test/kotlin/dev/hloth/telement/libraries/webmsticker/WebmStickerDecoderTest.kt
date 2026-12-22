/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.FileSystem
import org.junit.Test
import org.robolectric.RuntimeEnvironment

class WebmStickerDecoderTest : RobolectricTest() {
    private val options = Options(RuntimeEnvironment.getApplication())
    private val imageLoader = ImageLoader(options.context)

    /** Longer than Telement plays. */
    private val longFile = aWebm(aCluster(*Array(601) { simpleBlock(it) }))

    @Test
    fun `WebM and other EBML files are taken, without reading them`() {
        listOf(ballWebm(), aHeader("matroska")).forEach { file ->
            val source = sourceOf(file)
            assertThat(createDecoder(source)).isInstanceOf(WebmStickerDecoder::class.java)
            assertThat(source.source().readByteArray()).isEqualTo(file)
        }
    }

    @Test
    fun `other files are left to Coil's decoders`() {
        val webp = "RIFF____WEBPVP8X".toByteArray()
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        val mp4 = byteArrayOf(0, 0, 0, 0x18) + "ftypmp42".toByteArray()
        listOf(webp, png, mp4, "GIF89a".toByteArray(), ByteArray(0), ballWebm().copyOf(3)).forEach { file ->
            assertThat(createDecoder(sourceOf(file))).isNull()
        }
    }

    @Test
    fun `files that can't be played fail as stickers`() = runTest {
        val tooLarge = ballWebm().copyOf(1024 * 1024 + 1)
        listOf(tooLarge, aHeader("matroska"), ballWebm().copyOf(10_000)).forEach { file ->
            for (hasStill in listOf(true, false)) {
                assertThat(failureOf(file, hasStill = hasStill)).isInstanceOf(UnreadableStickerException::class.java)
            }
            assertThat(failureOf(file, mayPlay = false)).isInstanceOf(UnreadableStickerException::class.java)
        }
        assertWasReadable(failureOf(ballWebm()))
    }

    @Test
    fun `a clip that is too long shows its first picture when it has no still`() = runTest {
        assertThat(failureOf(longFile, hasStill = true)).isInstanceOf(TooLongStickerException::class.java)
        assertWasReadable(failureOf(longFile, hasStill = false))
        assertWasReadable(failureOf(longFile, mayPlay = false))
    }

    /** Robolectric's phone has no codecs, so that is as far as a file gets here. */
    private fun assertWasReadable(failure: WebmStickerException?) {
        assertThat(failure).isInstanceOf(NoDecoderException::class.java)
    }

    private fun sourceOf(file: ByteArray) = ImageSource(Buffer().write(file), FileSystem.SYSTEM)

    private fun createDecoder(source: ImageSource, mayPlay: Boolean = true, hasStill: Boolean = true): Decoder? {
        return WebmStickerDecoder.Factory(mayPlay, hasStill).create(SourceFetchResult(source, mimeType = null, DataSource.DISK), options, imageLoader)
    }

    private suspend fun failureOf(file: ByteArray, mayPlay: Boolean = true, hasStill: Boolean = true): WebmStickerException? = try {
        createDecoder(sourceOf(file), mayPlay, hasStill)?.decode()
        null
    } catch (expected: WebmStickerException) {
        expected
    }
}
