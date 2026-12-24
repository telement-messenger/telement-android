### TL-STK-001 Integration-manager sticker picker removed

Priority: P2 (nothing to build).

Element X has no widgets and no integration-manager sticker picker, so there is nothing to remove. A
port must not add one. If a port ever supports room widgets, keep `SendSticker` for them only.

### TL-STK-002 Stickers tab in the drawer

Priority: P1

- Telegram's phone apps open emoji, stickers and GIFs in one panel from the smiley next to the field, in place of the
  keyboard. On iOS the Stickers button turns into an Emoji button while typing; Android names the sticker sections
  "Recently Used" and "Favorites". Telegram for macOS switches the panel's tabs by swiping sideways.
- Android: a `LazyVerticalGrid(GridCells.Fixed(5))` with section headers and a `LazyRow` strip. iOS: a five-column
  `LazyVGrid` and a horizontal `ScrollView` strip. Use a long press for the sticker menu (Telegram's phone apps show the
  sticker large on a long press, with its actions; unchecked).
- Without hover, "plays while hovered" becomes "plays while pressed or shown large"; Enter and the arrow keys apply only
  with a hardware keyboard.
- Element X iOS sends stickers from "the room's sticker packs" through a Sticker option in the attachment menu (PR
  #6565, 26.12.1) and lists the room's packs (#6567, 26.12.0), leaving out empty packs and packs disabled elsewhere.
  Element X Android has no picker (issue #4162 is open). research.md found no pack creation in either app and didn't
  check favorites, recent stickers or sticker search.
- matrix-rust-sdk's `Timeline::send_sticker` takes no extra content, so it can't carry the MSC4459 pack reference
  (TL-DAT-007) without an SDK change.

### TL-STK-003 Reading image packs: sources and order

Priority: P0

- matrix-rust-sdk's `Room::image_packs()` (PR #7497) returns enabled packs, then the room's, then its spaces', but:
    - reads only the stable names, never `im.ponies.*`;
    - walks every joined ancestor space rather than the canonical chain, with no 3-level limit;
    - has no live updates;
    - its FFI `ImagePackImage` has only `shortcode`, `url`, `body` and a typed `info`, which, by research.md's reading
      of the struct, drops Telement's `dev.hloth.telement.emoji` list.
- Raw state through `Room::state_events()` (`content_json`) works only for types in sliding sync's `required_state`: the
  room list asks for `m.room.image_pack` but not `im.ponies.room_emotes`, and no FFI setting adds types. Android reads
  the unstable copies with a small sliding sync request of its own (`HomeserverRoomState`): on a connection ID of its
  own, without lists or extensions, for those events in the rooms needed. `GET /state/<type>/<key>` gives no time and
  can't list keys, and all of a room's state has every member.
- Android has ports of `parseImagePack.ts` and `enabledPacks.ts` in `:telement:libraries:wire` (`ImagePackContent`,
  `EnabledPacks`), and of `ImagePackStore.ts` in `:telement:libraries:stickers`. `BaseRoom.rawStateEvents` gives the
  packs' raw state. Each reader opens the rooms it needs and closes them when nobody listens any more, so collect only
  while packs show. Room IDs in the account data and state keys can be anything, and `RoomId` crashes debug builds on
  invalid ones: check them with `MatrixPatterns.isRoomId`.
- Element X iOS lists the room's packs (#6567) but leaves out empty packs and packs disabled elsewhere "until the SDK
  exposes the full list". FluffyChat's matrix-dart-sdk reads `im.ponies.room_emotes` but not `m.image_pack.rooms`, by a
  code search research.md calls incomplete.

### TL-STK-004 Private sticker pack room

Priority: P0

- matrix-rust-sdk's FFI `CreateRoomParameters` can't set a room type or custom creation content (only `is_space`), so a
  port needs an SDK change, or a raw `/createRoom` request, to create this room. `set_is_low_priority` covers the tag.
- Of the room type, joined rooms' `RoomInfo` exposes only `is_space` (`RoomPreview` and space children do give
  `RoomType::Custom`), so finding the user's pack rooms also needs an SDK change. Whether `RoomInfo` gives the creator,
  which Telement also checks, is unchecked. The room list has no room-type filter for hiding them (TL-LST-023).
- A port must find and reuse the desktop's room: create one only after the first full sync shows none, as a second room
  splits the user's packs across rooms until both are read.

### TL-STK-005 Adding and removing sticker packs

Priority: P0

- research.md found no pack creation or editing in either Element X app; it didn't check adding, enabling or removing
  packs.
- matrix-rust-sdk's `Account::set_image_pack_enabled_globally()` (#7553) may not write `im.ponies.emote_rooms` or keep
  MSC4377's order (unconfirmed). Write both lists with Telement's read-modify-write (TL-DAT-002), and the copy with
  `send_state_event_raw` under both names.
- Use a native alert with a destructive button for the deletion question, and the platform's snackbar or toast for the
  results.

### TL-STK-006 Legacy personal pack migration

Priority: P2

matrix-rust-sdk reads no `im.ponies.*` data; read the account data with `Client::account_data`. A port
must honor `Stickers.legacyPackMoved` so it never offers a pack the user already moved on desktop.

### TL-STK-007 Recent and favorite stickers

Priority: P0

- matrix-rust-sdk's `Client::account_data(type)` and `set_account_data(type, json)` read and write any type, but
  `observe_account_data_event` covers only a fixed list of types, so a port can't watch these live through the FFI
  without an SDK change; until then, read them again after each sync.
- Telegram's phone apps have the same two sections ("Recently Used" and "Favorites" on Android); Telegram keeps 5
  favorites without Premium and 10 with it (`stickers_faved_limit_default` and `_premium` in its client configuration).

### TL-STK-008 Sticker pack preview sheet

Priority: P1

- Use a bottom sheet: Material 3 `ModalBottomSheet` on Android, `.sheet` with `presentationDetents` on iOS, the grid
  scrolling and the main action pinned at the bottom. Keep × at the start and "…" at the end.
- Telegram for iOS redesigned its sticker and emoji pack preview panels on 2026-02-09; compare against it rather than
  the macOS sheet for touch spacing.
- research.md doesn't say whether Element X has a pack preview.

### TL-STK-009 Stickers in the timeline

Priority: P1

- Element X Android renders `m.sticker`, and SchildiChat Next draws stickers bigger. Whether Element X iOS opens a
  sticker's pack on a tap is unchecked.
- Telegram's phone apps show stickers without a bubble and open the pack's sheet on a tap; the message menu comes on a
  long press. Use 208dp/pt for the box unless that looks too large on a narrow phone (not measured against Telegram's
  phone apps).
- A port must accept `video/*` stickers (TL-STK-013); a client that treats every sticker as an image shows Telement's
  video stickers broken.

### TL-STK-010 Animated sticker looping

Priority: P2

- Reduced motion: Android's "Remove animations" (`Settings.Global.ANIMATOR_DURATION_SCALE` is 0), iOS's
  `UIAccessibility.isReduceMotionEnabled` with its change notification.
- No hover on touch screens: in the hover mode, play a sticker while it is pressed or shown large.
- Telegram's phone apps put this choice under their power saving settings (unchecked).

### TL-STK-011 Sticker pack editor

Priority: P1 (the write rules it follows, TL-DAT-001 and TL-DAT-006, are P0)

- A full-screen editor fits phones better than a dialog: Android a `Scaffold` with a top app bar holding Done; iOS a
  `NavigationStack` in a sheet with Cancel and Done. Pick files with the system photo picker (`PickVisualMedia`,
  `PHPickerViewController`) plus the document picker for WebM and TGS.
- Reorder by long-press drag. Open each sticker's emoji in a bottom sheet with the emoji keyboard or picker in place of
  the popover.
- Element X has no pack creation or editing.

### TL-STK-012 Sticker files: formats, scaling and upload

Priority: P1

- Android: decode with `ImageDecoder`, where an animated file decodes to an `AnimatedImageDrawable` (which gives no
  frame count; whether a single-frame GIF counts as animated there is unchecked), and encode with
  `Bitmap.compress(WEBP_LOSSY, 90)` (API 30+, `WEBP` before).
- iOS: decode with ImageIO (`CGImageSourceGetCount` counts frames). ImageIO isn't known to encode WebP (check
  `CGImageDestinationCopyTypeIdentifiers` on the target iOS), so send PNG as Safari does, or bundle libwebp to match
  Desktop's WebP.
- Upload with the SDK's unencrypted media upload, without a file name.

### TL-STK-013 Video (WebM) stickers

Priority: P0 (showing them; adding WebM files in the editor is P1)

- Showing these stickers is the interop part: a port that treats `m.sticker` as an image shows them broken.
- iOS: AVFoundation doesn't play WebM, so a port needs its own VP9 decoder (libvpx or FFmpeg), as Telegram for iOS has.
- Android: `:telement:libraries:webmsticker` reads the WebM file itself for its alpha, a second VP9 stream in
  `BlockAdditional`. MediaCodec decodes the alpha once, when the sticker loads, and it stays compressed in memory, so a
  playing sticker needs one codec instead of two. Unchecked on devices.
- If two stickers can't hold 24 pictures a second on a cheap phone, or a phone's decoder changes the pictures, replace
  `MediaCodecVp9Decoder` with libvpx in an isolated process. The rest stays.
- Element X Android's image loader has no decoder for a `video/webm` sticker. Whether Element X iOS plays one is
  unchecked.

### TL-STK-014 Animated TGS stickers converted to video

Priority: P2

- Render with rlottie (what Telegram's apps use) or lottie-android / lottie-ios, keeping the same input checks.
- Encode VP9 with libvpx on both platforms: VideoToolbox has no VP9 encoder, and Android's VP9 encoders take no alpha
  plane. Port the WebM writer (about 250 lines) or share one implementation.
- A shared Rust crate (libvpx plus a Lottie renderer) could serve Desktop's Rust media helper and both phones with
  byte-for-byte the same limits.
- No Matrix client renders TGS (TELEMENT.md), and research.md found nothing on it in Element X. TGS only arrives through
  imports and picked files, so a port can ship without it at first and refuse TGS files with "This animation can't be
  converted".

### TL-STK-015 A room's own sticker packs

Priority: P1

- Add a Stickers screen to the room details of group rooms, and a "Change sticker packs" row where the port sets room
  permissions, setting both event names in one power levels change.
- matrix-rust-sdk's sliding sync asks for `m.room.image_pack` but not `im.ponies.room_emotes`, so packs that Cinny,
  FluffyChat or Nheko put in a room need a request of the port's own until the SDK asks for both (TL-STK-003).
- Element X iOS already lists and sends from the room's packs (#6567, #6565).

### TL-STK-016 Sharing sticker packs

Priority: P1

- Creating the shared room needs the same SDK change as TL-STK-004 (room type and creation content).
- Upload the snapshot with the SDK's unencrypted media upload and fetch it through authenticated media on the user's
  homeserver, with the same 128 KiB cap and checks.
- Recognize matrix.to links with the snapshot parameter before treating them as room links, wherever the port opens
  matrix.to links (how Element X routes them isn't in research.md). Offer the platform share sheet
  (`Intent.ACTION_SEND`, `UIActivityViewController`) beside Copy link.
- Telegram shares a sticker set as a `t.me/addstickers/<name>` link; Telement's link is a matrix.to room link.

### TL-STK-017 GIF search via GIPHY

Priority: P1

- Call the plain API with OkHttp or URLSession (no cookie store, no `Referer`), not GIPHY's SDKs, which bring their own
  UI and analytics. CORS doesn't apply in an app, but keep requests free of anything naming the user.
- `docs/config.md` says GIPHY asks for a separate key on each platform: Android and iOS each need their own key, added
  at build time (on Android from an environment variable or `local.properties`, TL-FND-011; on iOS `Secrets.pkl` /
  `AppSettings.swift`) and kept out of git. Each key
  has its own 100-calls-an-hour beta quota.
- Neither Element X app has GIF search (Android issue #4125 is open). Telegram's phone apps search Telegram's own GIF
  catalog.

### TL-STK-018 GIFs tab

Priority: P1

- A `LazyVerticalGrid(GridCells.Fixed(3))` / `LazyVGrid` with 100dp/pt rows and 2dp/pt gaps. The `images.*` objects
  GIPHY returns also hold `mp4` URLs, which play more cheaply on phones (ExoPlayer, AVPlayer) than GIFs in the grid.
- Animated WebP decodes natively on Android 9+ (`ImageDecoder`) and iOS 14+ (ImageIO).
- A long press on one of the user's GIFs opens "Remove from GIFs". Telegram's phone apps open a caption field on a long
  press; Telement sends GIFs without captions.

### TL-STK-019 Sending a GIF

Priority: P1 (the message content must match the example's keys and values, thumbnail rule included)

- Send through Element X's send queue (`Timeline` image or attachment sending), which encrypts and shows a local echo
  with progress in place of Element Web's upload bar; show a "Preparing GIF…" state while the GIF downloads, with a way
  to cancel.
- Add the unstable animated flag through `UploadParameters.extra_content_json`, as
  `{"info": {"org.matrix.msc4230.is_animated": true}}` (objects merge recursively since matrix-rust-sdk #7136). Ruma has
  the stable `is_animated` (Matrix 1.18), but whether the SDK's upload sets it is unchecked, so put both flags in the
  extra content.
- Make the thumbnail PNG and keep the body "GIF" with no `filename`. gifski compression is optional on phones
  (TL-MED-012).
- Telegram sends GIFs as silent MP4 animations; Telement sends `image/gif` so every Matrix client shows them.

### TL-STK-020 Saved GIFs (the user's GIFs)

Priority: P0

- matrix-rust-sdk reads and writes custom account data but can't observe it live through the FFI (TL-STK-007); read it
  again after each sync.
- Saving from an encrypted chat: download the decrypted file through the SDK's media API, then upload it unencrypted.
- Telegram's phone apps keep saved GIFs too; how they are saved there (a GIF's menu) is unchecked.

### TL-STK-021 Custom emoji (emoticon packs)

Priority: P1 (showing inline emoticons; sending them isn't in Telement)

- Element X iOS renders inline emoticons (PR #6503, 26.11.2) and offers the room's custom emoticons in the reaction
  picker (#6561, 26.12.0); research.md found neither in Element X Android (issue #4162 is open, and SchildiChat Next
  lists inline custom emotes among its own additions).
- Telement keeps upstream features unless they conflict with its own, so an iOS port on Element X would keep custom
  emoticons in the reaction picker while Desktop and Android have none. Open question: keep it on iOS, add it to Android
  and Desktop, or drop it.
- Rendering other clients' inline emoticons is the part to match: without it their messages show `:blob:` text.
- Telegram's custom emoji are a Premium feature, inline in text and as reactions.
