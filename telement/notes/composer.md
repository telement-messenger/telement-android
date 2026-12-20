### TL-CMP-001 Telegram composer layout

Priority: P1

- Telegram's mobile apps have the same arrangement: attach at the start, the smiley next to the field, the microphone
  or camera at the end turning into Send while typing. Telegram for iOS turns its Stickers button into an Emoji button
  while typing (research §4); Telement's button opens the drawer in every state.
- Use the platform text view (`UITextView` on iOS, Compose `BasicTextField` on Android) inside a custom bar; keep the
  glyph sizes but give every button at least a 44pt (iOS) or 48dp (Android) touch target.
- Don't port the narrow rule: a phone composer is always under 500px, and the record button must always show there.
- Element X has a composer with attachments, polls, location and voice messages (research §1.4). A port on it removes
  any encryption indicator from the composer and uses one placeholder.

### TL-CMP-002 Attachment menu

Priority: P1

- On touch, show the menu as a bottom sheet with the same items in the same order.
- "Photo or video": `PHPickerViewController` with `.any(of: [.images, .videos])` and `selectionLimit = 0` on iOS; the
  Android photo picker (`ActivityResultContracts.PickMultipleVisualMedia`). "File": `UIDocumentPickerViewController`
  and `ActivityResultContracts.OpenMultipleDocuments`.
- Location is a native feature on mobile (Core Location, Android's fused location provider), so a port shows it,
  unlike Telement Desktop. Element X has location sharing and live location; both apps block live location sharing
  inside threads (research §1.4). Element X builds take their own MapTiler key (research §1.3). Element X Android
  doesn't fall back to the homeserver's tile server: without a key it hides location sharing, so it needs Telement's
  own key (TL-FND-009). Not checked on iOS.
- Element X has polls. Element X iOS has a Sticker item in its attachment menu (#6565, research §1.4); Telement sends
  stickers from the drawer instead and has no such item.

### TL-CMP-003 Reply preview `Reply to <name>`

Priority: P1

- Telegram's mobile apps show the same bar above the input, with a line in the sender's color and a close button.
- The way into a reply differs: on mobile, swiping left on a message replies (Telegram, research §4) where Telement
  Desktop double-clicks (TL-TML-022) or uses the message menu.
- A hardware keyboard's Escape and the Android back gesture should cancel the reply; elsewhere on iOS the × does.

### TL-CMP-004 Things sent beside the composer reply like the composer

Priority: P1

- Keep one reply state per room and thread composer, readable by every sender in the chat (the drawer, the suggestions,
  the pack sheet, the recorder).
- matrix-rust-sdk: `Timeline::send_sticker(body, url, info)` sends through the send queue with local echo and the
  timeline's thread, but takes no extra content (research §2), so it can't add the reply or `m.mentions`.
  `send_with_extra_content` (messages) and `UploadParameters.extra_content_json` (uploaded media) don't apply to an
  `m.sticker`. The options are an SDK change or `Room::send_raw`, which skips the send queue's retries and the local
  echo (research §2). Check how Element X iOS's sticker sending (#6565) replies.
- GIFs and video messages are uploaded media, and `UploadParameters.extra_content_json` adds fields to those
  (research §2). Whether the upload parameters also carry the reply and `m.mentions` isn't in the research; check.
- Local rooms: if the port creates a direct message only when the first message is sent, as Element Web does,
  stickers, GIFs and video messages must create it too. How Element X starts a DM isn't in the research.

### TL-CMP-005 Choose the reply target with Ctrl/Cmd+Up and Down

Priority: P2

- Hardware keyboards only: `UIKeyCommand` (Cmd+↑/↓) on iPad, `Modifier.onPreviewKeyEvent` plus
  `onProvideKeyboardShortcuts` (Ctrl+↑/↓) on Android so the system shortcut list shows them.
- On touch, replying is Telegram's swipe left on a message (research §4).

### TL-CMP-006 Floating autocomplete

Priority: P2

- Show suggestions as a list floating over the timeline just above the composer, with the same row spec scaled to
  touch (at least 44pt / 48dp rows); a tap completes.
- Leave sticker pack rooms out of `#` suggestions. matrix-rust-sdk's room list has no room-type filter, and a joined
  room's `RoomInfo` exposes only `is_space`, not its room type (research §2). The port reads the type from the room's
  `m.room.create` state itself, or needs that SDK work.
- Element X has no slash commands (research §1.4). Telement adds none. Element Web's own commands are part of the
  parity baseline (TL-FND-001), so whether a port offers `/` is the owner's call.

### TL-CMP-007 Emoji, stickers and GIFs drawer

Priority: P1

- Telegram's mobile panel opens from the smiley next to the field, with Emoji, Stickers and GIFs tabs (research §4),
  and takes the keyboard's place (not in the research; check). Build it as the text view's alternate input:
  `inputView` on iOS; on Android a panel sized to the last keyboard height with `WindowInsetsAnimationCompat`, so
  switching between keyboard and panel doesn't move the composer.
- Telegram for macOS switches the panel's tabs with a sideways swipe (research §4); on touch, a horizontal pager
  between the three tabs fits.
- Element X has an emoji picker for reactions; Element X iOS offers the room's custom emoticons there and sends stickers
  from its attachment menu (#6561, #6565). Neither app has GIF search (research §1.4).
- Recent emoji: matrix-rust-sdk's recent emoji API uses the legacy `io.element.recent_emoji` (research §2); write
  `m.recent_emoji` as TL-TML-020 says.

### TL-CMP-008 Picker tabs, search and keys

Priority: P1

- Keep the order strip, search, grid, and let the search scroll away with the grid.
- Type-to-search and the arrow keys apply only to hardware keyboards; on touch, tapping the search field brings up the
  keyboard over the panel, as Telegram's mobile panel does.
- Size grids to the screen rather than the desktop's 340px: emoji cells around 40pt/dp, as many columns as fit.

### TL-CMP-009 Docked drawer in the side pane

Priority: Desktop-only

- No phone equivalent: the drawer takes the keyboard's place there (TL-CMP-007).
- Tablets with a side panel (iPad split view, Android large screens) may offer it later; if they do, use the same
  `ComposerDrawer.docked` device setting.

### TL-CMP-010 Record button and voice/video mode

Priority: P1

- Telegram's mobile apps do the same: tap to switch, hold to record. Their hint reads "Hold to record audio. Tap to
  switch to video." where Telegram for macOS says "Hold to record voice. Click to switch to video." (research §4).
  A port needs touch versions of Telement's two pointer hints ("Tap" for "Click").
- Check access without prompting: `AVCaptureDevice.authorizationStatus(for: .video)` and `.audio` on iOS;
  `ContextCompat.checkSelfPermission` for `CAMERA` and `RECORD_AUDIO` on Android, asking with the system prompt only
  when not yet determined.
- Store the mode per device (`UserDefaults`, Android DataStore) under the same key name.
- Register the shortcut for hardware keyboards (iPad `UIKeyCommand` Cmd+Option+V; Android Ctrl+Alt+V).
- Element X records voice messages but has no video messages (research §1.4).

### TL-CMP-011 Hold-to-record gestures: release, slide to cancel, lock

Priority: P1

- Telegram's mobile FAQ: "Tap and hold the microphone icon to record a voice message… Swipe up while recording to lock
  it", with "Slide to cancel" in both apps (research §4). Telegram's mobile apps also pause and continue, trim, and
  show a preview of a locked video; Telement doesn't (it follows Telegram for macOS: no preview of a locked video).
- iOS: a `UILongPressGestureRecognizer` with `minimumPressDuration = 0.35`, tracking translation in its `.changed`
  state. Android: Compose `pointerInput` with a custom 350ms timeout (the system long-press timeout is longer).
- Use dp/pt for the distances (120 left, 100 up). The 4px slop is a mouse value; on touch use the platform's touch
  slop (`ViewConfiguration.scaledTouchSlop` on Android) unless the owner decides otherwise.
- Haptics on start, lock and cancel would match Telegram's mobile apps; Desktop has none, so ask before adding them.
- "Click anywhere else" becomes a tap outside the round button; the Android back gesture should ask to discard as a
  click outside does.

### TL-CMP-012 Recording row

Priority: P1

- The same row fits phones. "Click outside of circle to cancel" needs a touch wording; Telegram's mobile apps put a
  Cancel button in the row once locked (not in the research; check).
- Announce with `UIAccessibility.post(notification: .announcement, …)` on iOS and a polite live region
  (`LiveRegionMode.Polite`) on Android, every 10 seconds.

### TL-CMP-013 Voice messages through the record button

Priority: P1

- Element X records and plays voice messages (Android `voicemessages` modules and `VoiceMessageConfig.kt`; iOS
  `VoiceMessage` services) (research §1.4). Check its gesture and content against this entry and TL-DAT-010; replace
  its start and stop UI with the record button's.
- Record with `AVAudioRecorder` or `AVAudioEngine` (iOS) and `MediaRecorder` (Android), in the format Element sends
  (Ogg Opus, 48 kHz), with the waveform samples Element writes.
- Telegram's mobile apps also pause and resume a locked voice recording; Telement doesn't.

### TL-CMP-014 Sticker suggestions while typing emoji

Priority: P1

- Telegram's mobile apps show matching stickers above the keyboard after a single emoji (research §4); Telement
  suggests for a message of several emoji too. Place the panel above the composer, under half the visible timeline, so
  the keyboard stays up; a tap sends.
- Arrow keys and Enter apply to hardware keyboards only.
- matrix-rust-sdk: the FFI `ImagePackImage` drops `dev.hloth.telement.emoji`, so read packs' raw state through
  `Room::state_events()`; custom account data (favorites, recents) can be read but not observed live through the FFI
  (research §2).
- Research §1.4 lists no sticker suggestions among Element X's sticker features.

### TL-CMP-015 Compress images option in the upload dialog

Priority: P2

- Telegram's mobile apps let the user send a picture compressed or as a file (not in the research; check where
  current builds offer it). A port can offer the same choice on its send sheet, backed by the same `Media.compress`
  device setting, with the size line.
- Compress natively with TL-MED-011's rules (ImageIO on iOS, `ImageDecoder`/`Bitmap` on Android) or a shared Rust crate.

### TL-CMP-016 Text field and Send button

Priority: P1

- On touch, the return key inserts a new line and Send sends, as in Telegram's mobile apps; with a hardware keyboard,
  Enter sends and Shift+Enter breaks the line, following the same setting.
- Keep the 16px fades with a gradient mask (`CAGradientLayer` mask on iOS, a `drawWithContent` gradient on Android);
  choose a maximum height that suits the screen (Telegram grows the field a few lines before scrolling).

### TL-CMP-017 Formatting: rich text lab and the format bar

Priority: P2

- On touch, formatting lives in the system text-selection menu (bold, italic, and so on) or a toolbar above the
  keyboard; keep markdown in plain text so messages read the same on every client.
- Element X builds on the Matrix rich text editor library, the one behind Element Web's lab (not in the research;
  check its current state before reusing it).

### TL-CMP-018 Composer keys and their order

Priority: P2

- With hardware keyboards (iPad, Android tablets and Chromebooks), keep the same order; register the shortcuts so
  the system's shortcut overlay lists them (`UIKeyCommand` discoverability titles, Android `KeyboardShortcutGroup`).
- On touch, the Android back gesture takes Escape's place in the same order (recording, suggestions, reply); iOS has
  no equivalent, so each of those has its visible control.
