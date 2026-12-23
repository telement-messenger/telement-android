### TL-ROM-001 Right panel shows one pane at a time

Priority: P1

- Phones have no room for a side pane. Each pane becomes a pushed screen from the chat header (Jetpack Compose
  navigation on Android, `NavigationStack` on iOS), and its pages push on top of it. The system back gesture (Android
  back, iOS edge swipe) replaces Escape and the header button's "go back to the pane".
- Telegram for iOS and Android open the chat's info page by tapping the header's title or avatar; Telegram for macOS
  shows the same info in a column beside the chat. Keep the header's buttons for Threads and Search where they fit, and
  put Room info behind a tap on the title, as Telegram does.
- Tablets in landscape (iPad, Android large screens) can keep the desktop model: a trailing column
  (`NavigationSplitView` on iOS, Compose's list-detail adaptive layout on Android) showing one pane at a time, toggled
  by the header buttons, with Escape on a hardware keyboard.
- Element X has, behind Labs, a thread list (Android `threads/list`, iOS `RoomThreadListScreen`, both off by default;
  see TL-ROM-004). It also has a room details screen and a member list (not in the research; check them before building
  on them).
- Accessibility: expose the open state of each header button (Android `stateDescription` or `Role.Tab` selection, iOS
  `accessibilityAddTraits(.isSelected)`), and move accessibility focus to the new screen's title, as Desktop moves
  keyboard focus.

### TL-ROM-002 Right panel cards

Priority: P2

- On phones these cards are full screens: use the platform's navigation bar for the title (iOS's inline title is already
  17pt semibold; on Android a `TopAppBar` with Telement's 17sp semibold title) and grouped lists (`List` with
  `.insetGrouped` on iOS, Compose `LazyColumn` with `ListItem` rows on Android), as Telegram's mobile info pages do.
- The second header becomes a pinned header in the list (iOS `.searchable` or a `safeAreaInset` bar, Compose
  `stickyHeader`).
- Keep the encryption badge hidden until both states are known, on every platform.
- Touch rows need 44pt (iOS) and 48dp (Android) targets; keep the inset highlight shape for pressed rows.

### TL-ROM-003 People pane

Priority: P1

- Element X has a room member list screen (not in the research); restyle it rather than rebuild it. Use a lazy list
  (`LazyColumn`, SwiftUI `List`) with the joined members, then the invited ones under a thin line rather than a section
  title.
- The search field becomes the screen's search bar (iOS `.searchable`, Android a `SearchBar` pinned under the top bar),
  shown from 20 people. Telegram's mobile group info shows members in the info page itself with "Add members" first; a
  port may put People inside the info screen on phones, keeping "People (N)" as its heading.
- Count with the matrix-rust-sdk room's joined and invited member counts plus pending third-party invites read from room
  state, so the number is right before the member list loads.

### TL-ROM-004 Threads pane and popup

Priority: P1

- Element X has thread timelines and a room thread list on both platforms, but behind Labs and off by default (Android
  `feature.thread_timeline`, iOS `threadsEnabled`). A Telement port must turn threads on for everyone, or users lose
  replies that other clients send in threads.
- matrix-rust-sdk offers `TimelineFocus::Thread`, `ThreadListService` and MSC4306 thread subscriptions.
- Android marks unread threads from the loaded thread list and the user's receipts (`UnreadThreads`): the latest message
  is someone else's and no receipt is on it or was sent after it. A receipt for the thread and one for the whole room
  both count, as in Desktop's `hasUserReadEvent`. The SDK reports no receipts as they come, so the ones on the device
  are read again every 3 seconds while the chat is in front and a thread is unread, and a thread gets its dot only at
  the second look. That hides the dot of a thread that was read a moment ago.
- On touch screens the empty-state text becomes "Long-press a message and choose “Reply in thread”." (iOS may say
  "Touch and hold"). The same applies to TL-ROM-007.
- The thread list's right-click menu becomes a long-press menu (Compose `DropdownMenu` or a bottom sheet; SwiftUI
  `contextMenu`).
- Telegram has no threads in ordinary groups; its nearest UI is the replies view of channel comments and forum topics.
  Keep Element's threads and draw the thread view as Desktop does: the room's own message layout (bubbles by default),
  the chat wallpaper behind it, and the room composer with its record button, so a thread looks like a chat of its own,
  as Telegram's comment view does.
- Use a segmented filter (iOS `Picker` with `.segmented`, Android `FilterChip` row) for All and My threads.

### TL-ROM-005 Room header buttons

Priority: P1

- A phone's navigation bar fits two or three actions. Telegram for iOS shows the avatar at the end and the name in the
  middle, with calls and search in the info page and the "…" menu; Telegram for Android shows call and "⋮" actions.
  Proposal (open question): the title and avatar open Room info; the bar shows the call button and an overflow menu with
  Search, Threads and People.
- Use `toolbar` items on iOS and `TopAppBar` actions on Android, with 24dp/pt outline icons and the accent for an active
  state.
- Name every icon button (`contentDescription`, `accessibilityLabel`), including the disabled reason, which Android can
  announce through `stateDescription` and iOS through `accessibilityHint`.
- Document picture-in-picture is a browser API; on mobile, use the platform's picture-in-picture for calls (Android
  `PictureInPictureParams`, iOS `AVPictureInPictureController`); check how Element X shows Element Call in
  picture-in-picture.

### TL-ROM-006 Room header encryption status

Priority: P1

- Put the icons after the title in the navigation bar (a custom `principal` toolbar item on iOS, the `TopAppBar` title
  slot on Android), 16pt/dp, with accessibility labels that read the tooltip text.
- Element X shows encryption and verification in room details and on messages (not in the research); a Telement port
  should add the header icons, since its composer shows none either.
- Long-pressing or tapping an icon can show the tooltip text as a short toast or popover, since touch has no hover.

### TL-ROM-007 Pinned messages banner and card

Priority: P1

- Telegram for iOS and Android have the same model (not in the research): a pinned bar under the chat header whose tap
  jumps to the pin and moves to the previous one, a list button that opens all pins, and "Unpin All Messages" as a bar
  at the bottom of that list. Follow it closely.
- Element X has a pinned messages banner and list (not in the research; check its current state).
- On touch screens the empty-state text says "Long-press a message and choose “Pin” to add it here.".
- The docked Unpin all row should match the height of the mobile composer bar beside it and respect the bottom safe
  area.
- Map the confirmation to a native alert (`AlertDialog`, SwiftUI `.alert`/`confirmationDialog`) with Cancel and a
  destructive "Unpin all".

### TL-ROM-008 Space panel

Priority: P1

- Element X shipped spaces: a Spaces tab with discovery, creating spaces, admin management and a space filter in the
  chat list (research §1.4).
- Telegram's mobile apps show folders as tabs over the chat list (Telegram for Android moved its main navigation to a
  bottom bar in February 2026); only desktop offers the sidebar. A phone port should show spaces as a horizontal tab strip or filter over
  the chat list, with the selected one in the selection color and its badge inverted. Open question.
- Tablets can keep a narrow space rail (Compose `NavigationRail`, iPad sidebar).
- On touch, open a space on tap; the "…" menu becomes a long-press menu.
- Counters on tabs should keep a fixed size, as here, even with large Dynamic Type or font scale, or the strip
  overflows.

### TL-ROM-009 Space info

Priority: P2

- On phones, Space info is the space's details screen, reached from the space's long-press menu or a tap on its header.
  Element X has space administration screens to restyle.
- Keep the menu order above, with Space info right under Space home.

### TL-ROM-010 Empty space home

Priority: P2

- Use the same empty state on the space's screen, with full-width buttons on phones. SwiftUI's `ContentUnavailableView`
  and a Compose column with an icon tile, title and buttons map directly.
- Element X lets admins manage spaces (research §1.4); whether it has an "add existing room" flow to reuse for the two
  buttons is not in the research.

### TL-ROM-011 Create a space as a popover

Priority: P2

- A popover beside a sidebar button has no phone equivalent: present the two steps as a sheet (iOS `.sheet` with a
  `NavigationStack` for the back step and medium/large detents; Android `ModalBottomSheet` or a full-screen dialog).
  Swipe down or the system back closes it, matching Escape.
- Element X can create spaces; restyle its flow with the Public/Private cards and the 15pt/sp semibold titles.
- Telegram's nearest flow is "New Channel"/"New Group" from the compose menu.

### TL-ROM-012 Explore rooms

Priority: P2

- On phones Explore rooms is a full-screen search (the chat list search's public rooms results, TL-LST-020). Use the
  same two-line rows with 36pt/dp avatars and the alias only when present.
- Element X has room directory search (not in the research; check it); restyle its rows.
- Server choice can live in a menu in the navigation bar.

### TL-ROM-013 Search dialog (Ctrl/Cmd+K)

Priority: P2

- Phones have no quick switcher; the chat list's search (TL-LST-019, TL-LST-020) covers it. Telegram's mobile search
  shows a sideways-scrolling row of frequent chats above the results, which matches this dialog's recently viewed strip;
  reuse the same strip there.
- With a hardware keyboard (iPad, Android tablets and Chromebooks), register Cmd/Ctrl+K to focus the chat list search
  (`UIKeyCommand` or SwiftUI `.keyboardShortcut`, Compose `onKeyEvent`).
- Element X's global search uses a local index (TL-LST-022); its room results need the long-press room menu of
  TL-LST-014.

### TL-ROM-014 Forward and New message dialogs

Priority: P1

- Telegram's mobile Forward is a sheet listing chats with a search bar; tapping a chat selects it and a send button
  appears, with multi-select. Map the Forward dialog to that sheet (`ModalBottomSheet`, SwiftUI `.sheet` with detents),
  tap to select and a paper-plane send button.
- Element X can forward messages (the research confirms forwarding media from Android's viewer, #5622) and start chats
  (not in the research); restyle its pickers with 52pt/dp rows and 36pt/dp avatars.
- The preview stays non-interactive.
- "New message" should open from the chat list's compose button, as in Telegram ("New Message" on iOS).
- The FFI forwards a message from its typed fields only, so Android adds the rest of the event's JSON
  (`ForwardedMessage`, `sendWithExtraContent`). The SDK merges in only what it doesn't write itself, inside `info` too.
  An edit that isn't sent yet isn't in that JSON. The mentions are read from the text again, as on Desktop
  (`TextMentions`).

### TL-ROM-015 Report dialogs

Priority: P2

- Use a form screen or sheet with a multi-line text field and a `Toggle`/`Switch` row; Telegram's report flow uses a
  reason list and a comment field.
- Element X has report content and report room flows (not in the research); restyle them to this order.

### TL-ROM-016 Poll history dialog

Priority: P2

- iOS Element X has `RoomPollsHistoryScreen`; restyle it with a segmented control or chips for Active and Past.
- On phones the dialog is a pushed screen from Room info.

### TL-ROM-017 Leave dialogs

Priority: P2

- Use the native destructive confirmation (iOS `confirmationDialog` or `.alert` with a `.destructive` button; Android
  `AlertDialog` with the error color for the confirm button), titled "Leave <name>?".
- Telegram's mobile apps confirm with "Leave group"/"Delete and leave" in red; keep Element's wording and warnings.

### TL-ROM-018 Widgets and Element Call

Priority: P1

- Element X embeds Element Call (0.30.2 in both apps); Android loads it from its app assets at
  `https://appassets.androidplatform.net/element-call/index.html`. Native MatrixRTC calls are experimental behind Labs.
  A port should keep the embedded Element Call and make sure it passes no analytics, Sentry or rageshake settings:
  Element X Android reads Element Call's from environment variables or `local.properties`
  (`features/call/impl/build.gradle.kts`), so remove them rather than leave them unset (TL-DAT-019). Where iOS keeps
  its analytics and Sentry settings is not in the research (its fork guide skips them; its runtime settings are in
  `AppSettings.swift`); check before forking.
- Refuse the `org.matrix.rageshake_request` capabilities in the port's widget driver for Element Call (on Android,
  TL-DAT-019 says where).
- Element X has no general widgets; room widgets and the permission prompt are Desktop-only until a port adds them.
- Element Call doesn't interoperate with Element Classic's Jitsi calls; Jitsi conferences stay Desktop-only.
- Ringing and in-call integration: iOS CallKit and Android `ConnectionService`/Telecom, as Element X does (check its
  current state).

### TL-ROM-019 Presence and custom status

Priority: P1

- matrix-rust-sdk: check that the port can read and write the two extended profile fields and receive their MSC4429
  updates (not in the research); if the FFI lacks them, they need SDK work or raw requests.
- Telegram's mobile apps show "online" or "last seen" under a chat's title and an emoji status next to the name (for
  Premium users); Telement shows the custom status after the name and no "last seen", as Desktop does.
- The status's emoji picker should be the composer's (TL-CMP-007), so the history is shared.

### TL-ROM-020 Room creation dialogs

Priority: P1

- Element X has create-room flows on both platforms (not in the research); restyle them as a form screen with grouped
  sections and an "Advanced" disclosure (`DisclosureGroup` on iOS, an expandable row on Android).
- Telegram's mobile "New Group" asks for members first, then the name and photo. Keep Element's order (name, topic,
  privacy, then invite).
- The new room intro is a timeline header; keep it aligned with the bubble column.

### TL-ROM-021 Polls

Priority: P0

- Both Element X apps have polls (Android fixed changing votes and added radio and checkbox answers; iOS has
  `CreatePollScreen` and `RoomPollsHistoryScreen`). Check which event names they write; a port must read both the
  unstable and stable names and keep writing names Element Web reads.
- Restyle Element X's poll bubble after this entry; Telegram's mobile polls are close (radio rows, then bars after
  voting).
- Start polls from the attachment sheet, not in threads, as here.

### TL-ROM-022 Location and live location

Priority: P0

- Mobile is where location sharing matters: offer it in the attachment sheet, with the platform's location permission
  (Android `ACCESS_FINE_LOCATION`, and background location for live sharing with a foreground service; iOS
  `NSLocationWhenInUseUsageDescription`, and "Always" or background updates for live sharing).
- Element X shares live location on both platforms (Android #6741, iOS's flag removed in #5498), blocks it inside
  threads, and uses MapLibre with a MapTiler key from its build config. A port needs its own tile key or must rely on
  the homeserver's tile server, as Desktop does; Element X Android can't do the latter, as it doesn't read
  `m.tile_server` and hides location sharing without a key (TL-FND-009).
- Check which event names Element X writes for beacons; a port must read both unstable and stable names.
- Android sends the user's own position through `sendWithExtraContent` (`OwnLocation`), as the FFI's `sendLocation`
  takes neither the time nor mentions. A pin has to go through `sendLocation`: the FFI builds a location's content only
  as the sender's own.
- Keep Element's three live share durations (15 minutes, 1 hour, 8 hours), which Telegram's mobile apps have long
  offered (not in the research; check whether current Telegram also offers an open-ended share).
- The live location viewer needs the same pieces on a phone: one map with every live share in the room, a list of
  sharers, and the user's own status with Stop. A bottom sheet over a full-screen map fits the list, much as Telegram's
  mobile apps list live sharers under the map with avatar, name and "updated … ago" (not in the research). Whether
  Element X shows a viewer for several sharers is not in the research; check before reusing its screen.
- Draw sharer avatars and the live location icon at their full size, 32, with the 2px purple live ring, letter avatars
  included, and keep row layouts from shrinking them: the Desktop bug was a flex basis of 0 around an avatar or icon
  that clips its content (a Compose `weight` or a SwiftUI frame without a fixed size can do the same). Draw a photo
  inside the ring, 28 across and centered, not under it.

### TL-ROM-023 Legacy calls and call cards

Priority: P2

- Element X has no legacy one-to-one VoIP (not in the research; Element's mobile calls are Element Call). A port only
  needs to render legacy call events as cards in the timeline (read-only, with "Call back" starting an Element Call or
  hidden).
- Ringing for Element Call on mobile goes through push and CallKit or Android's Telecom framework, not a toast.

### TL-ROM-024 Share and invite warning dialogs

Priority: P2

- On mobile, use the system share sheet (`ShareLink`/`UIActivityViewController` on iOS, `Intent.ACTION_SEND` chooser on
  Android) for the link, with Copy link as one of its actions, plus the QR code where Element X shows one.
- The invite warning maps to a native alert with the same three choices.
