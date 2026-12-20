### TL-TGM-001 Import from a Telegram account: entry and sign-in

Priority: P2 (packs and GIFs imported on Desktop already reach the phones through sync).

- Element X has no Telegram integration, so there is nothing to reuse.
- A QR code needs a second device signed in to Telegram, and on a phone that device is usually the phone itself. Lead
  with the phone number, as Telegram's own phone apps sign in, and keep the QR code as the other way (a tablet whose
  code a phone scans). Whether Telegram's phone apps accept the `tg://login?token=…` link opened on the same device,
  which would spare the second device, is unconfirmed; test it before offering it.
- The code usually goes to the Telegram app on the same phone, so the user leaves Telement and comes back: the session
  must outlive a short stay in the background (TL-TGM-010). Telegram's apps submit a code once all its digits are
  typed; a port can do the same when Telegram gives the length, keeping Next otherwise. Use `.oneTimeCode` and
  `.telephoneNumber` content types on iOS, and the phone and one-time-code autofill hints on Android.
- Present the import as a full-screen modal: an iOS sheet with a navigation stack, an Android full-screen dialog or a
  destination of Settings. Swiping the sheet down and Android's back gesture close it, and must sign out as Cancel does.
- Start the country code from the system region (`Locale.current.region`, `Locale.getDefault().country`), as Desktop
  does from `navigator.language`, the system's language in Electron. Keep the QR tile white in dark themes.

### TL-TGM-002 Telegram session in the media helper

Priority: P2 for the session's rules, with TL-TGM-001. The helper process, its JSON lines and the IPC are

- No helper process and no JSON lines: run the client in the app's process, behind an interface like `TelegramApi`, so
  that the session's rules can be tested against a fake Telegram as Desktop's are.
- Two ways to get a client:
    - the same Rust code (grammers and `session.rs`) through UniFFI, the way Element X already ships matrix-rust-sdk:
      the same memory-only session, flood-wait rules and tests on all three platforms;
    - TDLib, Telegram's own library: it keeps its session in a database folder by design, and a mode that keeps it in
      memory only is unconfirmed, so a TDLib port would have to delete that folder whenever it logs out.
- Name the device "Telement Android" or "Telement iOS" so that the user can tell the login apart in Telegram's Devices
  list, and take the language code from the system locale.
- Phones suspend and kill apps in the background. Keep the session while the app is suspended (the user leaves to read
  the code), and log out when the import ends or the screen closes. On iOS, ask for background time
  (`beginBackgroundTask`) when the app leaves the foreground during an import, so that a logout can still go out; on
  Android, run the import in a foreground service so that the process isn't killed halfway.

### TL-TGM-003 Telegram library listing and downloads

Priority: P2, with TL-TGM-001. The file hand-over between processes is Desktop-only.

- The same listing through the in-process client (TL-TGM-002). Keep downloads in memory or in the app's private cache
  (`FileManager`'s caches folder, Android's `cacheDir`), delete each once it is used and everything when the import
  ends.
- First frames of MP4 previews: `AVAssetImageGenerator` on iOS, `MediaMetadataRetriever.getFrameAtTime(0)` on Android.
  A port with a Lottie renderer (TL-STK-014) may draw TGS covers, where Desktop shows nothing.
- Telegram's apps list the same sets in Settings › Stickers and Emoji; the import shows them in Telegram's order.

### TL-TGM-004 GIFs made from Telegram's MP4s

Priority: P2, with TL-TGM-001. The frames IPC and raw frames file are Desktop-only.

- Decode in-process: `MediaExtractor` and `MediaCodec` on Android, `AVAssetReader` with a 32BGRA track output on iOS.
  Keep the 480px, 30-frames-a-second and total-pixel limits, which bound memory as much as file size; no IPC, parts or
  temp file are needed.
- Encode with gifski through the same Rust crate as Desktop for the same output. iOS's ImageIO writes GIFs without
  gifski's palettes, and Android has no GIF encoder. gifski is AGPL-3.0-or-later and its libimagequant GPL-3.0-or-later
  ([Media helper](https://git.hloth.dev/telement/telement-desktop/src/branch/main/TELEMENT.md#media-helper)); check those terms against App Store distribution before shipping them
  on iOS.
- Telegram's own apps keep and send GIFs as looping silent MP4s; Telement makes GIFs because Matrix clients show
  `image/gif` animated inline.

### TL-TGM-005 Sticker zip import from @stickerszipbot

Priority: P2

- The zip arrives in the Telegram app on the same phone, so accept it from there: on iOS declare zip documents
  (`public.zip-archive`) so that Telegram's share sheet offers Telement, plus `UIDocumentPickerViewController`; on
  Android an intent filter for `ACTION_VIEW` and `ACTION_SEND` of `application/zip`, plus `ACTION_OPEN_DOCUMENT`. Keep
  the Settings row as the in-app entry.
- Use a zip reader that shows every entry's name, compression method and both sizes before extracting
  (`java.util.zip.ZipFile` on Android, a Swift zip library on iOS), keep every check above, and compare each extracted
  length with its declared size.
- Element X has no pack creation or editing (Element X iOS only lists and sends from a room's packs), so the editor
  (TL-STK-011) comes first. Without TGS conversion (TL-STK-014), animated stickers become failed tiles that Done leaves
  out.
- On a phone, the bot's link opens the Telegram app directly.

### TL-TGM-006 Imported pack provenance and re-import Update

Priority: P1 (keeping the record on every pack write); the Update question is P2, with TL-TGM-005.

- A port's pack editor must keep `dev.hloth.telement.imported_from`, and every `pack` key it doesn't know, whenever it
  writes a pack. matrix-rust-sdk's image pack types don't carry it, so read and write the raw state event (TL-DAT-001).
- The question has three answers: `UIAlertController` with three actions on iOS, an `AlertDialog` with Import as new as
  its neutral button on Android. Make the ID with `SecRandomCopyBytes` or `SecureRandom`.

### TL-TGM-007 Bridged Telegram stickers

Priority: P1 (the emoji and the round-video rule); Open the pack is P2.

- Element X Android only renders `m.sticker`; Element X iOS lists and sends from a room's packs. Neither is known to
  read the bridge's fields, so parse the event's raw JSON (matrix-rust-sdk's `latest_json()`, "the full raw JSON
  string of the latest version of the event").
- Open the link with the system (`UIApplication.open`, `Intent.ACTION_VIEW`), not an in-app browser: with Telegram
  installed, `t.me` links open the Telegram app on the pack.
- Qualify emoji with the platform's Unicode properties (ICU's `Emoji_Presentation` and `Extended_Pictographic`) so that
  matching agrees with Desktop's.

### TL-TGM-008 Account import: choosing and importing

Priority: P2, with TL-TGM-001.

- A native list with a check on each row (SwiftUI `List`, Compose `LazyColumn` with checkbox rows), the whole row the
  touch target. The 56px rows already clear the 44pt and 48dp minimums.
- Imports can take minutes: keep the screen awake while it runs (`isIdleTimerDisabled`, `FLAG_KEEP_SCREEN_ON`) and keep
  the process alive as TL-TGM-002 says. Uploads go through the Matrix SDK's media upload, unencrypted.
- Telegram's apps have no import like this; their Settings › Stickers and Emoji list is the closest look for the
  checklist.

### TL-TGM-009 Favorite stickers from Telegram

Priority: P2, with TL-TGM-001. Keeping `origin` when rewriting the favorites is part of TL-STK-007 (P0).

- matrix-rust-sdk reads and writes custom account data but can't watch it live through the FFI (TL-STK-007): read the
  favorites again right before the write, as Desktop does.
- Compare emoji lists after the same normalization as Desktop (emoji alone, no repeats, at most 20, qualified), or a
  set imported on Desktop won't match on the phone.

### TL-TGM-010 Privacy of Telegram credentials and the session

Priority: P1 wherever TL-TGM-001 ships: a port must not ship the import without these rules.

- Credentials: inject them at build time from files outside git or CI secrets, never into the repository: on Android an
  environment variable or `local.properties` value into `BuildConfig`, as Element X Android's open source build reads
  its MapTiler key (TL-FND-011); on iOS an xcconfig or the `Secrets.pkl` file Element X iOS uses
  for its map key. Telegram asks every third-party app to use its own API ID; whether one Telement ID may serve all
  three platforms is unconfirmed.
- Keep the session in memory only. With grammers through FFI that is `MemorySession`; with TDLib, delete its database
  folder at every logout (TL-TGM-002). Keep downloads in memory or the app's private cache and delete them after use.
- Log out on every way the screen ends: Cancel, Done, swiping the sheet away, the back gesture, the app going to the
  background for good. iOS can kill a suspended app without warning, so ask for background time to finish the logout;
  a killed app leaves the login in Telegram's Devices list as the known gap above says.
- Never log the phone number, code, password or token, also in crash reports and analytics breadcrumbs. Mark the code
  and password fields so that the system doesn't offer to save them as Telement's password.
- Show the account's number masked as Desktop does.
