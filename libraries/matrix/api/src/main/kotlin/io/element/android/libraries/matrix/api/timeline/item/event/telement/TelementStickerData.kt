/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.timeline.item.event.telement

import kotlinx.collections.immutable.ImmutableList

/**
 * What Telement reads from an `m.sticker` that the Rust SDK doesn't (TL-DAT-006 to TL-DAT-008).
 * @property isAnimated whether the sticker's info says it moves: MSC4230's stable flag, else the unstable one; null
 * when neither says.
 * @property packReference the pack the sticker names as its source (MSC4459).
 * @property packLink the `http` or `https` link to a bridged sticker's pack elsewhere, such as Telegram's.
 * @property emoji the sticker's emoji, fully qualified and at most 20, the first of which names it.
 */
data class TelementStickerData(
    val isAnimated: Boolean?,
    val packReference: PackReference?,
    val packLink: String?,
    val emoji: ImmutableList<String>,
) {
    /**
     * The pack a sticker names as its source (MSC4459), as the sticker names it: the room ID isn't checked.
     * @property roomId the pack's room.
     * @property stateKey the pack's state key in that room.
     * @property shortcode the sticker's shortcode in the pack.
     * @property via the servers to join the pack's room through.
     * @property snapshotUrl the `mxc://` URL of the pack's snapshot (TL-DAT-004), which shows the pack without joining
     * its room.
     */
    data class PackReference(
        val roomId: String,
        val stateKey: String,
        val shortcode: String?,
        val via: ImmutableList<String>,
        val snapshotUrl: String?,
    )
}
