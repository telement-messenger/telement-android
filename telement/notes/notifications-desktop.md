### TL-NTF-001 Notifications for Telement content

Priority: P1

- On phones, notifications arrive by push while the app is in the background or not running (TL-NTF-016). In the
  foreground, follow Desktop's rules: nothing for the chat on screen, the usual notification for other chats.
- Build the text where the push lands: the iOS Notification Service Extension and the Android push receiver, with the
  SDK's notification client giving the decrypted event. Apply the same title and body rules there, including the
  circle flag: ruma reads only `org.interferolog.circle`, so also read `m.circle` from the raw JSON (research §2).
- Android: `NotificationData.rawEvent` is the event's JSON as it arrived, decrypted (`NotificationItem.raw_event`), from
  which `NotificationText` names stickers, round video messages and verification requests. Upstream showed no
  notification for a sticker at all. Other text comes from it too: the SDK's sanitizer keeps `data-mx-spoiler` on
  `span` only, and the SDK gives no HTML for unknown message types. The SDK strips the reply fallback from text,
  notices and emotes that reply outside a thread, any `> ` lines at the start included, so `NotificationText` takes the
  plain body from the JSON and strips only a real fallback.
- Android closes what was read elsewhere only by the user's read receipts (`ReadNotifications`), and only once the sync
  has answered (`RoomListService.State.Running`). A room's unread counts of zero prove nothing: they leave out threads
  and are zero before a message is synced, and nothing in the bindings says which messages are. Neither does the
  server's `counts.unread`, as a delayed push may come after a newer message. A receipt covers a message when it is on
  it or on a later one, by the notification's order and the time, or by the time alone when that one isn't shown. By
  time, unread notifications or mentions in the room keep its messages, as a bridge can deliver old ones late. An
  invite's notification closes when the room is joined; any other membership may be from before the invite, unless this
  device has synced since it was shown.
- Android decides in one place whether the device is silenced (`DeviceSilence`): MSC3890's account data, which another
  session or its own switch has written last. Turned off by its own switch it has no pusher (TL-NTF-016), so that part
  only covers a push that was already on its way, or a pusher that couldn't be removed. Silenced by another session it
  keeps the pusher, and asks the homeserver whether the silence still holds before it drops a message.
  `NotificationResultProcessor` drops all but incoming calls, and a missed call leaves a silent notification
  (`DefaultOnMissedCallNotificationHandler`), where Desktop shows nothing. Element X's channel for calls that don't ring
  vibrates and makes the default sound, so these calls have their own (`getChannelForSilencedCall`), of high importance,
  or the system wouldn't show an incoming call over other apps. Android 7 has no channels: there
  `RingingCallNotificationCreator` leaves out the sound. `setSilent` isn't used, as it also stops the system from
  popping up the notification. When the room's call state takes more than 3 seconds to sync, Element X shows a message,
  "Incoming call", instead of the call; a silenced device shows it silently.
- Android: `is_silenced` is the one truth of the notification switch, but the synced copy can be older than the last tap
  on the phone. So a tap is kept with the switch (`NotificationSwitch`, in the push store) and counts until the
  homeserver has it and the synced copy has caught up. The copy alone never ends it, not even when it agrees: it can be
  from before an "off" that the "on" undid, and the phone would stay silent. For the same reason a tap is always
  written, also when the homeserver already seems to have it. `SharedNotificationSwitch` tells a tap when the sync has
  started again, and turns the switch and the pusher on when another session did.
- Android: a chat's threads share its notification, so each message in it carries its thread's ID
  (`DefaultNotificationCreator.MESSAGE_THREAD_ID`). `ShownMessages` takes out the ones that were read or deleted, and
  `ChatNotificationTarget` sets again what a tap, a reply and Mark as read act on. `Timeline.markAsRead` goes only up to
  what the timeline has, and a push shows its message before the next sync, which comes at most once a minute. So Mark
  as read also sends receipts on the newest and the last shown message of each timeline when they aren't loaded. Such a
  message can also be older than what is loaded, or an edit, and some homeservers let a receipt go back, so all of them
  go out in the order of the messages' times. Notifications are read from the
  system and posted again, so both ways of changing one run under the account's lock. A tap closes the notification only
  when it opens all its messages. `MessagingStyle` keeps 25 messages, so each timeline's newest is the last to go. An
  update moves the notification to the channel of the messages it adds, as Element X left a mention silent in a silent
  chat.
- Android: the general notification ("You have new messages") stays Element X's, one per account, but remembers its
  events (`GeneralEvent`), the newest 500 of them, and only counts older ones. One leaves it once its own notification
  can be shown or a receipt is on it. The chat list closes it, and an open chat takes its own messages out. Deleted ones
  aren't looked for: it shows no text, and with an app PIN it holds every message, so each look would fetch them all
  again.
- iOS: `UNMutableNotificationContent` with `threadIdentifier` set to the room ID so each chat's notifications group,
  and a communication notification (donate an `INSendMessageIntent` in the extension) to show the sender's avatar as
  Desktop's icon does. Android: `NotificationCompat.MessagingStyle` with a `Person` per sender (avatar as its icon),
  one notification per room, a group summary, and conversation shortcuts so chats show in the conversations section.
- Android: a group's summary closes all of its notifications when it is cancelled, so it is only ever cancelled once it
  is alone. Element X cancelled it whenever a push brought nothing but an event that can't be shown. With an app PIN
  that also hid what was shown before the PIN was set; the general notification takes those messages and invites over
  now.
- Android: a chat counts as seen only while the main screen shows it (`AppNavigationState.isInForeground`, set by
  `MainActivity`) and the app is unlocked. Element X went by the process, which an incoming call's screen brings to the
  foreground, so a call closed the notification of the chat last open, unread.
- "Show message" off: keep only the title, as Desktop does. Lock-screen privacy comes on top: iOS
  `hiddenPreviewsBodyPlaceholder`, Android `VISIBILITY_PRIVATE` with a public version.
- Permission: Android 13+ needs the `POST_NOTIFICATIONS` runtime permission and iOS `requestAuthorization` with
  `.alert`, `.sound` and `.badge`. Ask once after sign-in, when the browser build shows its toast (Desktop needs no
  permission), and again in context after the first message sent in a chat with others if it was dismissed. Android
  remembers both answers for the whole device, not per account (`PermissionsStore`), and shows no dialog any more after
  two refusals. `NotificationPermissionReminder` asks the second time.
- Tapping a notification opens the room (and the thread for a thread event), routed like a deep link (TL-NTF-015).
  Remove a room's delivered notifications when it is read on any device (iOS `removeDeliveredNotifications`, Android
  `NotificationManagerCompat.cancel`), and a notification whose event is redacted.
- Element X already has push and a notification extension (research §1.2); a port built on it changes the body text
  for the cases above. The research didn't survey Element X's notification wording.
- Telegram for iOS and Android: "sent you a video message", "sent you a 😀 sticker", plus switches Telement lacks
  (Names on lock-screen, In-App Preview, In-App Sounds, In-App Vibrate on iOS).

### TL-NTF-002 App badge, tray and window title

Priority: P1

- iOS: set the app icon badge to the same number, from the Notification Service Extension (`content.badge`) or with
  `UNUserNotificationCenter.setBadgeCount(_:)` (iOS 16+) once the app has synced; it needs the `.badge` authorization.
  The push's `counts.unread` is close: Synapse by default (`push.group_unread_count_by_room: true`) counts rooms with
  unread notifications, those with only unread thread messages included, plus invites. That leaves muted rooms out as
  Telement does, but it can't know about unsent messages. Recompute from the SDK's rooms after a sync.
- Leaving pack rooms out needs the room type, which matrix-sdk-ffi's `RoomInfo` doesn't expose for joined rooms
  (research §2); pack rooms rarely notify, so the push count is a fair stand-in. Telement Android reads the type from
  the create event (TL-LST-023) and takes these rooms' notifications off the SDK's total in
  `MatrixClient.chatsUnreadCountFlow`, which the Chats tab and other accounts show. `totalUnreadCountFlow` keeps the
  SDK's total, as `LoggedInEventProcessor` uses its changes to clear the notifications of read chats.
- Android has no API for a launcher number: launchers show a dot, and some a number, from the active notifications
  (`NotificationCompat.Builder.setNumber`, `setBadgeIconType`). Keep one notification per unread room so the dot
  matches, and post none for muted rooms (the push rules already stop them). Each room's notification has the number 1,
  and the general one, which stands for several rooms, their number. The push's `counts.unread` isn't used: Synapse adds
  the unread notifications of a room's threads, so a room with only unread thread messages counts there but neither on
  Desktop nor in the app's own total.
- The tray, the window title and close-to-tray have no phone counterpart. On iPad with several windows, a scene title
  could carry the room name (P2).
- Telegram for macOS, iOS and Android each have a Badge Counter section: Include Muted Chats and Count Unread Messages
  ("Switch off to show the number of unread chats instead of messages."), plus Include Channels and Include Public
  Groups on iOS, and Enabled, Include Groups and Include Channels on macOS, which also has Bounce Dock Icon. Telement
  has none of these: it always counts chats, never muted ones, as Telegram does with both main switches off. Adding
  them would be a new feature on every platform.
- The research didn't survey how Element X sets its badge.

### TL-NTF-003 Edit › Search All Chats menu item

Priority: Desktop-only. Its phone counterparts belong to other entries: the search field atop the chat list

- Phones: the search field atop the chat list is the entry point (Telegram's mobile apps reveal it by pulling the list
  down).
- Hardware keyboards: register ⇧⌘F on iPad (`UIKeyCommand` or SwiftUI `keyboardShortcut`) and Ctrl+Shift+F on Android
  (TL-FND-049).
- iPadOS 26's menu bar can carry the same item in an Edit menu (`UIMenuBuilder`, or SwiftUI `.commands`).

### TL-NTF-004 Signed self-updates from Forgejo releases

Priority: Desktop-only

- The App Store and Google Play update the apps; nothing here carries over to store builds.
- A sideloaded Android channel (an APK attached to Forgejo releases) could reuse the latest-release API and install
  through `PackageInstaller`, with the `REQUEST_INSTALL_PACKAGES` permission. Android already refuses an update APK
  signed with another certificate, which gives what minisign gives Desktop, so the minisign check would be optional
  there.
- iOS can't update itself outside the App Store or TestFlight.

### TL-NTF-005 Legacy update feeds

Priority: Desktop-only

Not applicable: store apps have no feeds.

### TL-NTF-006 Update toast and release notes

Priority: Desktop-only

The stores show their own update prompts and release notes. A port may show the release's notes
once after an update, but Desktop has no such screen.

### TL-NTF-007 Release signing and publishing

Priority: Desktop-only

- Store apps are signed by the stores' own schemes: Google Play App Signing with an upload key, and Apple distribution
  certificates. Keep those keys offline like the minisign key, and never in CI without a separate decision.
- A sideloaded APK, if offered, can go in the same release with its checksum in the signed list.

### TL-NTF-008 Desktop packaging

Priority: Desktop-only

Nothing carries over: Gradle and Xcode build, sign and package the apps. Keep the same rules where
they have a counterpart: ship only the translations Telement has, the license screen generated from the dependency tree
(TL-FND-013), the camera and microphone usage strings (TL-MED-016), and build-time keys outside git (TL-FND-011).

### TL-NTF-009 Native media helper (telement-media)

Priority: Desktop-only (the compression rules have their mobile priority under TL-MED-011 and TL-MED-012).

- iOS can't start processes and Android shouldn't, so build the crate as a library (`staticlib` for iOS, `cdylib` for
  Android, through UniFFI or a C ABI) or reimplement each command natively. gifski also ships a C API.
- Natively: ImageIO (`CGImageSourceCreateThumbnailAtIndex`) and `CGImageDestination` on iOS, `ImageDecoder` and
  `Bitmap.compress` on Android, for the same 2560 px, JPEG-or-PNG rules (TL-MED-011).
- The Telegram session can run in-process (this crate's code, or TDLib) with the app's own `api_id` (TL-TGM-002).
- `verify` isn't needed on store builds (TL-NTF-004).
- Keep the AGPL-compatible licenses in mind if the crate's GIF encoder ships in a store app.

### TL-NTF-010 Desktop bridges the web app calls

Priority: Desktop-only

- These are `BasePlatform` methods: `getMediaAccessStatus`, `canOpenMediaPrivacySettings`, `openMediaPrivacySettings`,
  `supportsMediaCompression`, `compressMedia`, `makeGifFromFrames`, `telegramImportAvailability`,
  `startTelegramImport`. On mobile they are plain in-process calls.
- Permissions: iOS `AVCaptureDevice.authorizationStatus(for:)` and `UIApplication.openSettingsURLString`; Android
  `ContextCompat.checkSelfPermission` and an `ACTION_APPLICATION_DETAILS_SETTINGS` intent.
- Frames: decode with AVFoundation or MediaCodec and stream frames to the encoder, without holding them all in memory.

### TL-NTF-011 User config override in the profile folder

Priority: Desktop-only

Store apps have no user-editable config. At most a debug build reads an override (for example from
the app's documents folder or a developer setting) to test against another server or update feed.

### TL-NTF-012 Desktop local log kept

Priority: Desktop-only. On phones, logs stay on the device with no export (TL-FND-017).

- Android writes log files only in debuggable builds (readable with `adb shell run-as`), none in release or nightly builds, and has no way to export them in the app (TL-FND-017).
- Delete Element X's bug report upload with its screens rather than blanking its URL (TL-FND-017, TL-DAT-019): Element X
  Android's open source build hardcodes the URL in `appconfig/build.gradle.kts`, so `BuildTimeConfig.kt`'s field
  changes nothing.

### TL-NTF-013 Upstream desktop shell kept

Priority: Desktop-only

- Mostly not applicable. Where Desktop keeps clear of the title bar, mobile respects the safe-area insets.
- Counterparts where they exist: the system spell checker, the system screen-share picker (ReplayKit broadcast
  extension on iOS, `MediaProjection` on Android), a local search index for encrypted chats (matrix-sdk-search,
  TL-LST-022), the system download notification, `ASWebAuthenticationSession` or Custom Tabs for OAuth, and keeping the
  screen on during calls (`isIdleTimerDisabled`, `FLAG_KEEP_SCREEN_ON`).

### TL-NTF-014 Notification sounds

Priority: P1 (the push rule writes are P0; the per-chat custom sound is P2)

- Decide noisy or silent from the push actions the SDK evaluates for the event (the sound tweak), not from the app's
  own settings, so On and Silent mean the same everywhere.
- Android: since Android 8 a channel's sound is fixed once created, so use (at least) a noisy and a silent channel and
  post to one by the tweak. Let users change the sound in the system's channel settings.
- Android writes the chat levels through matrix-rust-sdk, which gives Mentions and Mute an empty `actions` list, not
  Desktop's `["dont_notify"]`; the two mean the same. When a level changes, it also deletes the room's other custom
  rules.
- iOS: in the Notification Service Extension set `content.sound = .default` for noisy and leave it unset for silent.
  Custom sounds must be files the app owns (the app group's `Library/Sounds`, up to 30 s, in aiff, wav or caf), so a
  chat's uploaded `mxc://` sound needs downloading and converting before use; support it as P2.
- In the foreground, play the sound for other chats as Desktop does (iOS `willPresent` with `.sound`); no sound for the
  chat on screen.
- Vibration: Desktop has none; follow the system's settings for noisy notifications.
- Telegram has a Notification Tone picker (macOS, and Text Tone on iOS), per-chat Custom Sound exceptions and In-App
  Sounds; Telement has only the per-chat upload. The research didn't survey Element X's sound handling.

### TL-NTF-015 Deep links through the dev.hloth.telement scheme

Priority: P0 for the OAuth redirect scheme (a wrong one breaks login, TL-FND-004); P2 for the other routes.

- Register `dev.hloth.telement` (iOS `CFBundleURLTypes`, Android an intent filter) for the OAuth redirect
  (`ASWebAuthenticationSession` with that callback scheme, or AppAuth with Custom Tabs on Android) and for deep links.
  Never register `element`, `io.element.*` or Element X's schemes (TL-SEC-002).
- Android: Element X's OAuth redirect is `<scheme>:/`. Telement's are `dev.hloth.telement:/` in release builds and
  `dev.hloth.telement.debug:/` and `dev.hloth.telement.nightly:/` in debug and nightly builds (TL-SEC-001). The same
  intent filter brings `dev.hloth.telement:/#/room/…` and `#/user/…` links to release builds, which open them through
  `matrix.to` (TL-SEC-002).
- Route the same fragment paths, at least `#/room/…` (with an event ID) and `#/user/…`, so a desktop-style link opens
  the same screen; notification taps can use the same router (TL-NTF-001).
- `matrix.to` links tapped inside the app open in the app. Links from other apps reach it only through its scheme or
  through `https` links on a domain Telement controls: `telement.hloth.dev` could serve `apple-app-site-association`
  and `assetlinks.json` if web links should open the app.
- The per-profile SSO mapping has no counterpart: a phone has one profile per app.

### TL-NTF-016 Background push on mobile

Priority: P0 (the pusher fields and the payload format are one contract between both ports and Telement's gateway,
and a phone app without background notifications isn't usable)

With "Enable notifications for this device" off, the pusher stays off: Element X registered it again at each launch and
for each new push key. `DefaultPushService.ensurePusherIsRegistered` removes one that is still registered. Only a push
raises an incoming call (`NotificationResultProcessor`), so with the switch off no call shows, even with the app open.

A push is stored and gets fetch work of its own, appended to the one that is running (`DefaultPushHandler`). WorkManager
delays a failed fetch by 30 seconds and more each time, up to five hours, and what is appended to it with it. So a new
push replaces work that waits to retry (`DefaultWorkManagerScheduler`), and a run that fails while one has come leaves
its own pushes to that one's work (`FetchPendingNotificationsWorker`).

A push app that can't be set up stays the chosen one (`UnifiedPushProvider.registerWith`), so each start tries it again
and an endpoint that comes late counts. Element X stored it only on success, and the next start could pick another one.
It counts as set up once the homeserver has the pusher of its endpoint (`PushService.isPusherRegistered`): else the
settings show an error and the troubleshooting check fails. Without an endpoint the next attempt asks the push app with
a new token, as UnifiedPush wants after a refusal. A registration that works keeps its token. Choosing the
current push app again registers it again.

A failure names the push app and what to do about it (`DistributorFailure`), in the notification settings and at the
start; upstream said only that the setting couldn't be updated. The settings always show the push app, so it can be
chosen again when it is the only one, and without any they say to install one; the start's dialog opens them, where
upstream opened the troubleshooting screen. Setting it up goes on after the user leaves the settings, and a failure then
comes as upstream's notification that push registration was lost. Only the latest attempt reports its result: turning
notifications off or choosing another push app meanwhile keeps the older one silent.

A push with only the unread count has no `event_id` or `room_id` (`ReceivedPush.Counts`; upstream counted it as
invalid). The push gateway API leaves out a count of zero, and ruma the counts with it, so a missing one means zero. It
starts `ClearReadNotificationsWorker`, which subscribes to the chats with a notification, as homeservers send read
receipts only for subscribed rooms, and asks the notification client for the newest 50 of the chats' messages that stay,
to find deleted ones. With the chat open on Desktop this push comes before the phone has fetched the message, so
`ClearReadNotificationsScheduler` looks again once a message is shown. An invite or an event that couldn't be read has
no time of its own, so any earlier push of this kind makes it look again.

When Firebase says that it dropped waiting messages, the same worker syncs for its whole 10 seconds and then has the
general notification stand for each chat with unread notifications and none of its own (`MissedMessages`). The Rust SDK
counts them by the push rules, so muted chats have none, but tells no event IDs, also not of a chat's latest event, and
leaves out threads. For those, `GET /_matrix/client/v3/notifications` has the events, 50 in Synapse without a `limit`.
Its `read` there goes by the chat's receipt, not the thread's; how long each homeserver keeps them isn't checked.
Without an answer from the homeserver the notification stands for no chat until the next sync. These runs have a work
name of their own, as a push with a count replaces the run of the one before. They wait for a network and outlive the
app's process, so they also register the pusher again, and tell the user when that fails. The same run follows an
endpoint that the push app has replaced while the homeserver couldn't be told, a new installation ID or new keys from
Firebase, and a push that can't be read when it leads to a registration: messages may be missed then, and nobody may be
looking at the app.

Android: every pusher names Telement's gateway (`PushConfig`), with the app ID `dev.hloth.telement.android` for every
build type (`BuildTimeConfig.PUSHER_APP_ID_*`). It carries the client secret and the keys to encrypt to
(`pusherPayload`), as the gateway gets nothing else of the pusher. UnifiedPush's library makes a key set for each
account, keeps it and decrypts; Telement wraps its key manager (`SafeKeyManager`), as a Keystore that throws would end
the app at every start. Firebase's pushes have one key set for all accounts, as they share the installation ID
(`FirebasePushKeys`); it is encrypted with a Keystore key and goes with the last account that uses it. Neither is in a
backup. A push is dropped unless it decrypts, names a known account and has a chat and an event or only a count; the
push history has its size, never its content. One that isn't encrypted to the phone's keys also registers the pusher
again, at most once an hour (`UnreadablePushes`), as the homeserver may still have old keys or another gateway. An event
that was fetched isn't fetched again when its push comes twice.

The pusher is registered again only when the session, its push key, its keys or the gateway change (`RegisteredPusher`),
as registering turns on a pusher that another session has turned off. A homeserver drops a pusher that the gateway
rejects without telling anyone, so `LostPusher` asks for it (`GET /pushers`, which the Rust SDK's bindings lack) at most
once a day and after an update, before a registration and when the sync starts. A lost one gets a new endpoint and new
keys from UnifiedPush, as its old endpoint may be dead. After a change the pusher of the old push key is removed, and
that key is remembered until this has worked. So is one whose registration failed, as the homeserver may have the pusher
all the same. A push app can hand out an endpoint while the homeserver can't be reached: `FailedRegistrations` has it
registered when the sync starts, whoever tried.

An endpoint is checked by the gateway's rule before it is stored or registered (`pushKeyOf`), as a rejection is silent
too. A refused one takes the pusher of the endpoint before it along: that one may be dead, or still have the public
gateway of an older version, which sends IDs unencrypted. The user is told then, as a push app can change its server at
any time. OkHttp 5 writes the host in Punycode by UTS 46; `java.net.IDN` makes `ß` `ss`, another domain.

Element's Firebase project is gone: a Google Play build has Firebase push only with Telement's own project
(TL-FND-011), else only UnifiedPush, and a session that stored Firebase as its provider registers again with the first
provider that has a distributor (`DefaultPushService.ensurePusherIsRegistered`). A build without Firebase (for F-Droid)
keeps only UnifiedPush. Firebase registers a device with Google by itself at the app's first start, so the manifest
turns that off (`FirebaseAutoInit`): it is on only while an account uses Firebase, and the registration is deleted with
the last one, as UnifiedPush promises to keep Google out of the loop. iOS adds its keys and the decryption to the
notification service extension (research §1.4).
