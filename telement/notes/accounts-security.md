### TL-SEC-001 OAuth 2.0 (next-generation auth) client registration

Priority: P0 (sign-in on matrix.org fails without a valid registration)

- Register as a native client with the same `client_uri` `https://telement.hloth.dev` and `client_name` "Telement", so
  the consent page names Telement on phones too. The redirect is either the custom scheme `dev.hloth.telement` (or the
  reversed name of a subdomain, such as `dev.hloth.telement.ios` for `ios.telement.hloth.dev`) with a single slash, or
  an https URL on `telement.hloth.dev` or a subdomain.
- iOS: run the flow in `ASWebAuthenticationSession`. Element X's fork guide (research, section 1.3) requires every host
  in `OIDCConfiguration` to be on one domain, and that domain to serve `apple-app-site-association` with the app under
  `webcredentials` and a matching entitlement. So `telement.hloth.dev` must serve
  `/.well-known/apple-app-site-association` listing Telement's iOS app ID. Telement deleted upstream's
  `apps/web/res/apple-app-site-association` and `apps/web/res/.well-known/assetlinks.json`, which listed only Element's
  apps (TL-FND-007); write new ones rather than restoring them.
- Android: use Custom Tabs; an https redirect needs Android App Links (`/.well-known/assetlinks.json` on
  `telement.hloth.dev`), a custom scheme only an intent filter.
- Android: Element X redirects to `<scheme>:/` (`DefaultOAuthRedirectUrlProvider`), its scheme built from
  `BuildTimeConfig.METADATA_HOST_REVERSED`. Telement's redirects are `dev.hloth.telement:/` in release builds and
  `dev.hloth.telement.debug:/` and `dev.hloth.telement.nightly:/` in debug and nightly builds, reversed subdomains of
  `telement.hloth.dev`. Debug and nightly builds register `client_name` "Telement dbg" and "Telement nightly", their app
  names.
- Android: Element X appends `BuildTimeConfig.OAUTH_CLIENT_URL_PATH` (`apps/android`) to `client_uri` and falls back
  to element.io pages for `logo_uri`, `tos_uri` and `policy_uri` (`libraries/matrix/api/build.gradle.kts`). Set no
  path, set `URL_WEBSITE` and `URL_LOGO` to Telement's, and pass no `tos_uri` or `policy_uri`; the SDK's
  `OAuthConfiguration` takes null for both.
- Android: matrix-sdk-ffi always registers the device code grant (`urn:ietf:params:oauth:grant-type:device_code`), and
  its Kotlin API can't change that.
- Fix the site root's 404 before shipping mobile, as the consent screen links to it.
- Never register Element's `client_uri`, schemes or app IDs; matrix.org would show "Element" on the consent page and the
  callback could open Element X.

### TL-SEC-002 URL scheme and SSO callbacks

Priority: P0 (sign-in callbacks must return to Telement)

- Register `dev.hloth.telement` (iOS `CFBundleURLTypes`, Android intent filter) for the OAuth redirect, and use the same
  scheme or an https app link for legacy SSO (`m.login.sso` with `redirectUrl`). Never register `element`,
  `io.element.*` or Element X's schemes.
- The profile-routing parameter is Desktop's multi-profile mechanism; a single-account phone app doesn't need it.
  Element X's multi-account support is still in development (research, section 1.4).
- Handle `dev.hloth.telement:/#/room/<id or alias>` deep links as Desktop does (P2); `matrix.to` links and `matrix:`
  URIs matter more on phones.
- Return legacy SSO to Telement's own scheme, as Desktop does; never to `element://`.
- Android: Element X Android signs in with OAuth or a password only (`LoginModeState.kt`); it has no legacy SSO or CAS,
  so the SSO return parts don't apply there.
- Android: delete Element X's `element://room` and `element://user` filter and the `.ElementLinksActivity` alias with
  its verified links to Element's domains (TL-FND-004).
- Android: delete Element X's login-params path too (`account_provider` and `login_hint` into
  `RootFlowNode.pendingLoginParams` and `LoginFlowNode.Params`); with those links gone it has no source
  ([open question 50](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/porting-guide.md#open-questions)).
- Android: release builds already open `dev.hloth.telement:/#/room/…` and `#/user/…` links, which arrive through the
  OAuth redirect's intent filter: `DefaultMatrixToConverter` turns any link containing `/#/room/` or `/#/user/` into a
  `matrix.to` link. `OAuthUrlParser` checks first and takes any link on the redirect scheme that contains `code=` as a
  successful OAuth return, so such a link never opens a room. Debug and nightly builds answer only to their own
  schemes.

### TL-SEC-003 Sign-in pages

Priority: P1

- Start from Element X's onboarding (sign in, create account, change account provider, QR sign-in) and brand it: the
  Telement icon, "Welcome to Telement", "Source code" and "Powered by Matrix" as links at the bottom, the same sentence
  case. Element X requires native sliding sync (MSC4186, research section 1.2), so servers without it can't be used;
  say so in the server picker's error rather than failing later. On Android, onboarding always offers QR-code sign-in;
  the flag that turned it off came from Element's removed login links.
- The macOS title bar rule becomes safe-area insets: keep the footer above the home indicator and below the status bar.
- If the port shows a loading screen before its first sync, put the connection state under its spinner in the same
  words; once the room list service has rooms from its cache, show the chat list instead and let its title carry the
  state (TL-LST-015).
- Fields: use `textContentType` `.username`, `.password` and `.oneTimeCode` (iOS) and autofill hints (Android) so
  password managers work; turn off autocorrect and capitalization on usernames and server names.
- Phone apps scan a QR code rather than show one when signing in a new phone from Desktop's "Link new device"
  (TL-SEC-005).

### TL-SEC-004 Sign out wording

Priority: P1

- Telegram's phone apps put Log Out at the end of the settings or profile screen as red text, and confirm with an alert
  (general knowledge, not from the research). Do the same with "Sign out" (iOS `.alert`, Android `AlertDialog`), Cancel
  before the red action.
- The recovery steps (create or check a key) are full screens or sheets on a phone; keep the button order: the other
  choices first, signing out last and red.
- Element X has recovery key flows (research, section 1.4); whether it warns before signing out without recovery, as
  this dialog does, is not covered by the research. Port the three cases above and use "Sign out" in its strings.

### TL-SEC-005 Encryption and Devices tabs

Priority: P1

- Two pushed screens from Settings, "Encryption" and "Devices", built from grouped rows (iOS `List` with
  `.insetGrouped`, Android grouped cards in a `LazyColumn`), with the same section order and the red "Reset digital
  identity" row at the end of Advanced.
- Element X has recovery key flows and mandatory device verification (research, section 1.4); keep their logic and
  apply Telement's order, wording and red rows. Whether Element X shows the offline device or exports and
  imports room keys is not covered by the research; Export and Import keys need the system file pickers
  (`UIDocumentPickerViewController`, Storage Access Framework).
- Telegram's phone apps list sessions under Settings › Devices with a red action ending all other sessions and "Link
  Desktop Device", which opens the camera to scan a desktop's QR code (general knowledge, not from the research). On a
  phone, "Link new device" can both show a code and scan one; sign-in on a new phone scans the code Desktop shows.
- Name the phone's session like Desktop's: "Telement iOS: <model>" or "Telement Android: <model>" (proposal; Element X's
  own default names aren't covered by the research).

### TL-SEC-006 Encryption cards and recovery dialogs

Priority: P1

- Phones show these as full screens or sheets with the actions at the bottom. Keep Telegram's text-button look where the
  platform allows (iOS: plain `Button`s in a bottom bar; Android: `TextButton`s), the other choices first and the action
  last, red for destructive.
- Recovery key entry: a monospaced or identifier-styled field with paste support, no autocorrect, and the same live
  "valid key" help; iOS `textContentType` `.oneTimeCode` is wrong here, use none.
- Element X shipped inline recovery key flows (iOS 26.11.2, Android #8161; research section 1.4); port Telement's
  wording ("recovery key", "digital identity") and button order onto them.
- Exporting room keys writes a file through the system share sheet or document picker.

### TL-SEC-007 Verification panel and Escape

Priority: P1

- On a phone the verification is a pushed screen or a sheet. Map Escape to the system back (Android back, iOS swipe
  down or Cancel): while pending, back cancels the verification and stays on the screen showing that it was canceled;
  a second back leaves. Keep a visible Cancel button too.
- A phone has a camera, so it can scan Desktop's code (`m.qr_code.scan.v1`, then Desktop confirms the green shield);
  offer "Scan QR code" and "Verify by emoji" stacked rather than side by side.
- Element X makes device verification mandatory at sign-in (research, section 1.4). Which methods it offers (emoji,
  scanning QR codes) and how it verifies other people is not covered by the research.

### TL-SEC-008 Key backup authenticity shield kept

Priority: P1

- Keep the SDK's authenticity state for backup-restored keys (matrix-rust-sdk marks them as not authenticated; general
  knowledge, not from the research) and show the same gray shield and text on the message; don't hide it to make
  history look cleaner.
- If Telement later implements MSC4048, it lands in matrix-rust-sdk's crypto crate, which Element X's bindings share, so
  all three apps would get it from the same fork.

### TL-SEC-009 Client information toggle

Priority: P1

- Same toggle at the end of the Devices screen, same account-level setting in `im.vector.web.settings` (TL-DAT-013) so
  it roams, same event type. Write `name` "Telement" and the app version, and no `url`.
- matrix-rust-sdk reads and writes any account data type (research, section 2), but can't watch custom types live, so
  re-read the records when the Devices screen opens.

### TL-SEC-010 Identity server rows

Priority: P2

- A row in Privacy and security that pushes an identity server screen: the server field, the help under it, and a red
  "Disconnect" row. Element X has no identity server settings in the research; if the port leaves them out, keep the
  account data untouched so Desktop's choice stands.

### TL-SEC-011 Custom status emoji feeds the emoji history

Priority: P2 (P0 for the field names if the port shows statuses)

- If the port shows statuses, read and write the same MSC4426 fields and add the status emoji to the same
  `m.recent_emoji` history; note that matrix-rust-sdk's recent emoji API uses `io.element.recent_emoji` (research,
  section 2).
- The status picker is a sheet with the system emoji keyboard or the app's emoji grid; the keyboard focus rule applies
  only with a hardware keyboard.

### TL-SEC-012 macOS keychain recovery dialog

Priority: Desktop-only. Its phone counterpart, saying once that the store's key can't be read and offering a clean

- Desktop-only as written. The rule carries over: if the iOS Keychain item or Android Keystore key that protects the
  local store can't be read (after a device restore, a key invalidated by removing the screen lock, or a backup moved to
  another device), say so once and offer a clear start-over (wipe local data, sign in again, recover with the recovery
  key or another device) rather than looping or crashing.
- iOS: keep the store key with `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` so it isn't restored to another
  device; Android: a Keystore-backed key with an explicit fallback when `KeyPermanentlyInvalidatedException` is thrown.
- Element X's own handling of an unreadable store key is not covered by the research.

### TL-SEC-013 Verification request in the chat list

Priority: P1

- Map the msgtype in the room list's latest-event summary. That Element X builds this summary itself from the SDK's
  latest event is general knowledge; the research covers neither that nor how it shows this msgtype. Like Desktop, show
  nothing for a request without a body. The same rule applies to push notification bodies only if the port chooses
  to; Desktop's notifications currently use upstream's sentence.
- Tapping the row opens the chat, where the verification card offers to verify (TL-SEC-007).

### TL-SEC-014 Confirm your digital identity after sign-in

Priority: P1

- Element X already makes verifying the device mandatory at sign-in (research, section 1.4); keep that and give its
  screen Telement's title, text and button order, with the best way last and closest to the thumb.
- Disabled ways stay visible with their reason as text under the button (a phone has no hover tooltips).
- "Use another device" on a phone should offer scanning Desktop's QR code (TL-SEC-007).
