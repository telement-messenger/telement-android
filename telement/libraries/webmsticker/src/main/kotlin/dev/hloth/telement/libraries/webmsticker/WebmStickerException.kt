/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.webmsticker

/** A WebM sticker that can't be shown or can't go on playing: its still or its last picture stays. */
sealed class WebmStickerException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The file isn't a sticker Telement plays. No decoder was opened. */
internal open class UnreadableStickerException(message: String) : WebmStickerException(message)

/** The clip is too long to play, but its first picture can be shown. */
internal class TooLongStickerException(message: String) : UnreadableStickerException(message)

/** A decoder failed on the file, which counts against the file. */
internal class StickerDecodingException(message: String, cause: Throwable? = null) : WebmStickerException(message, cause)

/** The phone has no decoder to spare, which says nothing about the file. */
internal class NoDecoderException(cause: Throwable?) : WebmStickerException("No VP9 decoder is free", cause)

/** A stranger's file may break a decoder in ways nobody foresaw, which counts against the file too. */
internal fun Exception.toStickerException(): WebmStickerException = this as? WebmStickerException ?: StickerDecodingException("Unexpected error", this)
