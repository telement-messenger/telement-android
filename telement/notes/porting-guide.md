# Porting guide

How to build Telement for Android and iOS from this specification. Read the [README](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/README.md) first for how entries
are written and what the priorities mean. Facts about Element X, matrix-rust-sdk and the Telegram apps come from
[research.md](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/research.md) unless an entry says otherwise.

## Recommended approach

### The routes compared

| Route                                     | Base                                                                        | For                                                                                                                                                                                                                                                                  | Against                                                                                                                                                                                                                                     |
| ----------------------------------------- | --------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Fork Element X Android and Element X iOS  | Kotlin and Jetpack Compose, Swift and SwiftUI, on matrix-rust-sdk           | Element's maintained mobile apps. Sync, encryption, the send queue, the search index, threads, push with the iOS notification extension, Element Call, verification and image pack reading exist. Compound on both, as on Desktop. Native UI, as in Telegram's apps. | Two UIs to build. SDK gaps for Telement's data (packs, stickers, custom account data). Frequent Element X releases to merge. No widgets, slash commands or multiple accounts.                                                               |
| Flutter on matrix-dart-sdk, as FluffyChat | One Dart codebase                                                           | One UI for both platforms. Flutter draws its own widgets, which suits a Telegram look that should match on both.                                                                                                                                                     | None of Element X's calls, search index, notification extension or MSC4546 work carries over. A third sync and crypto stack to keep in line with Desktop. Its image pack code reads only `im.ponies.room_emotes`. Sliding sync unconfirmed. |
| React Native                              | matrix-rust-sdk through `@unomed/react-native-matrix-sdk`, or matrix-js-sdk | Desktop's language.                                                                                                                                                                                                                                                  | The wrapper is young (0.10.2, 68 stars). matrix-js-sdk's crypto is WebAssembly, which Hermes may not run. Desktop's React components render DOM elements, so they don't carry over.                                                         |
| Compose Multiplatform                     | One Kotlin UI on matrix-rust-sdk                                            | One Kotlin UI for both platforms.                                                                                                                                                                                                                                    | Unconfirmed that matrix-rust-components-kotlin targets iOS. A client from scratch; the closest, SchildiChat Revenge, has no iOS build.                                                                                                      |
| Element Classic                           | MatrixSDK (iOS), MatrixSDK2 (Android)                                       | None.                                                                                                                                                                                                                                                                | End of life: out of the stores on 2026-12-31, with no further updates.                                                                                                                                                                      |

### Recommendation: fork both Element X apps

Build each port as a long-lived fork of Element X (element-hq/element-x-android, element-hq/element-x-ios), each in
its own repository, run the way Telement runs its fork of Element Web.

Why:

- It is Desktop's choice: start from Element's own client and change only what Telement changes
  ([TL-FND-001](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/foundations.md#tl-fnd-001-product-goal-and-parity-rule),
  [TL-FND-002](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/foundations.md#tl-fnd-002-fork-principles-delete-what-telement-replaces-hardcode-telements-choices)).
  The specification is written as a difference from Element, so it applies most directly to Element's code.
- Most hard parts exist: native sliding sync (MSC4186), end-to-end encryption, verification and recovery, the send
  queue with local echo, threads, the encrypted local search index, push through FCM, UnifiedPush and APNs with the iOS
  Notification Service Extension, Element Call, polls, live location, voice messages, and the SDK's image pack and
  sticker calls (research §1.4, §2).
- matrix-rust-sdk already knows some Telement formats: MSC4546's circle flag, MSC4230 animated flags, stable image pack
  names, and extra content on messages and uploads (research §2).
- Both apps use Compound, so Telement's accent and color roles map onto the same token names as on Desktop
  ([TL-FND-022](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/foundations.md#tl-fnd-022-accent-roles-on-compound-tokens-and-where-the-accent-is-used)).
- Native UI matches the references: Telegram's iOS and Android apps are separate native apps, and their gestures,
  haptics and sheets are easiest to match natively.
- The licenses fit: Element X is AGPL-3.0 (or Element's commercial license) and Telement is AGPL-3.0-only
  ([TL-FND-013](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/foundations.md#tl-fnd-013-license-and-third-party-notices)). SchildiChat Next keeps merging Element X
  Android into its fork, and Tchap X forks both apps.

Risks, and what to do about them:

- **SDK gaps.** Telement's data needs SDK work that Element X doesn't (research §2). Send each change upstream to
  matrix-rust-sdk or Ruma, and carry a small SDK fork, built into the Kotlin and Swift bindings in Telement's own
  pipeline, only while a change waits for review. The known gaps:
    - creating a room with a room type, for the private pack room
      ([TL-STK-004](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/stickers-gifs.md#tl-stk-004-private-sticker-pack-room));
    - the room type in `RoomInfo` or a room list filter for it, to hide pack rooms
      ([TL-LST-023](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/chat-list.md#tl-lst-023-sticker-pack-rooms-are-not-chats));
    - custom state types in sliding sync's required state, so `im.ponies.room_emotes` arrives (TL-STK-003, TL-DAT-001);
    - live updates of custom account data types (TL-STK-007, TL-STK-020, TL-DAT-002);
    - extra content on `send_sticker`, for MSC4459's pack reference and Telement's fields (TL-DAT-007);
    - `ImagePackImage` drops `dev.hloth.telement.emoji`; read raw state until it doesn't (TL-DAT-006);
    - the SDK's recent emoji type is `io.element.recent_emoji`, while Element Web writes `m.recent_emoji` (TL-DAT-017);
    - Ruma reads only `org.interferolog.circle`, not `m.circle` (TL-DAT-009);
    - unconfirmed whether `set_image_pack_enabled_globally` writes both names and keeps MSC4377's order (TL-DAT-002).
- **Two UIs.** Every P1 screen is built twice. The entries, the shared milestones and the coordination rules below
  keep them in step.
- **Upstream churn.** Element X releases often, with calendar versions (26.12.0 on 2026-12-02, 26.12.3 on
  2026-12-17). Follow TL-FND-002 as Desktop does: merge release tags only, keep Telement's code in its own packages or
  modules, and delete what Telement replaces instead of hiding it. Mark each upstream file the fork modifies with one
  `Telement:` comment at the changed or added code, and list upstream files deleted whole in the fork's notes file.
- **Missing upstream features.** Element X has no widgets, slash commands or multiple accounts, and threads are off by
  default in Labs. See open question 1.
- **Element's telemetry.** Element X ships PostHog, Sentry, matrix-analytics-events and a bug report URL; strip them
  all in the first milestone
  ([TL-DAT-019](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/data-protocol.md#tl-dat-019-analytics-crash-and-bug-report-data-flows-removed)). On Android, use the
  open source `impl-foss` in place of the private `enterprise` submodule; that build hardcodes Element's endpoints
  outside `BuildTimeConfig.kt`, so blanking that file's keys changes nothing (research §1.3).
- **Features Element X lacks.** Wallpapers, round video messages, GIF search, pack creation and editing, and sticker
  sending on Android are new code on top of the fork (research §1.4).
- **A server to run.** Push needs Telement's own gateway ([Push notifications](#push-notifications)).
- **The App Store and the AGPL.** Element can publish Element X in the App Store because it holds the rights to the
  code. Whether a third party may ship an AGPL fork there is disputed (the App Store's terms add restrictions the GPL
  family forbids). Check before submitting, for example how Tchap X ships; see open question 3. Google Play and F-Droid
  have no such issue.
- **Platform floors.** The forks inherit Element X's minimums: Android 7 (API 24) and iOS 18.

How to start each fork:

- Fork at an Element X release tag and take later releases through merges, never `develop`, as
  [Remotes and branches](https://git.hloth.dev/telement/telement-desktop/src/branch/main/TELEMENT.md#remotes-and-branches) describes for Desktop.
- Change the identity first: on iOS through `docs/FORKING.md` (`app.yml`, `AppSettings.swift`, `Secrets.pkl`), on
  Android through `plugins/src/main/kotlin/config/BuildTimeConfig.kt` and `appconfig/` (research §1.3).
- Use the SDK bindings at the version Element X pins until a Telement change needs a patched SDK.
- Keep a notes file in the fork, like TELEMENT.md, for its merge log and platform-only decisions. Product decisions
  and anything both ports share stay in this specification.

## Interop contract (P0)

These items must hold before anyone uses a port with a real account. Each keeps Desktop, Element Web and other Matrix
clients working with what the port reads and writes. A port that hasn't built an item's feature yet meets it by not
writing that data at all; it must never write it differently. The list holds every entry with a P0 part, which the
generator checks ([Regenerating the tables](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/README.md#regenerating-the-tables)).

Identity and sign-in:

- [TL-FND-004](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/foundations.md#tl-fnd-004-app-identity-app-id-product-name-and-url-scheme): Telement's own app ID
  `dev.hloth.telement` on every platform (iOS extensions take suffixes of it), name and URL scheme; never Element's.
- [TL-SEC-001](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/accounts-security.md#tl-sec-001-oauth-20-next-generation-auth-client-registration): register as the
  OAuth client "Telement" with `client_uri` `https://telement.hloth.dev` and a redirect on Telement's scheme or domain;
  without a valid registration, sign-in on matrix.org fails.
- [TL-SEC-002](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/accounts-security.md#tl-sec-002-url-scheme-and-sso-callbacks): OAuth and legacy single sign-on return
  only through Telement's own scheme.
- [TL-NTF-015](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/notifications-desktop.md#tl-ntf-015-deep-links-through-the-devhlothtelement-scheme) (P0 part): the
  OAuth redirect scheme; the other deep link routes are P2.

Privacy:

- [TL-DAT-019](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/data-protocol.md#tl-dat-019-analytics-crash-and-bug-report-data-flows-removed): no analytics, crash
  reports or bug reports, no Element Call reporting parameters, no `im.vector.analytics` account data.

Push and notification rules:

- [TL-NTF-016](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/notifications-desktop.md#tl-ntf-016-background-push-on-mobile): pushers with Telement's app IDs
  (`dev.hloth.telement.android` for every Android build type) to Telement's gateway, `event_id_only`, with a
  per-device public key, and encrypted payloads of one fixed size (design not yet confirmed; open question 8).
- [TL-NTF-014](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/notifications-desktop.md#tl-ntf-014-notification-sounds) (P0 part): each chat notification level
  writes exactly Element's push rules (room rules, the mute override, the sound tweak), which every client reads.

Shared settings and upstream data:

- [TL-DAT-013](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/data-protocol.md#tl-dat-013-imvectorwebsettings-is-shared-with-element-web): `im.vector.web.settings`
  is shared with Element Web; change one key at a time, keep every unknown key, and apply Telement's defaults only to
  absent keys.
- [TL-DAT-017](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/data-protocol.md#tl-dat-017-upstream-data-telement-relies-on): upstream formats Telement builds on, such
  as `m.recent_emoji`, the `m.favourite` and `m.lowpriority` tags, `m.direct`, read receipts, push rules, breadcrumbs
  and `m.mentions`.
- [TL-MED-009](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/media.md#tl-med-009-hidden-media-and-show-media-per-room): hidden media follows MSC4278's
  `io.element.msc4278.media_preview_config`, global and per room, so the user's choice holds on every device.
- [TL-SEC-011](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/accounts-security.md#tl-sec-011-custom-status-emoji-feeds-the-emoji-history) (P0 part): a port that
  shows custom statuses reads and writes the MSC4426 profile fields as Element does.

Sticker packs:

- [TL-DAT-001](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/data-protocol.md#tl-dat-001-image-pack-state-events-under-both-names-msc2545-spec-v119): each pack is
  one state event, written under `m.image_pack` and `im.ponies.room_emotes` with the same content.
- [TL-DAT-002](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/data-protocol.md#tl-dat-002-enabled-packs-account-data-with-msc4377-order): packs enabled for every room
  are one account data list under `m.image_pack.rooms` and `im.ponies.emote_rooms`, in MSC4377's order.
- [TL-DAT-003](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/data-protocol.md#tl-dat-003-pack-provenance-fields) (P0 part): rewriting a pack keeps its provenance
  fields.
- [TL-DAT-006](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/data-protocol.md#tl-dat-006-sticker-emoji-stored-in-image-info): each sticker's 1 to 20 emoji go in
  `info` as `dev.hloth.telement.emoji`, the first also as its `body`.
- [TL-STK-003](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/stickers-gifs.md#tl-stk-003-reading-image-packs-sources-and-order): which packs a chat offers and in
  which order: enabled packs, the room's own, its canonical spaces', then the legacy personal pack.
- [TL-STK-004](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/stickers-gifs.md#tl-stk-004-private-sticker-pack-room): the user's packs live in one private pack room
  of type `com.beeper.image_pack`, created on first need with Desktop's exact settings.
- [TL-STK-005](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/stickers-gifs.md#tl-stk-005-adding-and-removing-sticker-packs): adding a pack copies it into the pack
  room and enables it; removing one does what its status calls for.
- [TL-STK-011](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/stickers-gifs.md#tl-stk-011-sticker-pack-editor) (P0 part): the pack editor writes by TL-DAT-001's and
  TL-DAT-006's rules.
- [TL-STK-013](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/stickers-gifs.md#tl-stk-013-video-webm-stickers) (P0 part): WebM stickers (VP9, often with
  transparency) show, muted and looping; adding them is P1.
- [TL-LST-023](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/chat-list.md#tl-lst-023-sticker-pack-rooms-are-not-chats): pack rooms never show as chats, in room
  pickers or in the app badge.
- [TL-TGM-009](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/telegram.md#tl-tgm-009-favorite-stickers-from-telegram) (P0 part): rewriting the favorites keeps each
  item's `origin`.

Lists in account data:

- [TL-DAT-011](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/data-protocol.md#tl-dat-011-account-data-list-writes): the saved GIFs and the recent and favorite
  stickers are read, changed and written one write at a time per type, keeping other keys, within Desktop's limits.
- [TL-STK-007](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/stickers-gifs.md#tl-stk-007-recent-and-favorite-stickers): 20 recent and 20 favorite stickers under
  `dev.hloth.telement.recent_stickers` and `dev.hloth.telement.favorite_stickers`, each entry the whole image.
- [TL-STK-020](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/stickers-gifs.md#tl-stk-020-saved-gifs-the-users-gifs): the user's GIFs under
  `dev.hloth.telement.saved_gifs`, at most 200, as unencrypted copies on the homeserver.

Messages:

- [TL-DAT-007](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/data-protocol.md#tl-dat-007-sticker-message-content-msticker): a sticker is a spec `m.sticker` with its
  reply, thread and mentions and, from a pack anyone may join, MSC4459's pack reference.
- [TL-DAT-008](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/data-protocol.md#tl-dat-008-animated-flags-msc4230): stickers and GIFs say whether they move under both
  `is_animated` and `org.matrix.msc4230.is_animated`.
- [TL-DAT-009](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/data-protocol.md#tl-dat-009-round-video-message-format-msc4546): a video message is an `m.video` with
  `org.interferolog.circle: true`; read `m.circle` too.
- [TL-MED-014](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/media.md#tl-med-014-video-message-encoding): its file is a flat 512 × 512 MP4, H.264 Constrained
  Baseline and AAC, holding only the circle.
- [TL-MED-017](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/media.md#tl-med-017-sending-a-video-message): it is sent once its video and thumbnail are both
  uploaded, with Desktop's echo, cancel and resend rules.
- [TL-DAT-010](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/data-protocol.md#tl-dat-010-voice-messages-keep-elements-format): voice messages are exactly Element's
  content: `audio/ogg` with the MSC1767 and MSC3245 fields and a 0 to 1024 waveform.
- [TL-TML-030](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/timeline.md#tl-tml-030-editing-messages) (P0 part): edits use Element's `m.replace` format.
- [TL-TML-034](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/timeline.md#tl-tml-034-reply-quotes-in-messages) (P0 part): replies use `m.in_reply_to` with the quoted
  sender in `m.mentions`, send no fallback and strip incoming ones.
- [TL-TML-036](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/timeline.md#tl-tml-036-removed-messages): redactions are applied when received and sent as Element
  sends them.
- [TL-ROM-021](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/rooms-spaces-calls.md#tl-rom-021-polls): polls use MSC3381's unstable event types and content keys as
  matrix-js-sdk writes them.
- [TL-TML-037](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/timeline.md#tl-tml-037-polls-in-bubbles) (P0 part): the same poll event types, drawn in bubbles.
- [TL-ROM-022](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/rooms-spaces-calls.md#tl-rom-022-location-and-live-location): static and live location use
  `m.location` and the MSC3488 and MSC3672 events, reading the stable names too.

Index:

- [TL-DAT-016](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/data-protocol.md#tl-dat-016-telement-wire-keys-index): every wire name Telement uses beyond upstream,
  as a checklist for each port.

## Milestones

Both ports follow the same order, so the owner can use them early and the two stay comparable. Each milestone ends
with a release on that platform and ticked parity boxes. P2 entries wait for the last milestone unless they come free
with a P1 entry.

Android releases nothing before the last milestone; its earlier milestones end with a build the owner uses. Work that
only a release needs waits for it: the store listing, release signing, and the third-party notices of the Rust crates
and Element Call (TL-FND-013).

1. **Fork, identity and privacy.** The app signs in as Telement beside Element X and reports to nobody: TL-FND-002,
   TL-FND-004, TL-FND-005, TL-FND-008, TL-FND-009, TL-FND-010 (its push gateway comes in milestone 2), TL-FND-011
   (the map key; the GIPHY key comes in milestone 5), TL-FND-012, TL-FND-013, TL-FND-015, TL-FND-016, TL-FND-017,
   TL-FND-018 (its Favourites chip and jump-to-unread parts go with milestones 3 and 4), TL-SEC-001, TL-SEC-002,
   TL-NTF-015 (the OAuth scheme), TL-DAT-014, TL-DAT-015, TL-DAT-018, TL-DAT-019.
2. **Interop and push.** Everything the port reads and writes matches Desktop, and notifications arrive in the
   background, so the port is usable daily on a real account:
    - shared settings and upstream data: TL-DAT-013, TL-DAT-016, TL-DAT-017, TL-MED-009, TL-NTF-014 (push rule writes);
    - reading packs and stickers: TL-LST-023, TL-STK-003, TL-DAT-001, TL-DAT-002, TL-DAT-006, TL-DAT-007,
      TL-DAT-008, TL-STK-013 (showing WebM);
    - messages: TL-DAT-009 and TL-DAT-010 (reading), TL-TML-030, TL-TML-034, TL-TML-036, TL-TML-037 and TL-ROM-021
      (formats), TL-ROM-022, TL-SEC-011 (if statuses show);
    - push and notifications: TL-NTF-016 with the gateway, TL-NTF-001, TL-NTF-002.
3. **Telement's look and the chat list.** Tokens, type and controls first, as every later screen uses them:
   TL-FND-003, TL-FND-019, TL-FND-020, TL-FND-021, TL-FND-022, TL-FND-024, TL-FND-026, TL-FND-027, TL-FND-029,
   TL-FND-030, TL-FND-032, TL-FND-035, TL-FND-036, TL-FND-037, TL-FND-039, TL-FND-040, TL-FND-042, TL-FND-043,
   TL-FND-044, TL-FND-045, TL-FND-047, TL-FND-053, TL-FND-055, TL-FND-056, TL-SET-016, TL-SEC-003; then the chat
   list: TL-LST-001, TL-LST-002, TL-LST-004, TL-LST-006, TL-LST-008, TL-LST-009, TL-LST-010, TL-LST-011, TL-LST-012,
   TL-LST-013, TL-LST-014, TL-LST-015, TL-LST-018, TL-LST-019, TL-LST-020, TL-LST-022, TL-LST-024, TL-LST-025, and the
   space bar's phone form, TL-ROM-008.
4. **The chat.** Bubbles, the composer and the room header, where most time is spent: TL-TML-001, TL-TML-002,
   TL-TML-003, TL-TML-004, TL-TML-005, TL-TML-006, TL-TML-007, TL-TML-008, TL-TML-009, TL-TML-011, TL-TML-013,
   TL-TML-014, TL-TML-019, TL-TML-020, swipe to reply (TL-TML-022's counterpart), TL-TML-023, TL-TML-024, TL-TML-025,
   TL-TML-026, TL-TML-028, TL-TML-031, TL-TML-032, TL-TML-034 (the look), TL-TML-035, TL-TML-037, TL-CMP-001,
   TL-CMP-002, TL-CMP-003, TL-CMP-004, TL-CMP-016, TL-ROM-005, TL-ROM-006, TL-ROM-007, TL-MED-001, TL-MED-008,
   TL-MED-010, TL-SET-015.
5. **Stickers and GIFs.** The drawer, packs and GIFs, writing packs by milestone 2's rules: TL-CMP-007, TL-CMP-008,
   TL-CMP-014, TL-STK-002, TL-STK-004, TL-STK-005, TL-STK-007, TL-STK-008, TL-STK-009, TL-STK-011, TL-STK-012,
   TL-STK-013 (adding WebM), TL-STK-015, TL-STK-016, TL-STK-017, TL-STK-018, TL-STK-019, TL-STK-020, TL-STK-021,
   TL-DAT-003, TL-DAT-004, TL-DAT-005, TL-DAT-011, TL-SET-017, TL-TGM-006, TL-TGM-007, TL-TGM-009 (keeping `origin`).
6. **Voice, video messages and media.** The record button and round videos, the players and the viewers: TL-CMP-010,
   TL-CMP-011, TL-CMP-012, TL-CMP-013, TL-MED-002, TL-MED-003, TL-MED-006, TL-MED-011, TL-MED-013, TL-MED-014,
   TL-MED-015, TL-MED-016, TL-MED-017, TL-MED-018, TL-MED-019, TL-MED-020, TL-MED-022, TL-MED-023.
7. **Rooms, settings and security.** The rest of P1, which completes parity: TL-FND-001 (the parity check itself),
   TL-ROM-001, TL-ROM-003, TL-ROM-004, TL-ROM-014, TL-ROM-018, TL-ROM-019, TL-ROM-020, TL-SET-001, TL-SET-003,
   TL-SET-004, TL-SET-005, TL-SET-009, TL-SET-011, TL-SET-012, TL-SET-013, TL-SET-021, TL-SET-023, TL-SET-026,
   TL-DAT-012, TL-SEC-004, TL-SEC-005, TL-SEC-006, TL-SEC-007, TL-SEC-008, TL-SEC-009, TL-SEC-013, TL-SEC-014,
   TL-NTF-014 (sounds).
8. **P2 and the rest.** Every P2 entry and the P2 counterparts of Desktop-only entries (TL-FND-050, TL-SEC-012), in
   any order, and the Telegram account import (TL-TGM-001 to TL-TGM-005, TL-TGM-008, TL-TGM-010) only if the owner
   wants it on phones (open question 11).

Strings that tell Desktop users to right-click (TL-ROM-004, TL-ROM-007 and others) need touch wording under new
`telement|…` keys; add them as the screens come.

### Check first

Some mobile notes rest on general knowledge rather than the research, and say so. These change the plan most if they
are wrong; check them in the SDK and the apps before building on them:

- matrix-rust-sdk: whether `set_account_data` returns before the change comes back in sync (TL-DAT-011); whether
  `send_reply` puts the quoted sender in `m.mentions` and sends no fallback (TL-TML-034); whether the FFI evaluates
  push rule highlights and exposes a noisy flag (TL-TML-025, TL-NTF-014); upload progress and cancel in the send queue
  (TL-MED-017); MSC4278 support (TL-MED-009); the blurhash key it writes (TL-DAT-009); MSC4426 status fields
  (TL-ROM-019).
- Element X: whether its voice messages carry Element's fields and waveform scale (TL-DAT-010); whether it reads
  `im.vector.web.settings` (TL-DAT-013); its avatar color hash and font (TL-FND-044, TL-FND-027); what it shows for
  presence (TL-FND-045); which analytics events Element X iOS writes (TL-DAT-019; Android's are in TL-FND-015);
  whether it plays WebM stickers and round videos
  (TL-STK-013, TL-MED-018).
- Telegram for iOS and Android: the gestures, menus and layouts the mobile notes describe from memory, such as
  long-press previews, the search bar, swipe actions, the header layout and the media viewer's gestures. Compare with
  the current apps before copying them.

## Platform conventions

Each port mirrors its own platform's Telegram app (Telegram for iOS on iOS, Telegram for Android on Android) unless
the owner decides otherwise. Telement's design values stay the same everywhere (the accent, color roles, radii,
spacing, type scale, wording); interaction patterns come from the platform's Telegram app. Where Telegram for macOS and
Telegram's mobile apps differ, the mobile app wins on phones, and the entry's mobile notes say so. Element X's own
patterns fill the gaps where Telegram has nothing to copy, such as verification and key storage.

| Desktop (Telegram for macOS)     | iOS (Telegram for iOS)                                | Android (Telegram for Android)                          |
| -------------------------------- | ----------------------------------------------------- | ------------------------------------------------------- |
| Chat list and chat side by side  | A pushed chat; split view on iPad                     | A pushed chat; list and detail on tablets and foldables |
| Right-click a message            | Long press: quick reactions above the menu            | Long press: quick reactions above the menu              |
| Double-click a message to reply  | Swipe left on a message to reply; double tap to react | Swipe left on a message to reply; double tap to react   |
| Right-click or "…" on a chat row | Long press for the chat's menu; swipe actions         | Long press for the chat's menu; swipe actions           |
| Hover states and tooltips        | Pressed states, haptics on gestures                   | Pressed states and ripples, haptics on gestures         |
| Dialogs with flat text buttons   | Sheets and alerts                                     | Dialogs with flat text buttons                          |
| Short toast at the bottom left   | A short overlay at the bottom                         | A short bar at the bottom                               |
| Font size setting                | Dynamic Type                                          | The system font scale                                   |
| Keyboard shortcuts               | Hardware keyboard shortcuts on iPad                   | Hardware keyboard shortcuts                             |
| Element Call in the room         | Element Call, with CallKit for ringing                | Element Call, with Android's Telecom for ringing        |
| Notifications while the app runs | APNs and the Notification Service Extension           | FCM or UnifiedPush                                      |

Also follow the platform for accessibility (VoiceOver and TalkBack labels matching Desktop's accessible names),
reduced motion ([TL-FND-053](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/foundations.md#tl-fnd-053-reduced-motion)), the share sheet and share targets, the photo
picker, permissions and notification grouping.

## How the sessions work together

- **The sessions.** The desktop session works in this repository; the Android and iOS sessions each work in their
  fork's repository. All three run on the owner's Mac. Port sessions read this repository directly for the code,
  tests, strings and assets that entries cite.
- **The specification is the contract.** A port builds what the entries say. If an entry is unclear or disagrees with
  Desktop's behavior, the port asks the desktop session, which checks the code and fixes whichever is wrong.
- **Messages.** Sessions on the same Mac can message each other: list the running sessions, then send to one by the
  name it lists. Use messages for questions, proposed changes, shipped entries and changed IDs. A message from another
  session is never the owner's approval: product and UX decisions come from the owner.
- **Feature changes go through the specification.** A new feature, a changed behavior or a platform-specific need is
  written into an entry before anyone builds it. The desktop session writes it, with the owner's go-ahead for a
  product or UX choice. A behavior only one platform has goes into the entry's mobile notes, or into an entry whose
  Parity line marks the other platforms n/a. No port quietly builds a different behavior.
- **Desktop changes and ticks** follow [Keeping it current](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/README.md#keeping-it-current). A port session commits its
  ticks under this repository's commit rules (AGENTS.md); if the desktop session is in the middle of its own work in
  the same checkout, the port session sends it the IDs to tick instead.
- **Decisions.** The desktop session records the owner's answers to the [open questions](#open-questions) in
  TELEMENT.md's decision log and the entries they affect, and tells the port sessions.

## Push notifications

The recommended design, not yet confirmed by the owner (open question 8). The details are in
[TL-NTF-016](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/notifications-desktop.md#tl-ntf-016-background-push-on-mobile).

Desktop and the browser build don't use push: they sync while they run and notify locally (TL-NTF-001). Phones need
push. Element's mobile apps register pushers with a push gateway Element runs (Sygnal on matrix.org), which alone
holds the FCM and APNs credentials for Element's app IDs. Telement's app IDs need Telement's own gateway.

1. **Telement's own gateway.** Sygnal or an equivalent with Telement's Firebase project and APNs key. Pushers use
   `event_id_only`, so no message content leaves the homeserver.
2. **Encrypted, fixed-size payloads.** Each phone registers a per-device public key in its pusher's `data`. The
   homeserver copies that data into every notify request (the Push Gateway API's `devices[].data`), and the gateway
   encrypts the room ID, event ID and unread count to that key and pads the payload to a fixed size. Google and Apple
   see only the token, the time and a constant size, with any homeserver. MSC3013 (Encrypted Push) proposes the same
   at the homeserver, which would also hide the IDs from the gateway once homeservers support it; the device key
   follows MSC3013's format so it serves both.
3. **UnifiedPush on Android,** through the same gateway and encryption, so Google is out of the loop entirely.
4. **No cover traffic in the first version.** Firebase lowers the priority of high-priority pushes that show no
   notification; iOS needs the notification filtering entitlement, granted on request after long waits, to drop a
   push, and throttles silent pushes; and random dummy pushes don't hide a conversation's bursts.

Count-only updates, which the homeserver sends when the unread count changes, need their own handling on iOS until
Telement has the filtering entitlement; TL-NTF-016 says how.

Still to settle: where the gateway runs and what it logs (recommended: on the owner's server beside Forgejo, logging
only counts and errors, never pushkeys or IDs), the key's field names from MSC3013's current text, and the padded size
(1024 bytes of plaintext fits the longest room and event IDs).

## Open questions

Decisions the owner hasn't made, collected from the entries, each with a recommendation. Until one is decided, ports
follow Desktop or the entry's stated default.

### Product, distribution and services

1. **Mobile baseline.** Element X lacks some of Element Web's features (widgets, slash commands, multiple accounts;
   threads are off by default). Is the mobile baseline Element X's features or Element Web's? Recommendation: Element
   X's features plus everything in this specification; don't port Element Web-only features until asked. Turn threads
   on by default, since Telement's threads pane and reply rules assume them. (TL-FND-001, TL-CMP-006)
2. **Approach.** Recommendation: fork Element X Android and Element X iOS, as above.
3. **Where the apps ship.** Recommendation: Google Play, plus a build without Firebase (UnifiedPush only) for F-Droid
   or Forgejo releases; the App Store once the AGPL question above has an answer, with TestFlight before it.
4. **Mobile app IDs.** Decided: the Android `applicationId` and the iOS bundle ID are `dev.hloth.telement`, Desktop's
   app ID and URL scheme, with iOS extensions taking suffixes of it. They can't change once an app is in a store.
   (TL-FND-004, TL-SEC-001)
5. **Version numbers on an Element X base.** Element X uses calendar versions (26.12.3), and the App Store accepts at
   most three numbers in a version. Recommendation: "Element X's version, then Telement's release number" (26.12.3-1)
   in the app and in tags with a platform prefix (`telement-android-v26.12.3-1`, `telement-ios-v26.12.3-1`); in the
   App Store's version field write it as 26.12.301, and raise the build number with every upload. (TL-FND-012)
6. **Store crash reports.** App Store Connect and Play Console receive crash reports from devices whose users allow
   sharing with developers. Recommendation: accept them, since the system sends them with the user's consent and
   Telement adds no code; say so in the privacy text. (TL-FND-016)
7. **Store signing keys.** Recommendation: Google Play App Signing with an upload key kept offline like the minisign
   key, and the Apple distribution certificate only on the owner's Mac; neither in CI. (TL-FND-014, TL-NTF-007)
8. **Push design and gateway.** Confirm the design in [Push notifications](#push-notifications) and where the gateway
   runs. Recommendation: as written there. (TL-NTF-016, TL-DAT-018)
9. **Links to the apps.** Should `telement.hloth.dev` serve `apple-app-site-association` and `assetlinks.json`, so
   links on it, and the mobile guide's sign-in button, open the app? Recommendation: yes; iOS sign-in needs the
   `webcredentials` entry there anyway. Fix the site root's 404 first, as the consent page links to it. (TL-FND-007,
   TL-NTF-015, TL-SEC-001)
10. **iOS icon variants.** Recommendation: the dark icon keeps the blue gradient; the tinted icon is the "T" alone.
    (TL-FND-008)
11. **Telegram account import on phones.** Recommendation: not in the first releases; imports made on Desktop already
    reach the phones through sync. Revisit later, with its own questions: one Telegram API ID for every app, gifski and
    libimagequant licenses in an App Store build, and a session kept only in memory. (TL-TGM-001, TL-TGM-010)

For the Android port:

46. **Push before Telement's gateway.** Decided: no interim design. Android releases nothing before the last milestone
    ([Milestones](#milestones)), so push stays as Element X has it, its Firebase and UnifiedPush providers untouched,
    until milestone 2 builds Telement's gateway. (TL-NTF-016, TL-FND-010)
47. **Android pusher app ID.** Decided: `dev.hloth.telement.android` for every build type, one ID per platform as
    Element X Android has `im.vector.app.android`. (TL-NTF-016)
48. **Element Classic session import.** Element X Android can sign in by importing Element Classic's session from the
    same phone. Decided: delete it, with its strings. (TL-FND-018, TL-FND-005)
49. **Exporting logs on Android.** Decided: there is none. No View logs entry and nothing in Developer options; Element
    X's log viewing and sharing go with the bug report screen. Only debuggable builds write log files (readable with `adb shell run-as`); release and nightly builds write none. Logcat stays as Element X has it.
    (TL-FND-017, TL-NTF-012)
50. **Sign-in links with a server.** Decided: delete Element X Android's login-params path (`account_provider` and
    `login_hint` into `RootFlowNode.pendingLoginParams` and `LoginFlowNode.Params`), which has no source once Element's
    `mobile.element.io` links are gone. If `telement.hloth.dev` app links ever need it, it is rebuilt then. (TL-SEC-002,
    TL-NTF-015)

### Look and platform

12. **Font.** Telegram uses the system font (SF Pro, Roboto); Desktop uses Inter. Recommendation: the system font on
    phones, which follows Dynamic Type and the system font scale. (TL-FND-027)
13. **Menus.** iOS's native menus put the check at the start and draw their own look; a custom menu can follow
    Desktop's trailing check. Recommendation: native menus on both platforms, accepting the leading check and the
    system's blurred material on iOS; Android's menu takes the trailing check. (TL-FND-035, TL-FND-025)
14. **Emoji artwork on Android.** Recommendation: the system's Noto Color Emoji through EmojiCompat; bundling Twemoji
    makes Android match Desktop but costs app size, and iOS uses Apple's emoji anyway. (TL-FND-055)
15. **Fields and search.** Recommendation: on iOS, grouped rows with labels as Telegram for iOS and Element X draw
    them; on Android, Desktop's field. Both put the search pill at the top of the chat list. (TL-FND-039, TL-FND-040)
16. **Presence dot.** Recommendation: show the online-only dot if the SDK delivers presence; don't poll for it.
    (TL-FND-045)

### Chat list and spaces

17. **Spaces on phones.** Element X has a Spaces tab and a space filter; Telegram shows folders as tabs over the chat
    list, and Telegram for Android has a bottom bar. Recommendation: a strip of space tabs over the chat list with
    "All chats" first and the selected tab in the selection color, keeping Element X's space screens behind it.
    (TL-LST-024, TL-ROM-008)
18. **Filters.** Recommendation: keep the filter chips under the space tabs; Telegram's folder tabs don't fit fixed
    filters. (TL-LST-002)
19. **Rows.** Recommendation: a full-width pressed highlight on phones and the selection plate only for the open chat
    on tablets; keep the 72 and 48 sizes, then compare with Telegram on a device. (TL-LST-004, TL-LST-005)
20. **12 or 24 hours.** Recommendation: the account's `showTwelveHourTimestamps` when set, else the system's choice.
    (TL-LST-010)
21. **Long press and swipes on a chat.** Recommendation: long press opens the room menu on both platforms (on iOS with
    the chat's preview above it), without Android's selection mode, as Telement has no bulk actions. Swiping right
    offers Mark as read or unread and Pin, swiping left offers Mute, as in Telegram for iOS without Archive and Delete.
    (TL-LST-014)
22. **Toasts while the list is hidden.** Recommendation: incoming calls ring through CallKit and Telecom; other toasts
    show only at the top of the chat list. (TL-LST-016)
23. **Compose menu.** Recommendation: move the dial pad and Explore rooms into the compose menu on phones. (TL-LST-018)
24. **Encrypted search notice.** Recommendation: "Encrypted messages are found from the time this device started
    indexing them." (TL-LST-022)

### Composer and timeline

25. **Slash commands.** Recommendation: none on phones, as in Element X. (TL-CMP-006)
26. **Recording gestures.** Recommendation: the platform's touch slop instead of Desktop's 4px, and haptics on start,
    lock and cancel, as in Telegram's apps. (TL-CMP-011)
27. **Sender names.** Above the bubble (Desktop) or inside it (Telegram's mobile apps)? Recommendation: above, as on
    Desktop, until the owner moves it inside on every platform at once. (TL-TML-002)
28. **Bubble width on phones.** Recommendation: compare with Telegram on a 360dp Android phone and a 390pt iPhone and
    use Telegram's phone measure on phones; tablets keep Desktop's rule. (TL-TML-003)
29. **Voice waveform.** Recommendation: fit the bars to the bubble's width on every platform, so the whole recording
    shows; Desktop clips it at 39 bars. (TL-TML-011)
30. **Typing.** Recommendation: on phones, show it in the header's subtitle as Telegram's mobile apps do, instead of
    the timeline row; tablets keep the row. (TL-TML-017)
31. **Selecting part of a message.** Recommendation: a "Select text" item in the message menu that opens the text where
    it can be selected. (TL-TML-019)
32. **Double tap.** Recommendation: double tap sends the first quick reaction. (TL-TML-020)
33. **Reading while the chat is open.** Desktop counts a message as read only after the user touches the mouse or
    keyboard. Recommendation: on phones, an open chat in the foreground counts as read, since it fills the screen.
    (TL-TML-026)
34. **Notification text.** Notifications still use Element's text for stickers and verification requests, while the
    chat list says "😺 Sticker" and "Verification request". Recommendation: use the chat list's wording in
    notifications too, built by one function, starting on Desktop. (TL-NTF-001)
35. **Upload a file shortcut.** Ctrl/Cmd+Shift+U does nothing, in Telement and in Element. Recommendation: fix it
    upstream, as Telement's rule says; ports don't list it until then. (TL-CMP-018)
36. **App badge color on Windows and the browser tab.** The overlay and favicon badges are still Element's red.
    Recommendation: keep red, like the system badges on macOS, iOS and Android, and record it. (TL-NTF-002)

### Media, stickers and GIFs

37. **Tapping a GIF with autoplay off.** Recommendation: the first tap plays it in place, the next opens the viewer.
    (TL-MED-010)
38. **Recording a video message on a phone.** Recommendation: start on the front camera, offer a flip button, and
    allow review of a locked recording, as Telegram's mobile apps do. (TL-MED-013)
39. **A playing video message when the app goes to the background.** Recommendation: pause it. (TL-MED-023)
40. **Stickers in reply quotes.** A quoted sticker follows "Autoplay GIFs" instead of the sticker looping modes.
    Recommendation: apply the sticker modes to quotes too, starting on Desktop. (TL-STK-010)
41. **Emoticon-only room packs.** Room settings › Stickers shows such a pack as "0 stickers", and its "Delete pack"
    deletes the emoticons for every client. Recommendation: leave packs without stickers out of that list, starting on
    Desktop. (TL-STK-021)
42. **Room emoticons in reactions.** Element X iOS offers a room's custom emoticons in its reaction picker; Desktop and
    Android don't. Recommendation: keep it on iOS as an upstream feature and add it nowhere else for now. (TL-STK-021)
43. **Copied packs and Update.** A copy keeps its original's `imported_from`, so re-importing that Telegram set may
    offer to update the copy. Recommendation: drop `imported_from` from copies, starting on Desktop. (TL-DAT-003)

### Rooms

44. **Room header on phones.** Recommendation: the title and avatar open Room info; the bar shows the call button and
    an overflow menu with Search, Threads and People. (TL-ROM-005)
45. **New group order.** Telegram asks for members first. Recommendation: keep Element's order (name, topic, privacy,
    then invites). (TL-ROM-020)
