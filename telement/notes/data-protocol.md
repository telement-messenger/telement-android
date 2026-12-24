### TL-DAT-001 Image pack state events under both names (MSC2545, spec v1.19)

Priority: P0

- matrix-rust-sdk reads image packs under the stable names only: `Room::image_packs()` returns enabled packs, then the
  room's, then those of every joined ancestor space (Telement walks only the canonical chain, 3 levels, TL-STK-003),
  without live updates. Its FFI `ImagePackImage` has only `shortcode`, `url`, `body` and a typed `info`, so the emoji
  list and unknown keys are lost; read packs as raw JSON from `Room::state_events()` (`content_json`) instead.
- Custom state types come down sliding sync only when listed in `required_state`. The room list asks for
  `m.room.image_pack` but not `im.ponies.room_emotes`, and the research found no FFI setting to add a type. Android
  asks the homeserver itself for packs that only Cinny, FluffyChat or Nheko edited (TL-STK-003). Write both copies with
  `send_state_event_raw`.
- Keep unknown keys: decode packs into a JSON tree (`kotlinx.serialization.json.JsonObject`, Swift `[String: Any]` or
  an `AnyCodable` wrapper), never into fixed `Codable` or data classes, which drop what they don't name.
- Measure the 60,000 bytes on the body actually sent: Apple's `JSONSerialization` escapes `/` as `\/`, which makes
  `mxc://` URLs longer than Desktop's JSON.
- Element X iOS lists a room's sticker and emoji packs (PR #6567, 26.12.0) and sends stickers from them (PR #6565,
  26.12.1); neither Element X app creates or edits packs, and Element X Android only renders `m.sticker`.

### TL-DAT-002 Enabled packs account data with MSC4377 order

Priority: P0

- matrix-rust-sdk has `Account::set_image_pack_enabled_globally()` and `ImagePack::is_enabled_globally`. Whether they
  write `im.ponies.emote_rooms` too or keep `com.enovale.msc4377.order` is unconfirmed, so write the list yourself with
  `set_account_data` (raw JSON) and the merge above.
- `observe_account_data_event` covers only a fixed set of types, so these can't be watched live through the FFI; read
  them again after each sync.
- Run enable, disable and reorder one at a time per account (the TL-DAT-011 queue works), so a second change starts
  from the first one's synced result.
- Element X iOS's pack list (PR #6567) says: "Empty packs and packs disabled elsewhere aren't included until the SDK
  exposes the full list".

### TL-DAT-003 Pack provenance fields

Priority: P1 (keeping the fields when rewriting a pack is part of TL-DAT-001's P0)

Generate the import ID from 16 bytes of `SecureRandom` (Android) or `SecRandomCopyBytes` (iOS) and
encode it as base64url without padding, 22 characters: `Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP` on
Android; on iOS, `base64EncodedString()` with `+` turned into `-`, `/` into `_` and the trailing `=` removed, as
Foundation has no base64url option. Telegram's own apps know a set by its short name, as `t.me/addstickers/<name>`
shows.

### TL-DAT-004 Shared pack snapshots in the media repository

Priority: P1

- Upload with the SDK's media upload and download through its authenticated media API (both apps already do this for
  attachments). Cap the read at 128 KiB while streaming (OkHttp `source().read` in a loop on Android,
  `URLSession.bytes(for:)` on iOS) rather than loading the body first.
- Keep the once-per-session cache keyed by `mxc://` URL in memory only.

### TL-DAT-005 Sticker pack links

Priority: P1

- Both apps already route `matrix.to` permalinks; add the parameter check before the room route. Android: the
  `https://matrix.to` intent filter in the manifest; iOS: wherever the app turns `matrix.to` URLs into routes.
- Share the link through the system share sheet (`Intent.ACTION_SEND`, `UIActivityViewController`), as Telegram's
  phone apps share a set's link.

### TL-DAT-006 Sticker emoji stored in image info

Priority: P0

- matrix-rust-sdk's FFI `ImagePackImage` has no field for this list; read it from raw state JSON (TL-DAT-001).
- Find emoji with Unicode data rather than a hand-made regex, grouping by grapheme cluster. Android reads them with
  emoji4j (`StickerEmoji` in `:telement:libraries:wire`), which Element X already ships: a match of type `EMOJI` has the
  fully qualified form in its coordinates, and one of type `PICTOGRAPHIC` is an emoji only if it is one with U+FE0F.
  On iOS: `Unicode.Scalar.Properties.isEmoji` and `isEmojiPresentation`.
- Telegram for iOS and Android suggest stickers above the keyboard when a single emoji is typed (TL-CMP-014), from the
  same per-sticker emoji.

### TL-DAT-007 Sticker message content (m.sticker)

Priority: P0

- matrix-rust-sdk's `Timeline::send_sticker(body, url, info)` (send queue, local echo, current thread) takes no extra
  content, so it can't carry the MSC4459 reference, `m.mentions` for a reply, or the snapshot. Its `info` is typed, so
  it likely drops `dev.hloth.telement.emoji` and the unstable animated flag too (not checked). A port needs an SDK
  change (extra content on `send_sticker`, as `send_with_extra_content` gives messages) or `Room::send_raw`, which
  skips the send queue's retries and the local echo.
- Element X iOS sends stickers from "the room's sticker packs" through a Sticker option in the attachment menu (PR
  #6565, 26.12.1); which SDK call it uses wasn't checked. Element X Android renders `m.sticker` only.
- On touch screens Telegram sends a sticker with one tap and previews it on long press (TL-STK-002 covers the picker).

### TL-DAT-008 Animated flags (MSC4230)

Priority: P0

Ruma stabilized `is_animated` (spec v1.18) and serializes only the stable key; add the unstable one
through `UploadParameters.extra_content_json` or the send's extra content, which merge objects recursively (SDK PRs
#6812, #7136). `Client::get_media_thumbnail(animated)` (#7503) can ask servers for animated thumbnails.

### TL-DAT-009 Round video message format (MSC4546)

Priority: P0

- Ruma's `VideoMessageEventContent.circle` serializes as `org.interferolog.circle`, and matrix-sdk-ffi enables
  `unstable-msc4546` by default (#7402, released in 0.21.0). Ruma reads only the unstable key, so read `m.circle`
  from the raw JSON (`latest_json()` or `debug_info.original_json`) too.
- Record square H.264 MP4 natively: CameraX with `MediaCodec` and `MediaMuxer` on Android, `AVCaptureSession` with
  `AVAssetWriter` on iOS. Both write a non-fragmented MP4, so nothing like `flattenMp4` is needed; keep AAC audio,
  which both platforms encode. Never WebM, which Apple's players can't play.
- Element X has no recording or circle rendering (a code search for `org.interferolog.circle` found nothing).
- Telegram's phone apps switch between voice and video with a tap on the record button (TL-CMP-010); the format is
  the same.

### TL-DAT-010 Voice messages keep Element's format

Priority: P0

Element X records and plays voice messages on both platforms (Android's `voicemessages` modules and
`VoiceMessageConfig.kt`, iOS's `VoiceMessage` services). On Android the Rust SDK writes `info`, the audio part with a
waveform from 0 to 1024 and MSC3245's mark. It takes the `body` from the file's name, so the media sender renames the
recording, and MSC1767's text goes along as extra content (`VoiceMessageFormat`). Telegram's phone apps record on a held
microphone button, as Telement does.

### TL-DAT-011 Account data list writes

Priority: P0

- matrix-rust-sdk's `Client::account_data(type)` and `set_account_data(type, json)` work for any type, but the first
  reads only what the last sync brought. Android's `GlobalAccountData.update` therefore starts from the homeserver's
  copy (`MatrixClient.fetchAccountData`), so two quick changes don't undo each other. If a port can't fetch it, it keeps
  the content just written as the base for the next change of the same type, or waits for the echo.
- Only a 404 with `M_NOT_FOUND` means that there is no such account data. After any other error nothing is written: a
  proxy, or a Synapse worker without that path (`M_UNRECOGNIZED`), would otherwise replace a whole list with one entry.
- Writes are queued per type with a coroutine `Mutex` (Android) or an `actor` (iOS).
- Custom types can't be observed live through the FFI (`observe_account_data_event` has a fixed list); re-read after
  each sync.

### TL-DAT-012 Settings added, changed and removed

Priority: P1

- Keep device settings in Jetpack DataStore (Android) or `UserDefaults` (iOS) under the same names; write account
  settings into `im.vector.web.settings` (TL-DAT-013) so they roam with Desktop. Whether Element X reads this event
  wasn't checked.
- Reduced motion: `ValueAnimator.areAnimatorsEnabled()` (false when the user removes animations; API 26 and up, so
  on API 24 and 25 read `Settings.Global.ANIMATOR_DURATION_SCALE` and treat 0 as reduced) on Android,
  `UIAccessibility.isReduceMotionEnabled` on iOS.
- `Media.compress` matches Telegram's phone apps, which compress photos unless sent as files.

### TL-DAT-013 im.vector.web.settings is shared with Element Web

Priority: P0 (a careless write wipes the user's Element Web and Desktop settings)

A port that writes this event changes Element Web and Telement Desktop too, so it must read the
newest content right before writing and keep unknown keys (decode into a JSON object, as in TL-DAT-001). Write only
keys the user changed; never write the whole set of defaults.

On Android, `WebSettings.set` changes one key through `GlobalAccountData.update` (TL-DAT-011). Declare a `WebSetting`
where it is read. Its default isn't written, and a value of another JSON type counts as none and stays.

### TL-DAT-014 Config keys added, changed and removed

Priority: P1

- Put these in the fork's build config: `BuildTimeConfig.kt` and `appconfig/` on Android, `app.yml` and
  `AppSettings.swift` on iOS (the fork surfaces in research.md). Keep keys out of git with Gradle properties or an
  ignored xcconfig, filled from CI secrets.
- One GIPHY key per platform, so Android, iOS and Desktop each have their own rate limit. Telegram's `api_id` and
  `api_hash` belong to an app registered at my.telegram.org; Telegram-iOS's README asks third-party apps to use their
  own.
- Element X Android's `BuildTimeConfig.kt` has fields for MapTiler, PostHog and Sentry keys and the bug report URL,
  but only enterprise builds read them. The open source build Telement uses takes its PostHog projects from code; the
  Sentry DSNs, the MapTiler keys and Element Call's PostHog, Sentry and rageshake settings from environment variables
  or `local.properties`; and the bug report URL, its app name and the policy URL `https://element.io/cookie-policy`
  from `appconfig/build.gradle.kts` (research §1.3). Element X iOS takes its MapTiler key from `Secrets.pkl`. A
  Telement port deletes PostHog, Sentry and the bug report upload (TL-DAT-019) rather than blanking keys, and uses its
  own map key, which on Android is the only way to show maps (TL-FND-009).
- Nothing takes the place of `feedback`: a port's build config has no issue tracker URL (TL-DAT-019).

### TL-DAT-015 Send-time performance events removed

Priority: P1 (nothing to build; must never ship)

Element X Android sends neither: `io.element.performance_metric` and `io.element.performance_metrics`
appear neither in its sources nor in sdk-android 26.12.17. Its client-side Sentry performance transactions
(`AnalyticsLongRunningTransaction` and `AnalyticsTransactions`: cold start, catch-up, open room, notification to
message, "Send a message" and others) go with Sentry (TL-FND-016), under TL-FND-002's rule on metrics. Check Element X
iOS's send path for timing metadata before release.

### TL-DAT-016 Telement wire keys index

Priority: P0

- The names are in `WireKeys` (`:telement:libraries:wire`); each arrives with its first reader.
- Port the JSON fixtures of the Desktop unit tests named in TL-DAT-001 to TL-DAT-011 as golden tests on both
  platforms, so all three clients read and write the same bytes.

### TL-DAT-017 Upstream data Telement relies on

Priority: P0

- Recent emoji mismatch: matrix-rust-sdk's `add_recent_emoji` and `get_recent_emojis` use `io.element.recent_emoji`.
  A port must read `m.recent_emoji` (merging the legacy event) and write `m.recent_emoji`, through raw account data,
  or its quick reactions and Desktop's drift apart. On Android `RecentEmojiStore` (`libraries/emoji/impl`) does it, as
  it needs the picker's forms of the emoji.
- matrix-rust-sdk has `set_is_favourite`, `set_is_low_priority`, `set_unread_flag`, `mark_as_read`, and composer draft
  storage (`save_composer_draft`); check that pinning writes no `order` and clears low priority, as Desktop does.
- Element X's support for MSC4278 media preview settings wasn't checked for this spec.
- Telegram's phone apps react with a double tap (one fixed reaction) and offer the reaction row on long press; the
  history behind Telement's row is the same either way.

### TL-DAT-018 External services and network endpoints

Priority: P1

- Services a port adds that Desktop doesn't need:
    - A push gateway. A fork with its own app ID needs its own gateway holding its own FCM (Android) and APNs (iOS)
      credentials and pusher app IDs, such as element-hq/sygnal (AGPL-3.0). On Android, UnifiedPush goes through the
      same gateway (TL-NTF-016). It is `telement-push` at `telement.hloth.dev`, which logs only counts.
    - Map tiles: Element X shows maps only with a MapTiler key from its build. Element X Android doesn't read the
      homeserver's `m.tile_server`; without a key it hides location sharing, so Android needs Telement's own key
      (TL-FND-009, TL-FND-011). Not checked on iOS.
- Element X Android contacts more of Element's services, which a port removes or replaces (TL-DAT-019):
    - Element's Firebase project `vector-alpha` (sender ID `912726360885`), now removed: a build has Firebase push only
      with Telement's own project (BUILDING.md). Its gateway `https://matrix.org/_matrix/push/v1/notify` is replaced by
      Telement's (TL-NTF-016);
    - Firebase App Distribution, to which nightly builds are uploaded (`app/build.gradle.kts`), and Diawi
      (`i.diawi.com`), to which upstream's GitHub workflows upload pull request builds through `tools/diawi/`; delete
      both, and those workflows;
    - PostHog (`posthog.element.io`, `posthog.element.dev`), rageshake upload (`rageshakes.element.io`) and Sentry,
      with the build's R8 mapping upload to `https://sentry.tools.element.io` (TL-FND-015 to TL-FND-017);
    - the Element Pro probe of `<server>/.well-known/element/element.json`, from the server picker and from sign-in QR
      codes that name a server (TL-FND-018).
- Updates come from the app stores; only a sideloaded APK channel would reuse the Forgejo API and its minisign check.
- Element X has no widgets, so Scalar and Jitsi never come up; it embeds Element Call (Android loads it from its app
  assets).
- On both platforms, give the GIPHY client its own HTTP client with no cookie storage (OkHttp's default `CookieJar`
  stores none; `URLSessionConfiguration.ephemeral` with `httpCookieStorage = nil` on iOS) and no `Referer`.

### TL-DAT-019 Analytics, crash and bug-report data flows removed

Priority: P0 (nothing to build; an Element X fork ships all of this by default)

- Element X Android's open source build takes its PostHog, Sentry and rageshake endpoints from outside
  `BuildTimeConfig.kt` (TL-DAT-014, research §1.3), so blanking that file's keys changes nothing; TL-FND-015 to
  TL-FND-017 list its pieces. Element X iOS's fork guide doesn't cover its analytics or Sentry, so find them, and any
  bug reporting, in its sources. Remove the SDK dependencies, the analytics opt-in screen and its settings, any
  shake-to-report or "Report a problem" upload, and crash upload; don't just blank the keys.
- Element X Android neither reads nor writes `im.vector.analytics`. Check whether Element X iOS writes it or another
  analytics account data event, and remove that too.
- Element Call on Android: the call widget gets the capabilities `getElementCallRequiredPermissions` returns, which
  `JoinedRustRoom`'s `WidgetCapabilitiesProvider` grants as they are, without asking the user. Refuse
  `org.matrix.rageshake_request` by removing both of its capabilities from that result. Pass no `posthogUserId`,
  `posthogApiHost`, `posthogApiKey`, `sentryDsn`, `sentryEnvironment` or `rageshakeSubmitUrl` (the last isn't tied to
  the analytics opt-in).
- Keep logs on the device. Android has no way to export them in the app (TL-FND-017).
- Drop links to Element's issue tracker or support from error screens too; an error that can't be explained names the
  server's error code and links nowhere, as Desktop's room preview does.
