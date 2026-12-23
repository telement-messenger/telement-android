### TL-TML-001 Bubble layout is the default

Priority: P1 for bubbles; the modern and IRC layouts are Desktop-only.

- Build only the bubble layout and ignore `layout`. Telegram for iOS and Android have no layout choice: iOS shows a
  "Bubble Mode" switch only when the server's app configuration allows a bubble-free mode, and the Android strings have
  none. Telegram for macOS offers "Bubbles" or "Minimalist".
- Element X already draws bubbles on both platforms (`MessageEventBubble.kt` and `timeline/model/bubble/` on Android,
  `TimelineBubbleLayout.swift` and `TimelineItemBubbleBackground.swift` on iOS), so a port on Element X restyles them
  rather than adding a layout.

### TL-TML-002 Bubble runs, tails, avatars and sender names

Priority: P1

- Draw the bubble as one shape with per-corner radii plus the tail path: a custom `Shape` built from a `Path` in
  Compose, and `UnevenRoundedRectangle` (iOS 16 and later; Element X targets iOS 18) joined with a `Path` in SwiftUI.
- Telegram for iOS draws the tail the same way: only on a message alone or the last of a group
  (`messageBubbleArguments`), with smaller corners between grouped messages on the sender's side.
- Telegram's mobile apps put the sender's name inside the first bubble. Telement Desktop puts it above the bubble
  (TELEMENT.md lists moving it inside as later work); follow Desktop unless the owner decides otherwise.
- Element X groups messages too (its rules not in the research); match the rules above so that a run breaks in the
  same places on every Telement client.

### TL-TML-003 Bubble size and line height

Priority: P1

- On a phone the far-side gap decides the width: on a 390pt screen a text bubble's text gets about 250pt. Telegram's
  phone bubbles are wider; compare on a 360dp Android phone and a 390pt iPhone, and ask the owner before changing the
  rule.
- Set the line height explicitly: `lineHeight = 20.sp` in Compose; a paragraph style with `minimumLineHeight` and
  `maximumLineHeight` of 20 on iOS, scaled with Dynamic Type.

### TL-TML-004 The user's own bubbles in the accent

Priority: P1

- Define the own-bubble palette as theme roles (a `CompositionLocal` of colors in Compose, an environment value or
  asset catalog colors in SwiftUI) that every message part reads, rather than recoloring each part. The desktop
  repoints Compound's roles inside the bubble the same way.
- Selected text: `TextSelectionColors` in Compose; the text view's `tintColor` on iOS.
- The high contrast fills map to Android's high contrast text setting and iOS's Increase Contrast
  (`UIAccessibility.isDarkerSystemColorsEnabled`).

### TL-TML-005 Timestamps always shown

Priority: P1

- Touch screens have no hover, so times must always show anyway. Element X's bubbles already carry a time (not in the
  research; check its layout against TL-TML-006).
- Follow the system's 12 or 24-hour clock only where the user hasn't set `showTwelveHourTimestamps`; the setting syncs
  through `im.vector.web.settings` at account level.

### TL-TML-006 Time, checks and pin inside the bubble

Priority: P1

- The time after the last line needs the width of the last laid-out line: `TextLayoutResult.getLineRight(lineCount - 1)`
  from `onTextLayout` in Compose; the last line fragment from TextKit 2's `NSTextLayoutManager`, or a custom SwiftUI
  `Layout`, on iOS. Element X's `TimelineBubbleLayout.swift` is such a layout and the place to start.
- Telegram's mobile apps place the time and checks the same way.

### TL-TML-007 Status checks on the user's own messages

Priority: P1

- matrix-rust-sdk's timeline items carry their send state (not yet sent, failed, sent) and the read receipts on each
  event (from the SDK's API, not in the research; check). Map the send state to the clock, the check and the failed
  mark, and mark an own message read when any later item, or the item itself, has another user's receipt.
- Use the same rule as the chat list's checks (TL-LST-009), so a chat row and its last bubble never disagree.
- Telegram's mobile apps draw the same clock, one check and two checks.

### TL-TML-008 Seen by (who read the user's message)

Priority: P1

- Put "Seen by N" first in the long-press menu. Tapping it replaces the menu with the list of readers (iOS) or opens it
  as a sheet (Android), as Telegram's mobile apps list readers from an own message's long-press menu in groups (not in
  the research; check).
- Build the list from the SDK's per-event receipts with the same "this message or later" rule.

### TL-TML-009 Failed message mark and menu

Priority: P1

- A tap on the mark opens the menu: a SwiftUI `Menu` on the mark, or an anchored `DropdownMenu` in Compose. Make the
  touch target at least 44pt or 48dp around the 16px mark.
- matrix-rust-sdk sends through its send queue, which keeps a failed local echo; Resend and Delete map to retrying and
  aborting that echo. Check how the queue handles a room it stopped after a failure.
- Telegram's mobile apps offer the same choice from the failed mark.

### TL-TML-010 Pinned message mark

Priority: P2

- SF Symbol `pin.fill` or Material `PushPin`, rotated 45 degrees. Watch the room's pinned events through the SDK's room
  info so the mark updates live.
- Element X has pinned messages with a banner (not in the research; check), so the data side is there.

### TL-TML-011 Media, file and card bubbles

Priority: P1

- Clip media with the bubble's shape (`Modifier.clip(shape)`, `.clipShape`), and draw the badge as an overlay pinned to
  the media's bottom end corner.
- Media players, viewers and the download ring are in the media area (TL-MED-*); this entry only places them.
- The audio and voice limit applies on a phone even in the room. On a 390pt iPhone a text bubble is at most 274pt wide
  (TL-TML-003), which leaves the player of another person's voice message about 216pt once the 8pt before it and the
  time's column of about 50pt are taken, less than upstream's 243pt. Work out the bubble's limit first and give the
  player what remains.
- Desktop clips the waveform's end because upstream's player draws a fixed 39 bars. Ask the owner before fitting the
  bars to the width instead, which would keep the whole recording visible.
- Don't copy the file bubble's overrun: a file bubble on a phone must end inside the screen. How wide it may be is the
  known gap above; ask the owner.

### TL-TML-012 Emoji-only messages

Priority: P2

- Use the same detection as Element so a message is large on every Telement client. Telegram's mobile apps also drop
  the bubble for emoji-only messages, but only for a few emoji (up to three; not in the research, check); keep
  Element's rule, which has no limit.

### TL-TML-013 Reactions in bubbles

Priority: P1

- Lay chips out with Compose's `FlowRow` or a SwiftUI flow `Layout`, leaving room for the time on the last row.
- Touch has no tooltip: a long press on a chip should list who reacted, as Telegram's mobile apps and Element X do (not
  in the research; check Element X).
- matrix-rust-sdk's timeline groups reactions by key with their senders, and toggles the user's own.

### TL-TML-014 Date pills

Priority: P1

- Telegram's mobile apps draw the same centered date pills.
- Format dates with the platform's localized formatters (`DateTimeFormatter`, `Date.FormatStyle`) and the same Today,
  Yesterday and weekday thresholds.

### TL-TML-015 Floating date while scrolling

Priority: P2

- Telegram's mobile apps show the same floating date while scrolling.
- Compose: derive the date from `LazyListState`'s first visible item and show it while `isScrollInProgress`, with a
  1-second delay before `AnimatedVisibility` hides it. SwiftUI or UIKit: observe the scroll offset and the visible rows.
- Hide it from TalkBack and VoiceOver, as on Desktop. Reduced motion: Android's "Remove animations"
  (`ANIMATOR_DURATION_SCALE` 0), iOS `UIAccessibility.isReduceMotionEnabled`.

### TL-TML-016 Informational rows

Priority: P2

- Telegram's mobile apps center service messages as pills. Telement Desktop starts them on the bubble column with an
  avatar, and makes them pills only over a colored wallpaper; follow Desktop.

### TL-TML-017 Typing notice

Priority: P2

- Telegram's mobile apps show typing in the chat header ("typing…") rather than in the timeline. Desktop parity is the
  timeline row; showing it in the header as well is an owner decision.

### TL-TML-018 Code blocks with a header line

Priority: P2

- A horizontally scrolling text view with gradient masks on the scrolled sides (`drawWithContent` in Compose, a
  `CAGradientLayer` mask or SwiftUI `.mask` on iOS). Copy with `ClipboardManager` or `UIPasteboard`.
- Base the collapsed height on the screen's height (30%).

### TL-TML-019 Message menu (right-click, long press on mobile)

Priority: P1

- Long press opens the menu, with a haptic tick. Telegram for iOS lifts the message over a blurred chat with the
  reactions capsule above it and the actions below, and Telegram for Android shows a popup with the same parts. UIKit's
  `UIContextMenuInteraction` has no public way to hang a reactions bar above the preview, so build the menu as a custom
  overlay on both platforms. Element X's long-press menu also leads with reactions (not in the research; check).
- Copy image: `UIPasteboard.general.image` on iOS; a `ClipData` with a `FileProvider` content URI on Android.
- Save as…: `UIDocumentPickerViewController(forExporting:)` on iOS, the Storage Access Framework's
  `ACTION_CREATE_DOCUMENT` on Android.
- Touch can't easily drag-select text inside a list row. Telegram's mobile "Select" item selects whole messages for
  bulk actions; partial text is selected in the long-press preview instead (not in the research; check). Whether and
  how Telement's mobile apps offer partial selection is an owner decision; "Copy text" copies the whole message.

### TL-TML-020 Quick reactions above the message menu

Priority: P1

- The capsule is part of the long-press overlay (TL-TML-019); the chevron opens the emoji picker as a sheet.
- Telegram's mobile apps also react on a double tap, with the "Quick Reaction" the user picks ("DOUBLE TAP ON A MESSAGE
  TO REACT" on iOS, "Quick Reactions" on Android). Which emoji a double tap sends in Telement is an owner decision; the
  first quick reaction is the obvious candidate.

### TL-TML-021 No hover toolbar

Priority: Desktop-only. Its phone counterpart, the thread list's long-press menu, is part of TL-ROM-004.

- Touch has no hover; the long-press menu is the only action surface. The thread list's menu becomes a long press on a
  thread with the same two items.
- With a hardware keyboard on iPad or Android, a focused message may show the actions, as on Desktop.

### TL-TML-022 Double-click a message to reply

Priority: Desktop-only. Its phone counterpart, swiping a message to reply, is P1 and is tracked here.

- The mobile counterpart is swiping a message from right to left to reply ("Swipe left on any message to reply to it"
  in both Telegram mobile apps), with the same eligibility rules; Telegram for macOS also replies with "Swipe From Right
  To Left" on a trackpad. Element X has swipe to reply (not in the research; check).
- A double tap reacts on mobile (TL-TML-020), so it must not also reply.

### TL-TML-023 Selection band

Priority: P1 for menus and jumps; P2 for the keyboard parts.

- Show the band behind the message while its long-press menu is open, unless the overlay already lifts the message over
  a blurred chat as Telegram for iOS does; then the jump highlight is the band's main use.
- Keep the 1.5s fade for jumps and the 2s hold under reduced motion.
- Keyboard focus applies to hardware keyboards and, as an accessibility focus indicator, to switch control.

### TL-TML-024 Jump to bottom: counter and "Back to where you were"

Priority: P1

- Telegram's mobile apps have the same round down button with a counter, and it also goes back after a jump to a
  replied message (not in the research; check).
- Keep the 36px look but a 44pt or 48dp touch target, and use "Back to where you were" as the accessibility label while
  places are kept.

### TL-TML-025 Unread mentions button

Priority: P1

- Telegram's mobile apps stack the same @ button above the down button.
- Evaluate the user's push rules for each unread message with the room's mute rule left out, as the chat list does.
  matrix-rust-sdk has a push rule evaluator; check what its FFI exposes for this.
- Shift+Page Up applies to hardware keyboards only.

### TL-TML-026 Unread line and read marker while watching

Priority: P1

- "Focused and visible" is the app in the foreground with the chat on screen: `Lifecycle.State.RESUMED` and window focus
  on Android, `scenePhase == .active` with the chat view visible on iOS.
- On a phone, any touch or scroll is the activity that sends receipts. Whether simply having the chat open in the
  foreground counts as reading is an owner decision; Desktop says no.

### TL-TML-027 Escape in a room

Priority: Desktop-only. Its phone counterpart, the back gesture closing the in-room search before it leaves the

- Android's back gesture should close the search bar first, then leave the chat; it must not jump or mark read
  (TL-TML-028). A hardware keyboard's Escape on iPad or Android can follow Desktop.

### TL-TML-028 In-room message search bar

Priority: P1

- A search button in the chat header turns the header into a search field. Telegram's mobile apps step through results
  with up and down arrows and an "N of M" count in a bar at the bottom, and switch to a list; match that.
- Element X searches through matrix-sdk-search, a local encrypted index (its backfill goes back about three months),
  plus `Client::run_search_backfill`. Check whether it can filter to one room; the server's `/search` covers unencrypted
  rooms.
- Android's back gesture closes the search first and only then leaves the chat. Closing the search neither jumps the
  timeline nor marks the room read, as Desktop's first Escape doesn't (TL-TML-027).

### TL-TML-029 Open thread summary marked as selected

Priority: P2 (tablets only)

- On phones a thread opens full screen, so no summary is visible beside it; the selected look applies to tablets and
  iPad with the thread beside the chat.
- Element X keeps threads behind Labs (iOS `threadsEnabled` defaults to false); a port must turn them on. Telement
  Android does in code (`FeatureFlags.Threads`). matrix-rust-sdk (26.12.17) stores threads and their summaries either
  way; the setting takes thread messages out of the chat's timeline and unread counts, and makes opening the chat send
  receipts for its main timeline only. For the counts the SDK looks for receipts only among the messages outside threads
  (`RoomReadReceiptEventFilter`), so an unthreaded receipt on a thread message doesn't count, and clearing the cache
  doesn't help, as the server returns the same receipt. So Mark as read sends the unthreaded receipt, which covers the
  threads, and one for the main timeline (`Room.markMainTimelineAsRead`). Once the SDK has matched the main one, it
  keeps it in the room's info (`ReadReceipts.latest_active`), so it still counts after a restart, although a search of
  stored receipts would take the unthreaded one first. On a new sign-in the server sends both.

### TL-TML-030 Editing messages

Priority: P1 (the edit format is P0, and the SDK provides it)

- Telegram's mobile apps edit in the composer, with an "Edit message" bar above it, rather than inside the bubble, and
  so does Element X (not in the research; check). Do the same; the in-bubble editor is Desktop look.
- matrix-rust-sdk's timeline edits through the same `m.replace` format.
- The Up arrow edit applies to hardware keyboards; skip polls there too.
- An edit replaces all mentions, so Android adds the quoted sender of an edited reply again (`EditMentions`). The SDK's
  `make_replacement` puts them all in `m.new_content` and only those the original didn't mention at the top level. No
  request is made for the quoted sender: leaving the chat closes the timeline, and an edit that isn't in the SDK's send
  queue by then is lost. Element X's own fallback for an edited message that isn't in the timeline,
  `JoinedRoom.editMessage`, never runs, as the FFI's `Timeline.edit` goes through the room by itself.

### TL-TML-031 Chat wallpaper: drawing and placement

Priority: P1

- Element X has no wallpaper code (research). Telegram's mobile apps draw the same moving gradient, but their code is
  GPL-2.0 (research); rather than settle whether it may combine with Telement's AGPL-3.0, port Telement's own
  `gradient.ts` with the formula above.
- Paint the gradient into a 64x64 bitmap (`Bitmap` on Android, `CGContext` or a Core Image kernel on iOS) and scale it
  with filtering. Draw the pattern from the SVG, converted to a vector drawable or a PDF asset, with a soft light blend:
  `BlendMode.SOFT_LIGHT` needs Android 10 (API 29) while Element X supports Android 7, so older devices need a fallback
  such as a pre-blended bitmap; SwiftUI `.blendMode(.softLight)` on iOS.
- Keep the pattern still behind the scrolling list, and animate the step with the app's reduced motion check.
- Keep `NOTICE.md` and the GPL-3.0-or-later notice for the pattern in the app's licenses screen.

### TL-TML-032 Wallpaper readability: frosted pills and white bubbles

Priority: P1

- iOS: a material (`.ultraThinMaterial`, `UIVisualEffectView`) or a blurred snapshot; check
  `UIAccessibility.isReduceTransparencyEnabled` and draw opaque pills when it is on.
- Android: no view blurs what lies behind it; `RenderEffect.createBlurEffect` (Android 12, API 31) blurs a view's own
  content. As the wallpaper is a still layer behind the list, draw under each pill the part of the wallpaper behind
  it, blurred as CSS `blur(12px)` does (a 12px standard deviation) and saturated to 160%, then the pill's translucent
  fill; below API 31, draw the opaque pills.
  Android has no system Reduce transparency setting.
- Telegram's mobile apps draw service messages and dates on wallpapers the same way.

### TL-TML-033 Other timeline styling

Priority: P2

- Cursor rules don't apply to touch. The accent's step for gray (TL-FND-023) applies wherever accent text sits on a gray
  fill.

### TL-TML-034 Reply quotes in messages

Priority: P0 for the format and stripping old fallbacks; P1 for the look.

- matrix-rust-sdk's timeline resolves `in_reply_to` details and sends replies; check that it puts the quoted sender in
  `m.mentions` and sends no fallback.
- Telegram's mobile apps draw the same quote with a colored line and a tap that jumps to the original.
- Element X renders reply quotes (not in the research); restyle them to this spec.
- The Rust SDK drops the reference of a thread message with `is_falling_back: true` only in the thread's own timeline.
  Elsewhere, as in the pinned messages, Android reads the flag from the event's JSON (`RawMessageContent`), the original
  one, as an edit's JSON has the edit's relation.

### TL-TML-035 Link previews in messages

Priority: P1

- Element X iOS has previews off by default: encrypted rooms use a `LinkPreviewMode` that defaults to `.off`, and
  homeserver previews for unencrypted rooms are a developer option. Element X Android has none (issue #6844 is open).
- Keep upstream's privacy defaults: no previews in encrypted rooms unless the user turns them on, only bundled ones
  there by default, and honor the homeserver's capability.
- Telegram's mobile apps draw previews inside the bubble with a colored bar; follow Telement's card instead.

### TL-TML-036 Removed messages

Priority: P0 (applying and sending redactions; the SDK provides it)

- matrix-rust-sdk applies received redactions to timeline items and can redact from the timeline.
- Known Element bug, shared by Telement until a matrix-js-sdk fix: after a restart a room can show the activity dot
  when a thread reply was removed while the user was in the room. A Rust SDK port may not have it; check.

### TL-TML-037 Polls in bubbles

Priority: P1 (the poll event types are P0)

- Both Element X apps have polls (Android added radio and checkbox answers and fixed vote changing in December 2026; iOS
  has `CreatePollScreen` and `RoomPollsHistoryScreen`). Restyle them into the bubble.
- Check which event type names Element X sends; votes in the unstable and stable namespaces must count together.
