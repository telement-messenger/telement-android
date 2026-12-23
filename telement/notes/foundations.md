### TL-FND-001 Product goal and parity rule

Priority: P1

- Element X (Android: Jetpack Compose; iOS: SwiftUI; both on matrix-rust-sdk) is the natural base. It lacks some of
  Element Web's features (widgets, slash commands, multi-account; threads are off by default in Labs). Open decision:
  whether "keeps every Element feature" means Element X's feature set or Element Web's on mobile.
- Telegram for Android and iOS are the UX references on touch. Where they differ from Telegram for macOS (for example,
  double-click replies on macOS but double tap reacts on mobile, and swipe left replies), the entry says so.

### TL-FND-002 Fork principles: delete what Telement replaces, hardcode Telement's choices

Priority: P1

- Apply the same rules to an Element X fork: delete replaced features instead of flagging them off, and add no toggles
  for the choices above.
- Keep Telement code in its own modules and folders (for example a `telement` Gradle module group on Android and a
  `Telement` source folder on iOS) so upstream merges stay cheap. Tchap X and SchildiChat Next are long-lived Element X
  forks that keep merging upstream (research §1.3).
- Recommended marking of upstream edits: one `Telement:` comment in each upstream file the fork modifies, at the
  changed or added code; upstream files deleted whole are listed in the fork's notes file (its TELEMENT.md) instead.
  Desktop has no marker rule and marks no deletions.
- Element X ships feature flags and Labs (`FeatureFlags.kt`, `AppSettings.swift`); turn on what Telement needs in code
  rather than leaving it to a Labs switch.
- Android: three of Element X's checks assume Element's code, so extend them to Telement's modules. Konsist's license
  test (`tests/konsist/…/KonsistLicenseTest.kt`) requires Element's header, which Telement's own files don't carry
  (TL-FND-013); Kover's exclusions (`plugins/src/main/kotlin/extension/KoverExtension.kt`) and the screenshot tests'
  preview scan (`tests/uitests/src/test/kotlin/base/ComposablePreviewProvider.kt`, through `PreviewScanner`) list
  `io.element.android` packages.

### TL-FND-003 Design rules carried over from the Matrogram review

Priority: P1

- On touch, the paths to reply, react and edit are the long-press menu and swipe to reply; keep both, and also expose
  reply, react and edit as accessibility custom actions on each message (`UIAccessibilityCustomAction` or SwiftUI
  `accessibilityAction(named:)`; Compose `semantics { customActions = … }`) so VoiceOver and TalkBack users reach them.
- The shortcode tooltip maps to a long-press preview in the emoji picker, which Telegram's mobile pickers don't have.

### TL-FND-004 App identity: app ID, product name and URL scheme

Priority: P0 (a scheme that doesn't match `client_uri` breaks OAuth login)

- The Android `applicationId` and the iOS bundle ID are `dev.hloth.telement`, as on Desktop
  ([open question 4](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/porting-guide.md#open-questions)), with iOS extensions taking suffixes of it (for example the
  notification service extension). Never use Element's IDs, such as `io.element.android.x`.
- Android's debug and nightly builds keep Element X's suffixes: `dev.hloth.telement.debug` and
  `dev.hloth.telement.nightly`, each with its own URL scheme (TL-SEC-001).
- Element X's fork surface (research §1.3): on Android `APPLICATION_ID`, `APPLICATION_NAME`, `METADATA_HOST_REVERSED`
  (the base of the URL scheme) and the OAuth client URL path in `plugins/src/main/kotlin/config/BuildTimeConfig.kt`;
  on iOS `APP_DISPLAY_NAME`, `APP_GROUP_IDENTIFIER`, `BASE_BUNDLE_IDENTIFIER` and `DEVELOPMENT_TEAM` in `app.yml`,
  then `xcodegen`.
- Android: delete Element X's links to Element's domains and scheme from the manifest: the `.ElementLinksActivity`
  alias, whose verified App Links cover `app.element.io`, `develop.element.io`, `staging.element.io` and
  `mobile.element.io/element/` (on Android 11 and older, links that fail verification still make the system offer
  Telement for Element's links), and the `element://room` and `element://user` filter (TL-SEC-002).
- Register the same `client_uri` (`https://telement.hloth.dev`) and a redirect URI with the `dev.hloth.telement` scheme.
  Element X's iOS fork guide also wants every host in `OIDCConfiguration` on one domain, which must serve
  `apple-app-site-association` listing the app under `webcredentials`. Universal links and Android App Links need the
  same domain to list `dev.hloth.telement` under `applinks` and in `.well-known/assetlinks.json`. Telement's web build
  ships neither file: Element's copies, which listed only Element's apps, are deleted (TL-FND-007).
- A separate app ID needs its own push gateway and credentials (TL-NTF-016).
- Reuse the macOS prompt texts for `NSCameraUsageDescription` and `NSMicrophoneUsageDescription`.

### TL-FND-005 Brand name and wording

Priority: P1

- Display name Telement (iOS `CFBundleDisplayName`, Android app label). Element X takes in-app names from `appconfig/`
  on Android and `APP_DISPLAY_NAME` on iOS; also search its strings for a hardcoded "Element X".
- Element X Android's strings that name Element's apps, with Telement's English (overrides, TL-FND-019):
    - `screen_onboarding_welcome_title` "Be in your element": "Welcome to Telement", as on Desktop (TL-SEC-003);
    - `screen_room_timeline_legacy_call` "Unsupported call. Ask if the caller can use the new Element X app.":
      recommended "Unsupported call. Ask if the caller can use Element Call.";
    - `screen_notification_settings_sound_element_default` and `screen_notification_settings_sound_element_fade`
      ("Element Default", "Element Fade"): recommended "Telement default" and "Telement fade";
    - the "Element Pro required" error (`screen_change_server_error_element_pro_required_*`) and the
      `screen_missing_key_backup_*` strings that name Element Classic are deleted with the Element Pro check and the
      Element Classic session import (TL-FND-018).
- The session name at password login: recommended "Telement Android". Element X Android hardcodes "Element X Android"
  as `initialDeviceName` (`libraries/matrix/impl/…/auth/RustMatrixAuthenticationService.kt`).
- Telegram-iOS's README asks third-party apps not to use the Telegram name or the paper-plane logo; Telement uses
  neither.

### TL-FND-006 Links: Telement site, repository and Element help

Priority: P2

- Use the same URLs. Put the source code link in the app's About screen; it also serves the AGPL's source offer
  (TL-FND-013).
- Repoint Element X's own links (help, terms, privacy, bug report) the same way: help to Element's help pages, no
  Element terms or privacy links (TL-FND-009), no bug report URL (TL-FND-017).

### TL-FND-007 Download and mobile prompts point to Telement Desktop and other Matrix clients

Priority: P2

- Port TODO once the apps exist: repoint `mobile_builds`, the mobile guide's `apple-itunes-app` tag, its store badges
  and text, and the strings above to Telement's apps; add the manifest's `related_applications` for them; serve
  `apple-app-site-association` and `assetlinks.json` listing `dev.hloth.telement` (TL-FND-004); and decide whether the
  mobile guide's sign-in button opens Telement through its own universal link or app link.
- The mobile apps themselves never show these prompts.

### TL-FND-008 App icon, logos and Element trademarks

Priority: P1

- Each port is its own repository, so it keeps a copy of `icon.svg` and its own script that renders its icons from it.
  A change to `icon.svg` is copied to every port.
- Android:
    - an adaptive icon with the gradient as background layer and the white "T" as foreground, and a monochrome layer
      (the "T") for themed icons. The 1024 grid fills the 72dp visible area of the 108dp canvas: a vector viewport of
      1536 with the artwork offset by 256, which keeps the "T" inside the 66dp safe zone;
    - the legacy icons Android 7 and 7.1 (API 24 and 25) use, `ic_launcher` and `ic_launcher_round`;
    - a 24dp white "T" silhouette as the notifications' small icon;
    - Element X tints notifications with `NotificationConfig.NOTIFICATION_ACCENT_COLOR`, Element's green `#FF0DBD8B`,
      which colors the small icon on Android 7 to 11; recommended: TL-FND-021's light accent, `#FF2481CC`.
- iOS: a full-square 1024px icon rendered from the same SVG (iOS masks it). Decide the dark and tinted variants (for
  example the gradient kept in dark, the "T" alone when tinted).
- Never ship Element X's icon.

### TL-FND-009 Default client configuration

Priority: P1

- Ship the same defaults in the build config: Element X keeps them in `BuildTimeConfig.kt` and `appconfig/` (Android)
  and `AppSettings.swift` (iOS).
- Element X needs a MapTiler key for maps (iOS `Secrets.pkl`; Android environment variables or `local.properties`,
  TL-FND-011). Telement dropped Element's key. Element X Android doesn't read the homeserver's tile server
  (`m.tile_server`): without a key it draws maps as a blurred placeholder and hides location sharing. So Android shows
  maps only with Telement's own key; recommended: Telement's own key per platform, kept out of git (TL-FND-011). Not
  checked on iOS.
- Element X Android has no counterpart for Desktop's identity server, Scalar, `room_directory`,
  `enable_presence_by_hs_url` or video room keys, so they need no mobile setting.

### TL-FND-010 Services still contacted by design

Priority: P1

- Element X embeds Element Call (Android loads it from app assets) and has no Jitsi; Element Call doesn't interoperate
  with Jitsi calls (research §1.2).
- A port adds one service of its own: a push gateway holding its own FCM and APNs credentials for its app ID
  (TL-NTF-016). Element X's Firebase and APNs pushers post to matrix.org's gateway, which holds Element's credentials.
  In TL-NTF-016's design, UnifiedPush goes through Telement's gateway too: Element X's default UnifiedPush gateway, the
  public `https://matrix.gateway.unifiedpush.org/_matrix/push/v1/notify` (research §1.2), forwards the homeserver's
  notify body as it is.
- Until Telement's gateway runs, only UnifiedPush can deliver, through its public gateway, on a device with a
  distributor app. Firebase push is built only with Telement's own Firebase project (TL-FND-011); its pushers would
  still go to matrix.org's gateway, which doesn't know the pusher `app_id` `dev.hloth.telement.android`.
- GIPHY needs a key per platform (TL-FND-011).

### TL-FND-011 Build-time keys kept out of git

Priority: P1

- Same pattern: Android from environment variables or the git-ignored `local.properties` into `BuildConfig` fields,
  as Element X's open source build reads its own keys (its `readLocalProperty` reads only `local.properties`, not
  `~/.gradle/gradle.properties`); iOS from an xcconfig kept out of git or Element X's `Secrets.pkl`, which generates
  `Secrets.swift`. CI reads them from secrets.
- Android's map key is a build-time key too (TL-FND-009). Element X reads `ELEMENT_ANDROID_MAPTILER_API_KEY`,
  `ELEMENT_ANDROID_MAPTILER_LIGHT_MAP_ID` and `ELEMENT_ANDROID_MAPTILER_DARK_MAP_ID`, else `services.maptiler.apikey`,
  `services.maptiler.lightMapId` and `services.maptiler.darkMapId` in `local.properties`
  (`features/location/api/build.gradle.kts`).
- Telement's Firebase project is six more values (`FirebaseProject.kt` in the build plugins, BUILDING.md). Unless all
  are set, `:libraries:pushproviders:firebase` isn't in the Google Play build.
- Android and iOS each need their own GIPHY key, and the app's own Telegram `api_id` and `api_hash` from
  my.telegram.org (Telegram-iOS's README asks third-party apps to use their own).
- Builds without keys must work, with the GIFs tab and the Telegram import off as on Desktop, and on Android without
  maps or location sharing.
- Optional: a port's build may report each key as Desktop's does, without printing it, for example "Maps are on in
  this build, with the MapTiler key from <source>." or "Maps are off in this build, as it has no MapTiler key."
- Android's milestone 1 has only the map key; the GIPHY key comes with GIF search in milestone 5, and the Telegram
  credentials only if phones get the account import ([open question 11](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/porting-guide.md#open-questions)).

### TL-FND-012 Version numbering and release tags

Priority: P1

- iOS `CFBundleShortVersionString` holds at most three integers, so 1.12.37-1 becomes marketing version 1.12.37 with
  the release number in `CFBundleVersion` (which must also grow with every upload).
- Android `versionName` is the version with its release number, such as "26.12.3-1" on Element X 26.12.3.
  Recommended `versionCode`: ((yy·100 + mm)·100 + patch)·100 + release, so 26.12.3-1 gives 26,120,301, valid while
  patch and release stay below 100 (Element X's patch, its release number in the month, runs from 0 to 99). Element X's
  build multiplies the code by 10 and adds an ABI digit, 0 for the bundle and the universal APK and 1 to 4 for split
  APKs (`app/build.gradle.kts`), giving 261,203,010 to 261,203,014, under Google Play's limit of 2,100,000,000. A
  formula with a 10⁷ term for the first number overflows it: 26.12.3-1 would give 2,612,003,01x.
- Android keeps the release number in Telement's own constant, not in Element X's `plugins/src/main/kotlin/Versions.kt`,
  which Element's release script rewrites; it goes back to 1 with every upstream release merged.
- On an Element X base, "Element's version" is Element X's calendar version (such as 26.12.3), which gives 26.12.3-1,
  not Element Web's. Tags take a platform prefix so they don't collide: `telement-android-v26.12.3-1`,
  `telement-ios-v26.12.3-1`. This is [open question 5](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/porting-guide.md#open-questions)'s recommendation, which ports
  follow until the owner decides it.

### TL-FND-013 License and third-party notices

Priority: P1

- Element X is "AGPL-3.0-or-later OR LicenseRef-Element-Commercial" (Android headers say AGPL-3.0-only OR commercial);
  matrix-rust-sdk and its Swift package are Apache-2.0. A Telement port is distributed under the AGPL.
- A port ships the full license texts and notices of everything it bundles, as Desktop does: names and links alone
  don't meet MIT's or Apache-2.0's notice terms. Its licenses screen shows each text, and the build fails when a
  bundled work has none.
- Android: Element X already has a licenses screen (`features/licenses`), fed by app.cash.licensee, which shows each
  dependency's name, license name and link but no texts. Licensee also skips the `io.element.android` group (Element
  Call, the rich text editor, the emojibase bindings, opusencoder), which is third-party for Telement, so a port lists
  it too. iOS: generate the screen from the dependency tree (for example LicensePlist).
- Works that aren't Gradle or Swift package modules go into the notices by hand. Android ships from milestone 1 the
  Rust crates in `libmatrix_sdk_ffi.so`, the rich text editor's Rust core, Element Call 0.30.2's web bundle and libopus;
  later the wallpaper pattern (TL-TML-031), and fonts or emoji artwork only if it bundles them
  ([open questions 12 and 14](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/porting-guide.md#open-questions)). Android's notices for the Rust crates and Element Call
  are written for its first release ([Milestones](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/porting-guide.md#milestones)).
- A port's own files carry Desktop's holder and SPDX line in the comment form Element X's files use. On Android, in
  Kotlin and in XML:

    ```kotlin
    /*
     * Copyright 2026 Your Name
     *
     * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
     * Please see LICENSE files in the repository root for full details.
     */
    ```

    ```xml
    <!--
      ~ Copyright 2026 Your Name
      ~
      ~ SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
      ~ Please see LICENSE files in the repository root for full details.
      -->
    ```

- `COPYRIGHT` names Telement's author and the holders of the upstream code; on Android those are New Vector Ltd and
  Element Creations Ltd, as Element X Android's headers name them.
- The AGPL source offer: a "Source code" link in About to the port's own repository (Android:
  https://git.hloth.dev/telement/telement-android), recommended under the key `telement|about|source_code`
  (`telement_about_source_code` on Android).
- Check App Store distribution of copyleft code Telement doesn't own before choosing a store channel; F-Droid and direct
  APKs have no such question.

### TL-FND-014 CI on Forgejo

Priority: P2

- Port repositories need the same `.forgejo/workflows/` guard against Element X's GitHub workflows. They also delete
  Element X's `.github/`, which a GitHub mirror would run, and have a test that fails when a merge brings it back.
- Android builds run on Telement's Linux CI machines; iOS builds and signing need macOS, which they don't offer, so iOS
  releases are built on a Mac or on rented macOS runners.
- Decide where store signing keys live; Telement's update signing key is never in CI.

### TL-FND-015 No analytics (PostHog removed)

Priority: P1

- Element X iOS depends on PostHog (`posthog-ios` 3.98.2) and `matrix-analytics-events` 0.39.0 (`project.yml`). Remove
  the packages, every tracking call, the analytics opt-in screen and its settings.
- Element X Android's open source build always includes PostHog and Sentry (`plugins/src/main/kotlin/ModulesConfig.kt`)
  and hardcodes Element's PostHog projects for Element's application IDs (`PosthogEndpointConfigProvider`:
  `posthog.element.io` in release, `posthog.element.dev` otherwise). `BuildTimeConfig.kt`'s PostHog fields are read
  only by enterprise builds, so blanking them changes nothing (research §1.3). Remove:
    - the PostHog provider (`services/analyticsproviders/posthog`) and every tracking call;
    - the second PostHog client in the native MatrixRTC call, `features/callnative/posthog`, which feeds
      element-call-android's call analytics;
    - `UtdTracker.kt` (`libraries/matrix/impl/…/analytics/`), the counterpart of `DecryptionFailureTracker`;
    - the opt-in: its onboarding screen ("Help improve …", `features/analytics`) and Settings › Analytics.
- Element X embeds Element Call too (research §1.2): pass it no analytics, Sentry or rageshake parameters, as Desktop
  doesn't. On Android the widget URL also carries a legacy `analyticsId`, which the SDK derives from `posthogUserId`;
  passing no `posthogUserId` leaves out both.
- Never write `im.vector.analytics`. Element X Android neither reads nor writes it.

### TL-FND-016 No crash reporting (Sentry removed)

Priority: P1

- Element X iOS depends on Sentry (`sentry-apple-binaries` 9.36.1 in `project.yml`). Remove it.
- Element X Android's open source build always includes `services/analyticsproviders/sentry`, with its DSNs from
  `ELEMENT_ANDROID_SENTRY_DSN` and `ELEMENT_SDK_SENTRY_DSN` or `local.properties`, not from `BuildTimeConfig.kt`
  (research §1.3). Remove the module and its use, and the Sentry Gradle plugin's mapping upload
  (`plugins/src/main/kotlin/extension/SentryExtensions.kt`), the counterpart of Desktop's webpack plugin: when a build
  has a Sentry auth token, it uploads the R8 mappings to `https://sentry.tools.element.io` (organization `element`,
  project `element-x-android`).
- The Rust SDK's Sentry client is compiled into `libmatrix_sdk_ffi.so` (sdk-android 26.12.17); removing it needs
  Telement's own SDK build. It stays inert as long as the app passes no `SentryConfig` in its tracing configuration
  (`RustTracingService.kt`).
- Element X Android also sends non-fatal errors to Sentry through `trackError` (composer, voice messages, polls, SDK
  background task failures, duplicate rooms), and its analytics consent toggles the SDK's `enableSentryLogging`. A port
  logs those errors on the device only and drops `enableSentryLogging`.
- Open decision: whether the stores' own crash reports (App Store Connect, Play Console), which reach the developer when
  the user's device shares them, are acceptable under the no crash reporting rule.

### TL-FND-017 No bug reports, rageshake or feedback

Priority: P1

- Remove Element X's bug report screen, any shake-to-report gesture and the bug report upload (on iOS, in its app
  settings).
- Android: the open source build hardcodes the upload URL `https://rageshakes.element.io/api/submit` and the app name
  `element-x-android` in `appconfig/build.gradle.kts`, so blanking `BuildTimeConfig.kt`'s fields changes nothing.
  Delete the upload with every way into it: the bug report screen and shake detection; the "crashed last time" dialog
  (crash detection); the onboarding's "Report a problem", shown after tapping the version seven times; the "Report a
  problem" items in the chat list's menu and in Settings; the rageshake toggles in Developer options; and
  `EnterpriseService.bugReportUrlFlow`. Keep the log files.
- Error and warning text keeps its explanation and the server's error code but drops any "report a bug" request,
  link or button. Element X Android 26.12.3's join and room preview errors have none; check any room upgrade prompt,
  and Element X iOS.
- No log export on Android ([open question 49](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/porting-guide.md#open-questions)): no View logs entry and nothing in
  Developer options. Element X's log viewing and sharing screens go with the bug report screen, and their string
  `screen_bug_report_view_logs` goes with its module. Element X's `TextFileViewer` stays: the media viewer uses it for text attachments. Only debuggable builds write log files (`cache/logs2`, readable with `adb shell run-as`); release and nightly builds write none to disk. Logcat stays as Element X has it.
- Element Call's rageshake capability is refused as TL-DAT-019 says.

### TL-FND-018 Upstream pieces removed (index)

Priority: P1

- Element X counterparts to drop:
    - the Favourites filter chip (Android's filters are Unread, People, Rooms, Favourites and Invites; Telement pins
      favourites to the top instead), together with TL-LST-002 and TL-LST-011, which replace it (milestone 3);
    - on Android, `FeatureFlags.JumpToUnread` (off by default), the counterpart of `TopUnreadMessagesBar`: its button
      that jumps to the read marker goes when TL-TML-025 replaces it (milestone 4);
    - analytics, Sentry and bug reporting (TL-FND-015 to TL-FND-017);
    - Element Pro enforcement: the probe of `<server>/.well-known/element/element.json` while choosing a server or when
      a sign-in QR code (MSC4108) names a server, the "Element Pro required" dialog and its Google Play link to
      `io.element.enterprise`. Desktop has no such check;
    - Element X Android's Element Classic session import, with its strings
      ([open question 48](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/porting-guide.md#open-questions)): the binding to Element Classic's `im.vector.app` importer
      service, the import of its session and secrets, and the steps that send the user to Element Classic to turn on
      key storage ("Open Element Classic");
    - on Android, the links to Element's domains and its `element://` scheme (TL-FND-004).
- On Android, the Element Pro and Element Classic strings (`screen_change_server_error_element_pro_required_*`,
  `screen_missing_key_backup_*`, `screen_onboarding_welcome_back`) live in `localazy.xml`, which the fork never edits, so
  they stay as unused resources; the fork's TELEMENT.md lists them under known gaps.
- Element X has no room list sections, integration manager sticker picker, quick settings popup or custom themes, so
  those need no work.

### TL-FND-019 English text overrides: sentence case and Telement wording

Priority: P1

- Element X's strings have their own keys (Localazy-managed `ui-strings` on Android, `Localizable.strings` on iOS), so
  the web keys don't carry over. Apply the same rules to Element X's English: sentence case, "New message", "Sign out"
  for this device, microphone, speaker and camera, "Time zone", names without quotes, "typing…" without a space, curly
  quotes.
- Keep the overrides apart from upstream's English and add the same test: record upstream's text and fail when it
  changes. Recommended on Android: one `values/` file in the app module, whose resources win over the library modules'
  in the resource merge, plus a `values-en-rUS/` file for the keys upstream also has in a module's `values-en-rUS/`
  folder (eight modules have one), which would otherwise win on US English devices. On iOS: a strings table consulted
  first.
- Telegram for iOS writes many titles in title case, following iOS; Telement keeps sentence case on every platform.

### TL-FND-020 Telement-only strings under telement|… keys

Priority: P1

- Keep the key names so translations can be shared. Android resource names can't hold `|`, so `telement|<group>|<key>`
  becomes `telement_<group>_<key>`: `telement|room_list|verification_request_preview` is
  `telement_room_list_verification_request_preview`. Recommended home on Android: a `:telement:libraries:ui-strings`
  module. iOS `.strings` and String Catalogs can keep the key as it is.
- Strings only the phones need take new keys in the same form, such as `telement|about|source_code` (TL-FND-013).
- Convert placeholders (`%(count)s` → `%1$d` or `%lld`, named arguments → positional), plurals (`<plurals>` on Android,
  String Catalog or `.stringsdict` variants on iOS) and tags (Android `<b>` with `Html.fromHtml` or annotated strings,
  iOS `AttributedString` with Markdown). A script that generates both formats from the `telement` blocks keeps them in
  sync.
- Only the strings a mobile screen uses need porting; desktop-only groups (`console_dev_note`, `incompatible_browser`,
  `mobile_guide`, keyboard names) don't.

### TL-FND-021 Telegram blue accent scale

Priority: P1

- Define the 14 steps per theme as color resources (Android `Color` constants in a Compose theme; iOS asset catalog
  colors with light, dark and high contrast appearances) and point Compound's accent roles at them (TL-FND-022).
- The planned "follow the system accent" maps to Android 12+ dynamic color; iOS gives apps no system accent. Leave it
  out until Desktop has it.
- Telegram's mobile apps ship their own default blues; Telement keeps the macOS values on every platform so the brand
  matches.

### TL-FND-022 Accent roles on Compound tokens and where the accent is used

Priority: P1

- Element X's Compound exposes the same semantic roles (iOS `Color.compound.…`, Android `ElementTheme.colors.…`);
  override the accent and info roles and `borderFocused` per theme rather than recoloring individual screens. Whether
  Element X has a supported hook for brand colors isn't confirmed yet; if not, the override goes in the port's copy of
  Compound's generated tokens.
- Keep Compound's primary buttons (near-black in light themes, near-white in dark). Telegram's mobile apps fill primary
  buttons with the accent; Telement doesn't.
- Use white for checks, radio dots and switch knobs on the accent, overriding Material's and SwiftUI's defaults.

### TL-FND-023 Accent text on gray fills

Priority: P2

- Add an "accent on gray" color to the theme and use it wherever accent text sits on a gray fill: incoming bubbles,
  link previews, code, notices and pressed rows.
- Touch shows pressed fills briefly, but the same pair applies while they show.

### TL-FND-024 Color roles, hover and pressed fills

Priority: P1

- Compound's mobile libraries carry the same primitives; check that the Compound version Element X pins resolves them
  to the values above.
- Touch has no hover: use the pressed fill for the touch-down state (Compose `indication`, SwiftUI `ButtonStyle`
  `isPressed`) instead of Material ripples or iOS's dimming, and the hover fill for pointer hover on iPad and Android
  with a mouse.

### TL-FND-025 Floating surfaces in dark themes

Priority: P2

- Give sheets, menus, popovers and alerts the floating colors explicitly in dark themes (gray-300: `#1d1f24` in dark,
  `#26282d` in dark high contrast), instead of Material 3's tonal elevation or iOS's default materials, which would
  introduce other grays.
- Telegram for iOS draws its context menus on blurred materials; Telement's surfaces are opaque. Opaque surfaces keep
  contrast predictable; blur on iOS is an open choice.

### TL-FND-026 Contrast targets and accepted exceptions

Priority: P1

- Use the same targets and exceptions. Check them with Android's Accessibility Scanner or Espresso accessibility
  checks, and on iOS with Accessibility Inspector or `XCUIApplication.performAccessibilityAudit()` (iOS 17+),
  allowing 4.1:1 for white on the accent.
- At larger Dynamic Type or font scale sizes, text counts as large and 3:1 suffices, so both exceptions pass there.

### TL-FND-027 Type scale and fonts

Priority: P1

- Use Compound's sizes in points (iOS) and sp (Android) so they scale with Dynamic Type and the font scale; the
  desktop font size setting maps to the system's text size, not an in-app slider.
- Open decision: Telegram uses the platform font (SF Pro on iOS, Roboto on Android); Telement Desktop uses Element's
  Inter. Check which font Element X's Compound uses and decide whether to follow Telegram or keep Inter.

### TL-FND-028 Identifiers drawn as typed

Priority: P2

- Needed only with a font that has this alternate (Inter does). Android: `TextStyle(fontFeatureSettings = "calt 0")`;
  iOS: a `UIFontDescriptor` feature setting with `kContextualAlternatesType` and `kContextualAlternatesOffSelector`.
- With SF Pro or Roboto (TL-FND-027), check an ID such as `@1x2:example.org` and skip this if it draws as typed.

### TL-FND-029 Radius tokens and concentric containers

Priority: P1

- Define the same radius constants and compute containers from them. On iOS use `RoundedRectangle(cornerRadius:,
  style: .circular)` where concentric corners matter; `.continuous` (the system's squircle) doesn't stay concentric
  under this arithmetic.
- Sheets on iOS and Android have system corner radii at the screen's edge; the 26/34 sticker sheet rule applies to a
  sheet that floats.

### TL-FND-030 Spacing, control sizes and content edges

Priority: P1

- Use the same points and dp values for spacing and visual sizes, but give touch targets at least 44pt (iOS) or 48dp
  (Android): a 36px control draws at 36 and takes touches across a larger frame, and 24 or 28px chips need the same.
- Telegram's mobile chat list uses larger rows and edges than macOS; size rows to the platform and keep the one-edge
  and concentric rules.

### TL-FND-031 Optical centering

Priority: P2

- Platform text layout differs from Chrome's. Center labels in pills and counters on cap height: iOS from
  `UIFont.capHeight`, Android from `Paint.FontMetrics` or Compose `LineHeightStyle(alignment = Center, trim = Both)`.
- Verify with screenshot tests (Paparazzi or Roborazzi on Android, swift-snapshot-testing on iOS, which Element X
  already uses) at 1x and 3x.

### TL-FND-032 Icon sizes, family and Telement glyphs

Priority: P1

- Compound ships its icons for both platforms (`compound-ios`, Element X Android's `libraries/compound`). Add the two
  Telement glyphs as vector drawables (Android) and SVG symbol assets (iOS) from the paths above.
- Use Compound's icons, not SF Symbols or Material icons, so the family matches Desktop; Telegram's own mobile icons
  are its own and aren't reused.

### TL-FND-033 Shadows, tooltips and motion durations

Priority: P2

- Tooltips are a pointer and keyboard affordance; on touch use the accessibility label and, where Telegram does, a
  long-press hint. iPadOS pointer and Android mouse hover may show the same pill tooltip.
- Map the durations to the platform's animation APIs (`withAnimation(.easeOut(duration: 0.2))`, `tween(200,
  easing = EaseOut)`); platform transitions such as sheet presentation keep their system timing.

### TL-FND-034 Short toasts

Priority: P2

- Android's `Toast.LENGTH_SHORT` is about 2s and `LENGTH_LONG` 3.5s, so use a Snackbar (or a custom overlay) with a
  3000ms duration. iOS has no system toast: use an overlay above the composer.
- Telegram's mobile apps show these as bottom overlays (bulletins on Android, the undo overlay on iOS), often with an
  Undo action; Telement's toasts have none.
- Post the text as an accessibility announcement (`UIAccessibility.post(.announcement)`,
  `View.announceForAccessibility` or a Compose live region).

### TL-FND-035 Menus: one geometry, trailing checks

Priority: P1

- Touch menus need taller rows: 44pt on iOS and 48dp on Android are the platform minimums. Keep the other proportions
  (inset highlights, concentric corners, 16px icons with a 10px gap, separators spanning the highlights).
- iOS's native menus (`UIMenu`, SwiftUI `Menu` and `contextMenu`) put the check at the start and draw their own
  geometry; Telegram for iOS draws custom context menus. Decide between native menus and a custom one that follows this
  spec. Android's `DropdownMenu` can take a trailing check through `trailingIcon`.
- Value menus of more than 20 options become a searchable list screen on mobile.

### TL-FND-036 Dialog anatomy and widths

Priority: P1

- Confirmations and alerts map to native alerts (`UIAlertController` `.alert` or SwiftUI `alert`, Android
  `AlertDialog`), keeping the button order (Cancel before the action) and red destructive actions.
- Forms and lists map to sheets or full screens with a title bar; the widths don't apply. Telegram for iOS uses action
  sheets for choices among actions; Telegram for Android uses dialogs with flat text buttons, which match Telement's
  footer (TL-FND-037).

### TL-FND-037 Dialog footer (Telegram text buttons)

Priority: P1

- Android: `AlertDialog` text buttons already follow this (accent text, Cancel before the action); set the
  destructive button's text red and the fills to Telement's.
- iOS: `UIAlertController` styles `.cancel` and `.destructive` give the order and the red; its buttons are full-width
  rows, not Telegram for macOS's text buttons. A custom sheet can follow the spec where a dialog holds a form.
- Keep the disabled-with-reason pattern: a disabled action explains itself through its accessibility hint.

### TL-FND-038 Empty state view

Priority: P2

- Build one shared empty state view with the two sizes; on phones the panel size fills the screen's content area and
  the buttons span the text's width.
- Telegram's mobile apps often use an animated sticker in empty states; Telement uses Compound icons, as it can't reuse
  Telegram's animations (TL-FND-055).

### TL-FND-039 Form fields

Priority: P1

- Android: Compose `OutlinedTextField` already floats its label onto the border; set its shape (8dp), colors and text
  style to this spec, with a 36dp visual height inside a 48dp touch target or the platform's default height.
- iOS has no floating-label field; build one, or use Telegram for iOS's style (labels above or inside grouped rows),
  as Element X does in its forms. Decide per screen.

### TL-FND-040 Telegram search field

Priority: P1

- Telegram for iOS's search bar centers its placeholder at rest and slides it to the start on focus, as here; build it
  custom, as `UISearchBar` and `.searchable` start-align it. Add Telegram for iOS's Cancel button beside the active
  field, which closes the search and the keyboard.
- Telegram for Android opens search from a toolbar icon into a full-width field; a pill at the top of the chat list
  that behaves as above keeps the two ports alike. Decide per platform.
- Tapping the clear button keeps the keyboard up on mobile, as Telegram does; the pointer rule (release the focus)
  applies to a mouse.

### TL-FND-041 Search text normalization

Priority: P2

- Android: `java.text.Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFKD)` then remove `\p{M}`.
- iOS: `text.lowercased()` with `decomposedStringWithCompatibilityMapping` and the combining marks removed, or
  `folding(options: [.caseInsensitive, .diacriticInsensitive], locale: nil)`; check that the result matches the tests'
  cases.

### TL-FND-042 Buttons, text buttons and links

Priority: P1

- Element X's Compound buttons exist on both platforms; set their size to the md geometry. On touch, external links
  open in an in-app browser tab (`SFSafariViewController`, Custom Tabs) or the browser; keep the pop-out icon after
  external links in text.

### TL-FND-043 Switches and radios

Priority: P1

- iOS's `UISwitch` and SwiftUI `Toggle` already look like Telegram's (filled gray off track, white knob with a shadow);
  tint the on track with the accent fill.
- Android's Material 3 `Switch` outlines its off track; set `uncheckedTrackColor` and `uncheckedBorderColor` to the
  separator gray (the outline color in high contrast), the thumb white in both states and no thumb icon. Telegram for
  Android draws its switch custom in the same filled style.
- Radios: Compose `RadioButton` colors to the accent fill with a white dot needs a custom drawing; iOS has no radio, so
  single choices use checkmark rows (Telegram for iOS does the same).

### TL-FND-044 Telegram letter avatars

Priority: P1

- Draw the same gradients with white initials. Check that Element X's avatar color hash matches Compound Web's (sum of
  UTF-16 code units, modulo 6, plus 1); this isn't confirmed yet. If it differs, use Compound Web's so a person has the
  same color on every Telement client.
- Show the initials as the placeholder while the photo loads (Kingfisher on iOS, Coil on Android) and keep them on
  failure; cache shown photos in memory so list cells don't flash.
- Telegram's mobile apps use the same gradient style with a seven-color palette of their own.

### TL-FND-045 Presence dot only when online

Priority: P1

- Show the dot only for online, away and busy. Telegram's mobile apps show a dot only for people who are online.
- Check what Element X shows for presence; if it shows none, decide whether the port adds the dot.

### TL-FND-046 Instant theme switch

Priority: P2

- SwiftUI and Compose recolor at once when the color scheme changes. Don't animate theme colors: colors driven by
  `animateColorAsState` or `withAnimation` should snap when the theme, not the state, changes.

### TL-FND-047 Unified keyboard focus ring

Priority: P1

- Applies to hardware keyboards (iPad, Android tablets and Chromebooks) and to switch control, not to touch.
- iOS: Full Keyboard Access draws the system's focus ring; SwiftUI `focusable()` with a custom `focusEffect` can draw
  the 2px focus-color ring. Android: draw a 2dp border in the focus color when `onFocusChanged` reports focus from a
  keyboard (`InputMode.Keyboard`).
- VoiceOver and TalkBack draw their own cursors; leave those alone.

### TL-FND-048 Keyboard navigation and focus order

Priority: P2

- The same order serves screen readers: set the accessibility order to the visual order (SwiftUI
  `accessibilitySortPriority`, Compose `traversalIndex` and `isTraversalGroup`) and group composite widgets (filter
  chips, room info rows) as one element with adjustable or custom actions.
- With hardware keyboards, make the chip row and lists focus groups that arrow keys move through (Compose
  `focusGroup`, SwiftUI `focusSection`).

### TL-FND-049 Keyboard shortcuts added, changed and removed

Priority: P2

- Register the same shortcuts for hardware keyboards: iPadOS `UIKeyCommand` or SwiftUI `keyboardShortcut` (they show
  in the Command-key overlay), Android `onKeyEvent` plus `onProvideKeyboardShortcuts` for the shortcuts helper. Use
  Cmd on iPad and Ctrl on Android, as Desktop does per platform.
- The voice and video switch on touch is a tap on the record button (see the composer area).

### TL-FND-050 Pointer cursors like a native app

Priority: Desktop-only. Its counterpart on an iPad or Android device with a mouse or trackpad, the pointer effects

- Phones have no cursor. On iPad with a pointer, iPadOS's pointer effects replace cursors (`hoverEffect`); keep them
  subtle on rows. Android with a mouse: `PointerIcon.TYPE_HAND` only on message links and `TYPE_TEXT` on text.

### TL-FND-051 Text selection like a native app

Priority: P2

- Native controls aren't selectable already. Allow selection only inside message text (SwiftUI `textSelection(.enabled)`
  or a `UITextView`; Compose `SelectionContainer`) and fields. Telegram's mobile apps select message text from the
  long-press menu ("Select"), since long press opens the message menu.

### TL-FND-052 Reorder by dragging and from the keyboard

Priority: P2

- Long-press and drag: iOS `List` with `onMove` and an edit mode, or drag and drop in grids; Android has no built-in
  reorder for lazy lists, so use a reorderable list library or custom drag handling.
- Replace the Alt+arrow keys with accessibility custom actions "Move up" and "Move down" (and left and right in grids)
  for VoiceOver and TalkBack, and keep Alt+arrow for hardware keyboards.

### TL-FND-053 Reduced motion

Priority: P1

- iOS: `UIAccessibility.isReduceMotionEnabled` and its notification, SwiftUI `accessibilityReduceMotion`. Android has
  no reduce motion flag: treat "Remove animations" (animator duration scale 0, `ValueAnimator.areAnimatorsEnabled()`
  false) as reduced motion.
- Hover maps to press: with the setting off or reduced motion on, a tap (or a press and hold) plays a GIF, a video
  message or an animated sticker. Under reduced motion, stickers stay still even then, as on Desktop.
- Telegram's mobile apps have a power saving screen with per-kind animation switches; Telement keeps its four settings.

### TL-FND-054 Right-to-left scope

Priority: P2

- iOS and Android mirror the whole interface for right-to-left languages by default (leading and trailing layout,
  `supportsRtl`). Let them: it costs nothing and is what Telegram's mobile apps do, even though Desktop doesn't mirror.
- Inside messages, follow each text's own direction, as Desktop does (bubble tails, played parts of voice messages,
  the time's placement).

### TL-FND-055 Emoji artwork licensing

Priority: P1

- iOS may draw Apple emoji through the system font (Apple Color Emoji), as Telegram for iOS does.
- Android must not ship Apple artwork. Its system emoji font is Noto Color Emoji on most devices, which is fine to use;
  bundling Twemoji keeps Android's emoji the same as Desktop's, at the cost of the APK's size. Decide.
- Element X iOS uses `emojibase-bindings` for emoji data; data is fine, only artwork has these limits.

### TL-FND-056 Themes: light, dark and high contrast

Priority: P1

- Follow the system by default, as Telegram's mobile apps can (auto night mode). Light and dark come from
  `userInterfaceStyle` (iOS) and `Configuration.uiMode` night bits (Android).
- High contrast: iOS's Increase Contrast (`accessibilityContrast == .high`; asset catalog colors take a High Contrast
  appearance); Android 14+ `UiModeManager.getContrast()` above 0. Offer the High contrast pill in settings as Desktop
  does.
- Telegram's mobile apps offer several themes and custom ones; Telement offers none beyond these four, and no accent
  choice.
- Check whether Element X offers an in-app theme choice; if it doesn't, the port adds the pills and "Match system".
