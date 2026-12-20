### TL-SET-001 User settings tab order

Priority: P1

- Phones: the tabs become the rows of the root Settings screen, in this order under the profile header (TL-SET-009);
  each row pushes a screen titled with the tab's name (SwiftUI `NavigationStack`, Compose Navigation). Tablets and
  unfolded foldables: list beside detail (SwiftUI `NavigationSplitView`, Material 3 `ListDetailPaneScaffold`), the
  closest match to the desktop dialog.
- Leave out or fold away on phones: Keyboard, shown only while a hardware keyboard is attached (TL-FND-049); Sidebar, as
  there is no space bar (TL-SET-018); most of Voice & video, which the system manages (TL-SET-020).
- Telegram for iOS and Android order their Settings root differently (account, notifications, privacy, data, appearance,
  language, stickers). Keep Telement's order so desktop and mobile match.
- The research didn't survey Element X's settings screens. A port built on Element X reorders its root Settings screen
  into this order and adds the rows Element X lacks.

### TL-SET-002 Settings dialog titles and tab focus

Priority: P2

- The title becomes each screen's navigation title: "Account" under the root "Settings"; in room settings, the room's
  name with the section's name (iOS: `navigationTitle` with the room's name in the back button or a subtitle; Android:
  `TopAppBar` title with the room's name as a subtitle).
- Screen readers already focus the new screen's title on a push. For hardware keyboards (iPad, Android with a
  keyboard), make the rows focusable and let Escape go back (`UIKeyCommand` or `.onKeyPress`; Compose `onKeyEvent`).
- Tooltips and hover fills don't apply to touch. In a tablet's split view, mark the selected section with the
  selection plate (accent fill, white text), as the chat list marks the open chat (TL-LST-005).

### TL-SET-003 Settings grouped like Telegram

Priority: P1

- iOS: a SwiftUI `Form` or `List` in the `.insetGrouped` style is this layout: a small header, a rounded card, a footer
  for help. Set the pane and card colors (`.scrollContentBackground(.hidden)` with the pane behind,
  `.listRowBackground` for the card) and remove row separators inside cards (`.listRowSeparator(.hidden)`) to match.
  Telegram for iOS groups its settings the same way.
- Android: Material 3 has no grouped list; draw each group as a `Surface` with a 12dp rounded shape in a `LazyColumn`,
  with a 13sp label above and help below. Telegram for Android uses full-width sections instead; follow Telement's
  cards so both platforms look alike.
- High contrast: outline the cards when the system asks for more contrast (iOS `colorSchemeContrast == .increased`;
  Android's high contrast text, or the app's high contrast theme).
- Sizes in px map 1:1 to pt and dp at the default text size; text sizes follow Dynamic Type and the font scale.

### TL-SET-004 Value rows and info rows

Priority: P1

- iOS: SwiftUI's `Picker` with the `.menu` style in a `Form` row is the native "label … value" row with a menu; the
  system draws an up-and-down chevron where Telement draws a down chevron. For long lists (language, time zone) push a
  list with a check on the chosen item and `.searchable`, as Telegram for iOS does for its own long lists.
- Android: a `ListItem` whose trailing value opens a `DropdownMenu` anchored at the row's end, or
  `ExposedDropdownMenuBox`; for long lists a full-screen list with a search field. Telegram for Android picks from
  dialogs with radio lists; prefer menus with a trailing check, as on desktop.
- Custom value: an inline numeric `TextField` (iOS `.keyboardType(.numberPad)`, Android `KeyboardType.Number`) with a
  Done action, and a Cancel action where Escape cancels on desktop.
- Info rows: iOS `LabeledContent`; Android a `ListItem` with trailing text. Offer copy both as a button and as a
  long-press context menu, then a short "Copied" toast (TL-FND-034).
- Screen readers read a value row as "label, value, button" and a disabled one as dimmed.

### TL-SET-005 Action rows and row buttons

Priority: P1

- iOS: `Button` rows in a `Form`, tinted with the accent; destructive ones with `role: .destructive`; rows that open a
  list are `NavigationLink`s with the system chevron; disclosures are `DisclosureGroup`s.
- Android: `ListItem`s with colored, semibold headline text; the ripple replaces the hover fill; a trailing chevron
  icon for navigation.
- Touch targets: keep rows at least 44pt on iOS and 48dp on Android.
- A row's Remove: keep the visible text button. iOS lists may add swipe-to-delete (`.swipeActions`) as a shortcut, but
  not instead of the button, which assistive technologies and discoverability need.
- Confirmations: iOS `alert` or `confirmationDialog` with a destructive button; Android `AlertDialog` with a red
  confirm button (TL-FND-037).

### TL-SET-006 Settings search

Priority: P2

- iOS: put the field at the top of the root Settings list (`.searchable`), where Telegram for iOS has its settings
  search. Show results as rows with the tab and group in secondary text; a tap pushes the tab, scrolls to the row
  (`ScrollViewReader.scrollTo(id, anchor: .center)`), tints it for 2s (no animation with Reduce Motion) and moves
  VoiceOver focus to its control (`AccessibilityFocusState`). Announce "No results" (`AccessibilityNotification`).
- Android: a search action in the Settings top app bar (Telegram for Android has one there) opening a `SearchBar`;
  scroll with `LazyListState.animateScrollToItem`, and announce "No results" through a polite live region.
- Desktop finds the row by its visible text; a port should give each index entry a stable id on its row instead, while
  keeping the same index, ranking, normalization and 50-result cap so that the same query finds the same settings.
- The narrow-window button mode has no mobile counterpart.
- The research didn't check whether Element X has a settings search.

### TL-SET-007 Settings render without layout shift

Priority: P2

- Keep the same rule: render settings from the SDK's cached state (own profile, capabilities, account management URL)
  and refresh in the background, without spinners that change the layout. Prefetch the account page URL and the
  capabilities after login.
- Keep each row's identity stable across the refresh (SwiftUI `id`, Compose `key`) so that updates don't animate rows
  in and out.

### TL-SET-008 Settings button opens Settings; Quick settings removed

Priority: P2

- Reach Settings in one step from the app's root. Telegram for Android has a bottom bar with Settings (research, section
  4); Telegram for iOS has long had a Settings tab in its bottom bar, but the research couldn't confirm that bar's
  current tabs (section 5).
- Don't add a quick settings sheet or a theme switcher outside Appearance.

### TL-SET-009 Account profile header

Priority: P1

- Keep the header at the top of the root Settings screen. Telegram for iOS centers a large photo over the name and
  username with Edit in the navigation bar; Telegram for Android uses a collapsing header with the photo. Either is
  fine on phones, as long as the photo, name, Matrix ID with copy, the photo menu and Sign out are there.
- Photo menu: iOS `Menu` or `confirmationDialog` with Take Photo, Choose Photo (`PhotosPicker`) and Remove; Android a
  bottom sheet with Camera, Photo Picker (`PickVisualMedia`) and Remove.
- Name editing: inline as on desktop, or a pushed Edit screen with Save and Cancel; keep the same rules (no change
  closes, a failure keeps the field with its error).
- Copy the Matrix ID from a button and from a long-press context menu.
- The research didn't survey Element X's profile screens.

### TL-SET-010 Email addresses, phone numbers and account deletion

Priority: P2

- On homeservers using next-generation auth (TL-SEC-001) these are managed on the account page; offer "Manage account"
  opening it in `ASWebAuthenticationSession` (iOS) or Custom Tabs (Android), and hide the groups the server's
  capabilities forbid, as desktop does.
- Where they are shown: the same rows, a Remove text button, and the same confirmation text (iOS `alert` with a
  destructive Remove; Android `AlertDialog`).
- Deactivate account: a red row at the end of the account screen, with the warning as its footer.
- The research didn't check whether Element X manages email addresses, phone numbers or deactivation in the app.

### TL-SET-011 Notifications tab: Off, Silent, On

Priority: P1

- Silent maps to a notification without sound (iOS: no `sound` on the `UNNotificationContent` the Notification Service
  Extension builds; Android: a silent notification channel), On to one with the default sound. The sound tweak in the
  rule's actions decides which.
- Write rules exactly as Element does, so Element Web and Telement Desktop show the same states. Element X presents
  notifications as defaults per chat type (all messages or mentions and keywords) instead of this grid (not confirmed in
  the research); a port may keep Element X's screen as long as what it writes matches.
- "Show message in desktop notification" maps to hiding message content in notifications (iOS: a generic body;
  Android: `VISIBILITY_PRIVATE` with a public version).
- Telegram's mobile apps group this as "Notifications and Sounds" with per-category switches and Exceptions.

### TL-SET-012 Rooms with their own notification setting

Priority: P1

- iOS: a `NavigationLink` row with the count as its value, pushing a list of rooms with a `Picker` (menu style) per
  room. Android: a `ListItem` with a trailing count and chevron, opening a screen of rooms with a dropdown per room.
- Keep rooms set back to Default listed until the screen closes.
- Telegram's mobile apps keep Exceptions per category (private chats, groups, channels) with "Add an exception";
  Telement has one list and no add button, as rooms get their level from their own menus.
- Element X's default notification settings may list chats with custom settings (not confirmed in the research); reuse
  that if it fits.

### TL-SET-013 Appearance tab

Priority: P1

- Theme: System, Light, Dark and High contrast as a segmented or card choice (iOS: follow `colorScheme` and Increase
  Contrast while System is on; Android: `isSystemInDarkTheme()` and the high contrast setting). Telegram's mobile apps
  show theme previews as tappable cards, close to Telement's pills and cards.
- Message layout: on phones offer bubbles as the default; whether Modern and IRC layouts are worth porting is a
  product call (the bubble layout is Telement's own and the wallpaper needs it). Element X's timelines draw message
  bubbles (research, section 1.4); the research doesn't say whether they offer any other layout.
- Image size: keep Default and Large as two cards if the timeline supports both.
- "Use a system font" and the bundled emoji font are desktop concerns; mobile uses the system fonts and emoji.

### TL-SET-014 Font size slider

Priority: P2

- Follow the system text size first (iOS Dynamic Type, Android font scale) and treat the slider as an in-app factor on
  top of it, stored per device. Telegram for iOS has a Text Size slider with a small and a large "A" and an option to
  use the system size; Telegram for Android has a message text size slider in Chat Settings.
- iOS `Slider` with `step`, `minimumValueLabel` and `maximumValueLabel`; Android Material 3 `Slider` with `steps`. Apply
  on release (`onEditingChanged` false; `onValueChangeFinished`), scaling only the preview while dragging.
- The 19 desktop steps are px of the web root size; on mobile use the same number of steps around the system size, or
  map 16px to the system's default.

### TL-SET-015 Chat wallpaper picker

Priority: P1

- A row "Chat wallpaper" with the chosen name as its value, pushing a grid of the six tiles (iOS `LazyVGrid`; Android
  `LazyVerticalGrid`), each previewing the wallpaper in the current theme; or the tiles inline in a horizontal scroller
  on the Appearance screen. Telegram's mobile apps push a wallpaper grid from Chat Settings or Appearance.
- Keep it a single-choice group for accessibility (iOS `.accessibilityAddTraits(.isSelected)` on the chosen tile;
  Android `Modifier.selectable` with `Role.RadioButton` inside `selectableGroup()`).
- Store it per device (iOS `UserDefaults`, Android DataStore) under the same name and values.
- The research found no wallpaper code in Element X (section 1.4; section 5 notes the search may have missed some).

### TL-SET-016 Custom and legacy themes removed

Priority: P1

- Offer only System, Light, Dark and High contrast. Read the same `theme` key when the port reads Element's account
  settings, and treat unknown values as light.
- Don't port custom themes.

### TL-SET-017 Settings › Stickers tab

Priority: P1

- A "Stickers" row on the root Settings screen pushing this screen. Reorder in edit mode with drag handles (iOS `List`
  with `.onMove` in `EditMode`; Android a reorderable `LazyColumn`), and offer Move up and Move down as accessibility
  actions (iOS `accessibilityAction(named:)`, Android `CustomAccessibilityAction`) in place of Alt and the arrows.
- Telegram's mobile apps reorder sticker sets the same way, and their "Suggest stickers by emoji" has three values (all
  sets, my sets, none); Telement keeps one switch.
- The account-import row is desktop-only (it needs the desktop media helper); the zip import can use the system file
  picker (iOS `fileImporter` with `.zip`; Android `OpenDocument`).
- matrix-rust-sdk's `set_image_pack_enabled_globally` may not write the legacy list or keep MSC4377 order (research,
  section 2); until that is confirmed, write both lists through `set_account_data` as TL-DAT-002 describes.
- Element X iOS lists a room's emoji and sticker packs and sends stickers from them, Element X Android has no
  image-pack code, and the research found no pack creation or editing in either app (research, section 1.4).

### TL-SET-018 Sidebar tab

Priority: P2

- Phones have no space bar. Element X shows spaces as a tab and a chat list filter (research, section 1.4). Map "Show
  all rooms" to whether the unfiltered chat list includes rooms that are in spaces, and "Rooms outside of a space" to a
  filter or space entry; read and write the same account settings so desktop and mobile agree.
- If none of this applies to the port's navigation, leave the screen out but keep the stored values untouched.

### TL-SET-019 Preferences tab

Priority: P2

- Language: prefer the system's per-app language (iOS: open the app's page in Settings; Android 13+:
  `LocaleManager` / `AppCompatDelegate.setApplicationLocales`). Telegram's mobile apps pick the language in the app; if
  the port does too, use a pushed searchable list with each language in its own name.
- Time zone: a pushed searchable list, "Browser default" becoming the device's time zone.
- Of the desktop toggles only content protection maps: Android `FLAG_SECURE` on the window; on iOS, hiding content in
  the app switcher snapshot and while the screen is captured (`UIScreen.isCaptured`). The others are Desktop-only.
- Spell check is the system keyboard's on mobile.
- The remaining groups are Element's settings; port those the mobile timeline and composer support.

### TL-SET-020 Voice & video tab

Priority: P2

- Phones route audio and pick cameras through the system (iOS `AVAudioSession` and the route picker; Android
  `AudioManager`/`CallAudioState`), so the device rows mostly don't apply. Keep the microphone's processing switches
  only if the port records voice and video messages itself and can honor them.
- Ask for microphone and camera permission at first use, with the explanation TL-MED-015 describes.

### TL-SET-021 Security & privacy tab

Priority: P1

- One "Privacy and security" screen, as Telegram's mobile apps have, holding Presence, Moderation and safety, Show
  media in timeline and Discovery, then Blocked (ignored) users as a pushed list with Unignore.
- Message search on mobile is the SDK's local index (research, sections 1.4 and 2); show its state and a reset here if
  the port has one.
- Integrations and the ban-list lab are desktop features unless the port has widgets (Element X has none; research,
  section 1.4).
- Write the same account data as Element so that privacy choices hold on every device.

### TL-SET-022 Help & about tab

Priority: P2

- An "About" screen with the version in Telement's numbering, the credits and the licenses of the mobile app's own
  dependencies (they differ from desktop's: generate them from the build), and no bug reporting.
- Updates come from the app stores, so there is no Check for update.
- Keep the access token behind a disclosure with its warning, or leave it to a developer screen; keep "Clear cache and
  reload" as a red row if the SDK can clear its caches.

### TL-SET-023 Room settings tabs

Priority: P1

- Room details on mobile (Element X has room details and member screens; the research didn't survey them) gain the same
  sections in the same order: the member's own Notifications and Show media first, then Security & privacy, Roles &
  permissions, Stickers and Advanced, each a pushed screen; Leave room as a red row at the end of the details.
- Roles: person rows with the role as a menu value (iOS `Picker` in `.menu` style; Android a dropdown), the same
  warnings before demoting oneself or promoting to one's own level, applied at once.
- Advanced: the room ID with copy (button and long-press), the version, and the upgrade as an accent row.
- Telegram's group settings list administrators with their titles and banned users ("Removed users") with who removed
  them, the same person-row pattern.

### TL-SET-024 Room addresses

Priority: P2

- On the room's Security & privacy screen, after who can join: addresses as rows with Remove, and the same
  confirmation text (iOS `alert` with a destructive Remove; Android `AlertDialog`).
- Update the directory toggle's availability live as the join rule changes.

### TL-SET-025 Space settings

Priority: P2

- Element X has space administration (research, section 1.4); give its space settings the same sections, the square
  avatar first, and Leave space as a red row at the end.
- Save and Cancel in the navigation bar (iOS) or top app bar (Android), enabled only while something changed.

### TL-SET-026 Removed settings and changed defaults

Priority: P1

- Don't show the removed switches; hard-code their fixed behavior (TL-FND-002).
- Read account settings from `im.vector.web.settings` with Telement's defaults for absent keys. matrix-rust-sdk can read
  and write any account data type (`account_data(type)`, `set_account_data(type, json)`), but its FFI can't watch custom
  types live (research, section 2): re-read the event on launch and on resume until the SDK can observe it.
- Map "forced off under reduced motion" to iOS `UIAccessibility.isReduceMotionEnabled` and Android's animator duration
  scale or "Remove animations" setting.
