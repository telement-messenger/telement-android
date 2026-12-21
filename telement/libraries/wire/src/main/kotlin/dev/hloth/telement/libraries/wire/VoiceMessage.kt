/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

object VoiceMessage {
    /** The largest waveform sample, which stands for full loudness. */
    const val MAX_WAVEFORM_SAMPLE = 1024

    /**
     * Whether a message's content is a voice message (TL-DAT-010): it has MSC3245's `org.matrix.msc3245.voice`, or
     * the legacy MSC2516 `org.matrix.msc2516.voice`, as Element tells them (any value but `false`, `0`, `""` and `null`).
     */
    fun isVoiceMessage(content: JsonObject): Boolean {
        return content[WireKeys.VOICE].isTruthy() || content[WireKeys.VOICE_LEGACY].isTruthy()
    }

    /**
     * The duration and waveform of a voice message's MSC1767 `org.matrix.msc1767.audio`, if it has one. Samples that
     * aren't numbers are skipped, and the others are cut to 0 to [MAX_WAVEFORM_SAMPLE], as the Rust SDK does.
     */
    fun readAudio(content: JsonObject): VoiceAudio? {
        val audio = content[WireKeys.AUDIO] as? JsonObject ?: return null
        val waveform = (audio["waveform"] as? JsonArray).orEmpty().mapNotNull { sample ->
            sample.numberOrNull()?.toInt()?.coerceIn(0, MAX_WAVEFORM_SAMPLE)
        }
        return VoiceAudio(
            durationMillis = audio["duration"].numberOrNull()?.toLong(),
            waveform = waveform,
        )
    }
}

/**
 * A voice message's MSC1767 audio part.
 * @property durationMillis its duration in milliseconds, if it has one.
 * @property waveform its loudness samples, from 0 to [VoiceMessage.MAX_WAVEFORM_SAMPLE].
 */
data class VoiceAudio(
    val durationMillis: Long?,
    val waveform: List<Int>,
)
