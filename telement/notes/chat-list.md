### TL-LST-001 Flat chat list without sections

Priority: P1

- Build one flat list on the SDK's room list. Element X's list is already flat with filter chips (research §1.4).
- When pinning or marking low priority through matrix-rust-sdk (`set_is_favourite`, `set_is_low_priority`), check that
  the SDK touches only those two tags.

### TL-LST-002 Primary filters

Priority: P1

- Element X Android has Unread, People, Rooms, Favourites and Invites; Element X iOS is similar, with Low priority and
  Mentions behind flags that default off (research §1.4). Telement drops Favourites, adds Mentions and Low priority,
  and keeps the order above.
- Use one horizontally scrolling row of chips (Compose `FilterChip` in a `LazyRow`; SwiftUI buttons in a horizontal
  `ScrollView`). The expand chevron answers a narrow desktop panel; drop it on phones.
- matrix-rust-sdk's room list has favourite and low priority filters (research §2). Its filter kinds are believed to
  also include unread, invites and a people or group category (not in the research; check the FFI in use). Compute
  Mentions from the room's unread mention count if the SDK has no such filter.
- Telegram's mobile apps show user-made folders as tabs at the top of the chat list (research §4). Telement's filters
  are fixed, not folders: keep chips.
- Keep touch targets at least 48dp / 44pt around the 28px chips. Persist the active filter per device (DataStore,
  `UserDefaults`).

### TL-LST-003 Empty filter offers Clear filters

Priority: P2

- iOS: `ContentUnavailableView` (iOS 17+, within Element X's iOS 18 floor) with the same icon, text and button. Android:
  a centered Compose column.

### TL-LST-004 Chat row layout (Telegram for macOS)

Priority: P1

- Android: rows in a Compose `LazyColumn`; iOS: SwiftUI `List` rows or a `UICollectionView` list. Scale with the system
  font size (Dynamic Type, Android font scale), as the desktop plate grows with the font.
- On phones a chat opens full screen, so the row needs pressed and focused states but no lasting selection (TL-LST-005).
  Open question: the inset plate or a full-width press highlight on phones.
- Keep the 72 / 48 proportions in dp and pt unless the owner picks Telegram's mobile metrics; the 72 row already meets
  the 48dp / 44pt touch minimum.
- Announce the same sentence with TalkBack and VoiceOver, add "Pinned" as an accessibility value, and expose the row's
  menu actions as accessibility custom actions, since there is no hover button.

### TL-LST-005 Selected chat as a solid plate

Priority: P2

- Phones have no lasting selection. Use the plate where a list and a chat show side by side: tablets and foldables
  (Compose `ListDetailPaneScaffold`, SwiftUI `NavigationSplitView`), and, if the owner wants the same look, for the
  selected space or filter.

### TL-LST-006 Chat list preview text

Priority: P1

- Build the text from the SDK's latest event with the same rules. The sticker emoji and the circle flag are custom
  content fields, so read the raw content (research §2: `latest_json()` gives an event's full JSON on timeline items;
  check what the room list's latest event exposes).
- Telegram for iOS puts a group message's author on its own line above the text; Telegram for macOS and Android write
  "Name:" inline. Telement keeps the inline form on both mobile platforms.

### TL-LST-007 Typing shown in chat rows

Priority: P2

- Subscribe to the room's typing users through matrix-rust-sdk's typing notification stream rather than the timeline.
- Telegram's mobile apps animate the typing indicator in the chat list; an animation is optional polish and must stop
  under reduced motion (TL-FND-053).

### TL-LST-008 Drafts shown in the chat list

Priority: P1

- Use matrix-rust-sdk's per-room composer drafts (`save_composer_draft`, `load_composer_draft`, `clear_composer_draft`,
  research §2) with the same rules: main timeline only, text required.
- Drafts don't move between desktop and mobile, as on desktop between devices.
- Telegram's mobile apps show the same red "Draft:".

### TL-LST-009 Sent and read checks on the user's last message

Priority: P1

- Take the send state from the SDK's local echo of the latest event and the read state from the room's read receipts for
  that event.
- The same checks show in the user's own bubbles (TL-TML-007); share one icon set.
- Telegram for iOS and Android show the same clock, check and double check before the time.

### TL-LST-010 Chat list time format

Priority: P1

- Format with the platform: Android `java.time` with `DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)` and the
  12/24-hour choice; iOS `Date.FormatStyle` (`.dateTime.weekday(.abbreviated)`, `.numeric` date). Open question: apply
  the account's `showTwelveHourTimestamps` when set, else the system's 12/24-hour choice.
- With native sliding sync (MSC4186, which Element X requires, research §1.2) the time is the server's bump stamp,
  which desktop also prefers when present. Schedule one refresh at the next local midnight, as desktop does.

### TL-LST-011 Pinned chats (Element favourites renamed)

Priority: P1

- matrix-rust-sdk: `set_is_favourite` and `set_is_low_priority`, with matching room list filters (research §2). The
  SDK's sorters are not known to put favourites first (not in the research); if they don't, sort pinned first in the
  client or add a sorter to the SDK.
- Telegram's mobile apps pin a chat by holding it and choosing "Pin" (research §4); Telegram for iOS also offers Pin as
  a swipe action. Telegram lets the user reorder pinned chats by dragging; Telement doesn't, as the tag's order is
  ignored.

### TL-LST-012 Muted chats keep a gray unread counter

Priority: P1

- matrix-rust-sdk computes unread message and mention counts in the client from read receipts; check whether they
  include muted rooms and match the rules above before using them. Otherwise count from the timeline as desktop does.
- To find the @, evaluate the user's push rules without the room's mute rule (Ruma's push rule evaluation can do this on
  a copy of the ruleset).
- Telegram for iOS and Android draw a muted chat's counter gray too.

### TL-LST-013 Unread badges and counters

Priority: P1

- Compose `Badge` and SwiftUI views styled to these specs. Scale the counter with the font size in the list, not in the
  space or folder switcher.
- Telegram for iOS and Android use the same accent counter, gray muted counter and @ badge.

### TL-LST-014 Room row menus and Notifications submenu

Priority: P1

- Long press opens the same actions in the same order: iOS `.contextMenu` (Telegram for iOS shows a preview of the chat
  above its menu), Android a dropdown or bottom sheet. Telegram for Android instead selects the chat on long press and
  shows actions in the toolbar. Open question: which of the two on Android.
- The Notifications submenu becomes a nested menu (iOS `Menu` inside the context menu) or a second sheet, with a check
  on the current level.
- Swipe actions are Telegram's on mobile: "Swipe a chat to archive it"; Telegram for Android lets the user choose the
  swipe among Pin, Read, Archive, Mute, Delete and Change Folder (research §4). Telement has no archive; sensible
  swipes are Mark as read or unread, Pin, and Mute (open question).
- matrix-rust-sdk has `set_unread_flag` and `mark_as_read` (research §2) and notification settings for room levels;
  check that they write the same tags, `m.marked_unread` and push rules as above.

### TL-LST-015 Connection status in the chat list title

Priority: P1

- Map matrix-rust-sdk's sync service and room list service states: setting up, recovering or catching up give
  "Updating…"; offline or error give "Waiting for network…". Check the state names in the FFI in use.
- Put the status in the navigation bar's title (Compose `TopAppBar`, SwiftUI `navigationTitle` with a custom principal
  item). Telegram for iOS and Android show it there too, and also have a "Connecting…" state, which Telement folds
  into "Updating…".

### TL-LST-016 Toasts dock inside the chat list

Priority: P2

- Show prompts such as verification and backup as a card at the top of the chat list (a header item in the `LazyColumn`
  or `List`), where Telegram's mobile apps show their suggestions.
- Incoming calls on phones belong to the system call screen (CallKit on iOS, the Android telecom framework), with the
  in-list card as a fallback; desktop update toasts have no mobile counterpart (TL-NTF-006).

### TL-LST-017 Chats open on pointer down

Priority: Desktop-only

- Tap opens on release, so a touch that starts a scroll doesn't open the chat. With a mouse or trackpad on iPad and
  Android tablets, opening on press can follow desktop.

### TL-LST-018 Chat list header: New message, sort and compose

Priority: P1

- The header becomes the app bar: the title (or the sync status, TL-LST-015), the sort menu and compose. Telegram for
  iOS puts compose at the top end of the bar; Telegram for Android uses a floating pencil button. Either works; the
  first item stays "New message".
- Open question: whether Dial pad and Explore rooms move into the compose menu on phones.

### TL-LST-019 Chat list search: field and entry points

Priority: P1

- A search field at the top of the chat list (SwiftUI `.searchable`, Compose Material 3 `SearchBar`). Telegram for iOS
  keeps it under the title, revealed by pulling the list down; Telegram for Android opens it from a magnifier in the
  toolbar.
- Register Cmd/Ctrl+Shift+F (and Cmd/Ctrl+F with no chat open) for hardware keyboards (`UIKeyCommand` or SwiftUI
  `.keyboardShortcut`, Android `onKeyEvent`).
- On touch, the keyboard's Search key opens the first result, and Back or Cancel closes the search.

### TL-LST-020 Chat list search: results and sources

Priority: P1

- Chats: filter the SDK's room list by name locally. People: matrix-rust-sdk's user directory search. Public rooms: the
  SDK's room directory search. Messages: Element X searches a local index (research §1.4); see TL-LST-022 for the
  server part.
- `im.vector.web.settings` and `im.vector.setting.breadcrumbs` are custom account data: the FFI can read and write them
  but can't watch them live (research §2), so read them again when the search opens. Write the whole
  `im.vector.web.settings` object back with unknown keys kept.
- Telegram's mobile search also starts with a strip of frequent chats and a "Recent" list with Clear, and has media tabs
  that Telement leaves out.

### TL-LST-021 Type to search from the chat list

Priority: P2

- Only with hardware keyboards (iPad, Android tablets and Chromebooks); touch keyboards don't show while the list has
  focus.

### TL-LST-022 Encrypted-chat message search needs a local index

Priority: P1

- Element X searches all chats through matrix-sdk-search, a local, encrypted, tantivy-based index. Element X Android
  says "Only messages received while enabled are indexed", and the SDK's backfill goes back about 3 months (research
  §1.4, §2). Use the same index and merge in the server's results for unencrypted chats.
- Reword the notice for mobile, for example to say that encrypted messages are found from the time indexing started.
  Open question: the exact text.

### TL-LST-023 Sticker pack rooms are not chats

Priority: P0

- matrix-rust-sdk's room list filters have no room-type filter, and joined rooms' `RoomInfo` exposes only `is_space`
  (research §2). So Telement reads the create event from the SDK's store, once per room and session, before a room's
  summary is shown (`ImagePackRoomTypes` in `libraries/matrix/impl`), and flags the room as `RoomInfo.isImagePackRoom`.
  Sliding sync always asks for `m.room.create`, and invites carry it as stripped state; a room without it is a chat.
  A room that has just arrived in a sync is listed before the SDK saves its state, so a new pack room can show without a
  name for a moment. It isn't held back, as that could hide a chat whose create event never comes.
- `RoomListFactory` leaves flagged rooms out of every room list after the SDK's updates are applied, as those address
  the rooms of the SDK's own list by index, and out of the number of rooms that decides whether the chat list is empty.
  So every picker built on `RoomListService` leaves them out too.
- A space's rooms carry the type the server gives (`SpaceRoom.roomType`), so `RustSpaceRoomList` and
  `RustLeaveSpaceHandle` also leave out pack rooms the user hasn't joined. The space's room count stays the server's.
- `RustNotificationService` answers `EventFilteredOut` for every pushed event of a pack room without fetching it, so
  messages, invites, calls and the fallback for undecryptable events never notify or ring. For a room this device hasn't
  synced yet, it reads the create event from the notification client's own store (`NotificationClient.getRoom`) once
  that client has fetched the event, with no request of its own.
- Apply the same exclusion to every room picker the port has (share, forward, mentions, space management) and to the
  launcher badge count.

### TL-LST-024 Chat list panel layout and order

Priority: P1

- Phones: the chat list is the root screen: search field, app bar with title or sync status, filter chips, prompt cards,
  then the list, with the "Unread messages" pill over the list's bottom.
- The desktop space bar needs a mobile home: Element X has a Spaces tab and a space filter in the chat list (research
  §1.4); Telegram shows folders as tabs at the top of the chat list on all platforms, and Telegram for Android moved to
  a bottom bar in 2026 (research §4). Which to follow is an open question; TL-ROM-008 holds the space bar's own rules.
- Tablets in landscape can keep the desktop arrangement: space switcher, chat list and chat side by side.

### TL-LST-025 Sort orders

Priority: P1

- matrix-rust-sdk's room list is believed to sort by recency and name only (not in the research; check the FFI in use).
  Pinned-first, the low priority and muted ranks, and Unread first would then need sorting in the client or new sorters
  in the SDK.
- Recency on mobile is the sliding sync bump stamp (research §1.2), so which events move a chat follows the server's
  bump event types; desktop on classic sync uses its own rule (TL-LST-010).

### TL-LST-026 Avatar decorations on chat rows

Priority: P2

- Draw the mark as an overlay with a cut-out mask: Compose `Modifier.drawWithContent` with `BlendMode.Clear`, or a
  SwiftUI `.mask` / `.reverseMask`. Telegram's mobile apps cut their online dot out of the avatar the same way.
- Presence comes from matrix-rust-sdk where the server shares it; many servers turn presence off, so the dot may never
  show.
