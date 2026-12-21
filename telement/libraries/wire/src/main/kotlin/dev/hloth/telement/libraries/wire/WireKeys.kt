/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

/**
 * The names Telement reads or writes on the wire beyond Element's (TL-DAT-016), and the upstream names it reads that the
 * Rust SDK doesn't.
 */
object WireKeys {
    /** MSC4546's flag on an `m.video` that is a round video message, the only one Telement writes (TL-DAT-009). */
    const val VIDEO_NOTE_UNSTABLE = "org.interferolog.circle"

    /** MSC4546's flag once it is accepted, read too (TL-DAT-009). */
    const val VIDEO_NOTE_STABLE = "m.circle"

    /** MSC3245's mark of a voice message, which Element writes (TL-DAT-010). */
    const val VOICE = "org.matrix.msc3245.voice"

    /** MSC2516's legacy mark of a voice message, read too (TL-DAT-010). */
    const val VOICE_LEGACY = "org.matrix.msc2516.voice"

    /** MSC1767's audio part of a voice message: its duration and waveform (TL-DAT-010). */
    const val AUDIO = "org.matrix.msc1767.audio"

    /** MSC3488's location part of a static location, which Element writes (TL-ROM-022). */
    const val LOCATION_UNSTABLE = "org.matrix.msc3488.location"

    /** MSC3488's stable location part, read too (TL-ROM-022). */
    const val LOCATION = "m.location"

    /** MSC3488's asset part of a static location, which Element writes (TL-ROM-022). */
    const val LOCATION_ASSET_UNSTABLE = "org.matrix.msc3488.asset"

    /** MSC3488's stable asset part, read too (TL-ROM-022). */
    const val LOCATION_ASSET = "m.asset"
}
