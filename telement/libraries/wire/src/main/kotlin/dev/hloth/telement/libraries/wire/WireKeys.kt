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

    /** MSC4144's unstable name for whom a message is shown as coming from, as bridges and webhooks write it (TL-ROM-014). */
    const val PER_MESSAGE_PROFILE_UNSTABLE = "com.beeper.per_message_profile"

    /** MSC4144's stable name for it (TL-ROM-014). */
    const val PER_MESSAGE_PROFILE = "m.per_message_profile"

    /** The mautrix bridge a message came through for the user, which ignores messages with its own name (TL-ROM-014). */
    const val DOUBLE_PUPPET_SOURCE = "fi.mau.double_puppet_source"

    /** MSC1767's audio part of a voice message: its duration and waveform (TL-DAT-010). */
    const val AUDIO = "org.matrix.msc1767.audio"

    /** MSC1767's text of a message, for apps that don't know its kind (TL-DAT-010). */
    const val EXTENSIBLE_TEXT_UNSTABLE = "org.matrix.msc1767.text"

    /** MSC3488's location part of a static location, which Element writes (TL-ROM-022). */
    const val LOCATION_UNSTABLE = "org.matrix.msc3488.location"

    /** MSC3488's stable location part, read too (TL-ROM-022). */
    const val LOCATION = "m.location"

    /** MSC3488's asset part of a static location, which Element writes (TL-ROM-022). */
    const val LOCATION_ASSET_UNSTABLE = "org.matrix.msc3488.asset"

    /** MSC3488's stable asset part, read too (TL-ROM-022). */
    const val LOCATION_ASSET = "m.asset"

    /** MSC3488's time of a static location, in milliseconds, which Element writes (TL-ROM-022). */
    const val LOCATION_TIMESTAMP_UNSTABLE = "org.matrix.msc3488.ts"

    /** MSC4230's stable animated flag in an image's info (spec v1.18), which mautrix, gomuks and ruma read (TL-DAT-008). */
    const val IS_ANIMATED = "is_animated"

    /** MSC4230's unstable animated flag in an image's info, which Element reads (TL-DAT-008). */
    const val IS_ANIMATED_UNSTABLE = "org.matrix.msc4230.is_animated"

    /** MSC4459's stable map from a sent image's URL to the pack it came from, read first (TL-DAT-007). */
    const val IMAGE_SOURCE_PACKS = "m.image_source_packs"

    /** MSC4459's unstable map, the only one Telement writes (TL-DAT-007). */
    const val IMAGE_SOURCE_PACKS_UNSTABLE = "com.beeper.msc4459.image_source_packs"

    /** A shared pack's snapshot in the media repository, named in an MSC4459 reference by its `mxc://` URL (TL-DAT-004). */
    const val PACK_SNAPSHOT = "dev.hloth.telement.snapshot"

    /** Telement's list of a sticker's emoji in its image's info, the only one it writes (TL-DAT-006). */
    const val STICKER_EMOJI = "dev.hloth.telement.emoji"

    /** What mautrix bridges say in an image's info about a sticker bridged from another network, read only (TL-DAT-006). */
    const val BRIDGED_STICKER = "fi.mau.bridged_sticker"

    /** What maunium's importer says about a sticker from Telegram, in its content or its info, read only (TL-DAT-006). */
    const val TELEGRAM_STICKER = "net.maunium.telegram.sticker"

    /**
     * MSC3890's account data with a device's notification settings, before the device's ID. Element, and so Desktop, reads and
     * writes only this name, not the stable `m.local_notification_settings` (TL-NTF-001).
     */
    const val LOCAL_NOTIFICATION_SETTINGS_PREFIX = "org.matrix.msc3890.local_notification_settings."

    /** MSC4278's stable account data on which media and invite avatars show, for the account or a room, read first (TL-MED-009). */
    const val MEDIA_PREVIEW_CONFIG_STABLE = "m.media_preview_config"

    /** MSC4278's unstable name for it, the only one that Element, and so Desktop, reads and writes (TL-MED-009). */
    const val MEDIA_PREVIEW_CONFIG_UNSTABLE = "io.element.msc4278.media_preview_config"

    /** The push rules in the account data. The first sync brings them for every account, so without them none has ended (TL-MED-009). */
    const val PUSH_RULES = "m.push_rules"

    /** The account data with the settings that Element Web, Desktop and Telement share (TL-DAT-013). */
    const val WEB_SETTINGS = "im.vector.web.settings"

    /** The emoji history in the account data (spec v1.18), the only one Telement writes (TL-DAT-017). */
    const val RECENT_EMOJI = "m.recent_emoji"

    /** The history of Element X and of older versions of Element Web, read too (TL-DAT-017). */
    const val RECENT_EMOJI_LEGACY = "io.element.recent_emoji"

    /** MSC2545's state event of a pack, the only one Cinny, FluffyChat and Nheko know (TL-DAT-001). */
    const val IMAGE_PACK_UNSTABLE = "im.ponies.room_emotes"

    /** The account data with the packs the user turned on for every room (spec v1.19, TL-DAT-002). */
    const val IMAGE_PACK_ROOMS = "m.image_pack.rooms"

    /** MSC2545's name for it, the only one Cinny knows (TL-DAT-002). */
    const val IMAGE_PACK_ROOMS_UNSTABLE = "im.ponies.emote_rooms"

    /** The account data with one personal pack, from before the spec, read only (TL-STK-003). */
    const val USER_IMAGE_PACK_LEGACY = "im.ponies.user_emotes"

    /** MSC4377's position of a pack that is on for every room, a text that is compared as text (TL-DAT-002). */
    const val PACK_ORDER = "com.enovale.msc4377.order"

    /** MSC4389's position of an image in its pack (TL-DAT-001). */
    const val IMAGE_ORDER = "fi.mau.msc4389.order"

    /** The pack that a copy of a pack was made from, in the copy's `pack` part (TL-DAT-003). */
    const val PACK_SOURCE = "dev.hloth.telement.source"

    /** MSC4476's type of a room that holds image packs, the only one Telement writes (TL-LST-023). */
    const val IMAGE_PACK_ROOM_TYPE_UNSTABLE = "com.beeper.image_pack"

    /** MSC4476's stable room type, read too (TL-LST-023). */
    const val IMAGE_PACK_ROOM_TYPE_STABLE = "m.image_pack"
}
