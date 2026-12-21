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
}
