### TL-MED-001 Regular videos never play inline

Priority: P1

- Draw the timeline's video item as the thumbnail with a centered 48dp/pt dark disc and the length badge. A tap opens
  the video viewer; never attach a player to the timeline cell.
- Element X: the research confirms a media viewer and a gallery on both platforms (Android `mediaviewer`, iOS media
  browser). Check whether its timeline video item already opens the viewer rather than playing, and restyle it.
- Decode the blurhash at the poster's size while the thumbnail loads; reserve the poster's box from `info.w` and `h`.
- Telegram for iOS and Android can autoplay videos muted in the chat (Data and Storage › Autoplay media; not confirmed
  by the research). Telement shows posters only, so leave that out.
- A long press opens the message menu (TL-TML-019), not the viewer.

### TL-MED-002 Full-window video viewer

Priority: P1

- iOS: `AVPlayer` in an `AVPlayerLayer` with Telement's own controls (or a restyled `AVPlayerViewController`); speed via
  `rate`, with `AVPlayerItem.audioTimePitchAlgorithm` set to `.timeDomain`. Android: Media3 ExoPlayer with a custom
  controller, `setPlaybackSpeed`.
- The viewer is already full screen on a phone: the Full screen button becomes a rotate-to-landscape control or is
  dropped. Keep the speed list (0.5× to 2×), Save as…, Forward, the message menu and the sender header.
- Touch: on Desktop a touch or pen press while the bars are hidden only shows them, and a tap on the video while they
  show plays or pauses it; the bars hide again after 3 idle seconds. A phone port may instead make a tap show or hide
  the bars, the platform norm, with play and pause on the bar's button. Swipe down to close is the platform norm too.
  The research found no source for Telegram's mobile viewer gestures; Telegram for iOS redesigned its media viewer on
  2026-02-09.
- The keyboard shortcuts apply to hardware keyboards (iPad, Android tablets).
- Element X: Android's `mediaviewer` (with forwarding from the viewer, #5622) and iOS's media browser are the base to
  restyle.

### TL-MED-003 Picture viewer

Priority: P1

- Restyle Element X's media viewer: always dark, a top bar with the sender header, Save as…, Forward, `…` and Close.
- Touch: pinch and double-tap to zoom, swipe sideways between the room's pictures, swipe down to close. Telegram for iOS
  redesigned its media viewer on 2026-02-09; the research couldn't confirm its gestures.
- A tap on the avatar opens the profile; a tap on the date jumps to the message.

### TL-MED-004 Full-window document viewer (PDF and Markdown)

Priority: P2

- iOS: PDFKit's `PDFView` gives paging and zoom; QuickLook's `QLPreviewController` is a faster start but brings its own
  chrome. Android: `android.graphics.pdf.PdfRenderer`, or the Jetpack `androidx.pdf` viewer. Markdown: a native renderer
  (for example Markwon on Android) or a web view styled as the 720px column.
- Keep the per-file reading position in app storage keyed by mxc URI. It is device-local, so it needn't match Desktop.
- The page field on touch opens a numeric keyboard. The module API doesn't exist on mobile.
- The research didn't check what Element X does with PDFs; check before building.

### TL-MED-005 Viewers keep keyboard focus after a click

Priority: Desktop-only

Not a touch concern. With a hardware keyboard, Escape should still close a viewer after a tap on its
content; key commands on the viewer's controller (iOS `UIKeyCommand`) or the activity's key handling (Android) do this
without focus tricks.

### TL-MED-006 Save as… for every file

Priority: P1

- iOS: Save as… maps to `UIDocumentPickerViewController(forExporting:)`, where the user picks the folder in Files. Offer
  Save to Photos for pictures and videos (`PHPhotoLibrary`, which needs `NSPhotoLibraryAddUsageDescription`) and the
  share sheet (`UIActivityViewController`).
- Android: Save as… maps to `ACTION_CREATE_DOCUMENT` (Storage Access Framework) with the suggested name and mimetype;
  `MediaStore` saves straight to Pictures, Movies or Downloads; sharing uses `ACTION_SEND` with a `FileProvider` URI.
- Download and decrypt to a temporary file first, since a mobile picker needs no user gesture to be open; show progress
  and delete the temporary file afterwards.
- Keep the name rule, so voice messages save as `.ogg` and so on. Module hints don't exist on mobile.
- The item is in the long-press message menu (TL-TML-019).

### TL-MED-007 Download progress ring

Priority: P2

- Progress: iOS `URLSessionDownloadDelegate` or `Progress`; Android OkHttp or Ktor body progress. Element X loads media
  through the Rust SDK, which decrypts it; whether the SDK reports download progress is not confirmed. Without it, show
  the turning quarter arc.
- Cancel maps to cancelling the download's task or coroutine.
- Telegram's mobile apps draw the same ring. Telement downloads whenever media shows; there are no auto-download
  settings.
- Give the 32px ring a touch target of at least 44pt or 48dp.

### TL-MED-008 Play buttons, file icons and media badges

Priority: P1

- Define these as color roles in the app's theme (a Compose color scheme extension, SwiftUI color assets), not per
  component, so own bubbles can repoint them.
- Element X's voice message item (Android `voicemessages`, iOS `VoiceMessage`) needs its play button, waveform and
  colors restyled.
- Keep a 44pt or 48dp touch target around the 32px button. Telegram's mobile apps also draw an accent disc, but their
  outgoing bubbles follow the chat theme (not confirmed by the research); follow Telement's roles above, a white disc in
  the user's own blue bubbles.

### TL-MED-009 Hidden media and Show media per room

Priority: P0 (the user's choice to hide media must hold on every device)

- Read and write the same account data and room account data. matrix-rust-sdk has functions for the account's choice
  alone. They give whichever of the two types changed last and write only the unstable one, so Android reads and writes
  both itself (`RustMediaPreviewService`). Its bindings have no room account data: Android asks the homeserver for a
  room's choice when the chat opens, keeps the answer (`RoomMediaChoiceStore`), and hides media until it knows.
- Keep the per-message choices in local storage only.
- The `Hide` item belongs in the long-press message menu.

### TL-MED-010 GIFs autoplay by default

Priority: P1

- Animated pictures: Coil's animated decoders or Glide on Android; an animated image view (such as SDWebImage) on iOS,
  or whatever Element X already uses for timeline media (check whether it animates GIFs).
- Touch has no hover. Open question: with autoplay off, a tap could play the GIF in place and a second tap open the
  viewer, but that changes what a tap does (TL-FND-053 suggests tap or press to play).
- Reduced motion: iOS `UIAccessibility.isReduceMotionEnabled`; Android "Remove animations"
  (`ValueAnimator.areAnimatorsEnabled()`).
- Telegram's mobile apps have Data and Storage › Autoplay media › GIFs, on by default (not confirmed by the research).

### TL-MED-011 Picture compression before sending

Priority: P1

- Recommended: build the helper's still and GIF code as a library (UniFFI or a C ABI), since iOS can't run the helper as
  a process (TL-NTF-009); the output then matches Desktop's. The output needn't be byte for byte the same, but the rules
  must be.
- iOS natively: ImageIO's `CGImageSourceCreateThumbnailAtIndex` with `kCGImageSourceThumbnailMaxPixelSize` 2560,
  `kCGImageSourceCreateThumbnailWithTransform` and `kCGImageSourceCreateThumbnailFromImageAlways`, then
  `CGImageDestination` with `kCGImageDestinationLossyCompressionQuality` 0.85 and `kCGImagePropertyJFIFIsProgressive`,
  keeping the color space and not copying EXIF or location.
- Android natively: `ImageDecoder` with a target size (or `BitmapFactory` with `inSampleSize`), `ExifInterface` for the
  orientation, `Bitmap.compress(JPEG, 85)` (baseline rather than progressive) or PNG for transparency.
- Camera photos on iPhones are HEIC, which Desktop never sees and most other clients can't show: convert HEIC and HEIF
  to JPEG under the same rules before sending.
- Telegram mobile's choice of sending compressed or as a file maps to `Media.compress` and the upload sheet's switch.
  Check whether Element X already has a media upload optimization setting to reuse.

### TL-MED-012 GIF re-encoding with gifski

Priority: P2

gifski is a Rust crate with a C API that builds for iOS and Android; it is AGPL-3.0-or-later and its
libimagequant GPL-3.0-or-later, which an AGPL app may include. Skipping GIF compression on mobile is acceptable at
first. Telegram itself converts GIFs to MP4; Telement keeps GIF so every Matrix client shows it.

### TL-MED-013 Video message recording stage

Priority: P1

- iOS: an `AVCaptureSession` with the front camera, `AVCaptureVideoDataOutput` and `AVCaptureAudioDataOutput`, an
  `AVAudioSession` in `.playAndRecord`, and a circular, mirrored preview layer. Android: CameraX `Preview` with a
  circular clip, plus frame access for encoding (TL-MED-014).
- Telegram for iOS and Android show a locked recording for review before sending (TELEMENT.md), and start on the front
  camera with a flip button (not confirmed by the research). Telement Desktop uses the camera chosen in Settings › Voice
  & video, has no flip button and no review. Open question: which to follow on mobile.
- Keep the 60-second ring and the stop-and-wait at the limit.

### TL-MED-014 Video message encoding

Priority: P0 (other clients must be able to play the file)

- iOS: `AVAssetWriter` with H.264 (`AVVideoProfileLevelH264Baseline30`, `AVVideoAverageBitRateKey` 1000000,
  `AVVideoMaxKeyFrameIntervalKey` 30, `AVVideoExpectedSourceFrameRateKey` 30) and AAC at 64 kbit/s. Draw the masked
  circle into 512 × 512 pixel buffers with Core Image or Metal before appending. Set `shouldOptimizeForNetworkUse` so
  `moov` comes first, and don't set `movieFragmentInterval`, which writes fragments.
- Android: `MediaCodec` `video/avc` with `AVCProfileBaseline`, `KEY_BIT_RATE` 1000000, `KEY_FRAME_RATE` 30 and
  `KEY_I_FRAME_INTERVAL` 1, fed through an input surface where OpenGL ES draws the masked circle; AAC-LC 64 kbit/s;
  `MediaMuxer` writes a flat MP4. CameraX's `VideoCapture` can't mask frames before encoding, so draw through GL (or use
  Media3 Transformer with an effect).
- Use AAC on both platforms. The output must match these rules and TL-DAT-009, not Desktop's bytes.
- Element X: research found no recording or circle rendering in either app.

### TL-MED-015 Camera and microphone permission first

Priority: P1

- iOS: `AVCaptureDevice.authorizationStatus(for: .video)` and the microphone's record permission (`AVAudioApplication`
  on iOS 17 and later); `notDetermined` → request; `denied` or `restricted` → explain, with a button that opens
  `UIApplication.openSettingsURLString` (the app's page in Settings). iOS also asks only once.
- Android: `checkSelfPermission` for `CAMERA` and `RECORD_AUDIO`, a rationale when
  `shouldShowRequestPermissionRationale` says so, and `Settings.ACTION_APPLICATION_DETAILS_SETTINGS` once the user has
  refused for good. `DevicePolicyManager.getCameraDisabled` covers managed devices.
- The wording needs mobile versions (Settings › Telement rather than System Settings): new strings.
- The next-press rule applies on mobile too: the system's prompt interrupts the hold gesture.

### TL-MED-016 Camera and microphone usage strings

Priority: P1

- iOS requires `NSCameraUsageDescription` and `NSMicrophoneUsageDescription` in `Info.plist` (an app that opens the
  camera without them is stopped). Use the same words, and add `NSPhotoLibraryAddUsageDescription` if Save to Photos is
  offered (TL-MED-006).
- Android declares `CAMERA` and `RECORD_AUDIO` in the manifest and shows a rationale in the same words before asking.

### TL-MED-017 Sending a video message

Priority: P0

- matrix-rust-sdk: send through the timeline's send queue, which gives the local echo and retries, with the thumbnail,
  and add `"org.interferolog.circle": true` through `UploadParameters.extra_content_json` (merged recursively), or set
  ruma's `VideoMessageEventContent.circle`, which matrix-sdk-ffi 0.21.0 enables with `unstable-msc4546` (research §2).
  Use the file name `Video message.mp4`.
- Check that the SDK writes the blurhash as `xyz.amorgan.blurhash` and `info.duration` in milliseconds, and whether its
  send queue reports upload progress for the ring and can abort a media upload for the ×.
- Ruma reads only the unstable key; Telement also reads `m.circle` (TL-DAT-009).

### TL-MED-018 Video messages in the timeline

Priority: P1

- Element X draws no circles (research), so add a timeline item for flagged videos.
- iOS: an `AVPlayerLayer` in a circular mask, `AVQueuePlayer` with `AVPlayerLooper` and `isMuted` for the silent loop.
  Android: Media3 ExoPlayer with `REPEAT_MODE_ONE` and volume 0, on a surface clipped to a circle (`clipToOutline`).
- "On screen" comes from the list's item visibility and the app being in the foreground. Loop only the visible notes and
  reuse players.
- Touch has no hover: with autoplay off a note shows its thumbnail and a tap plays it with sound as usual.
- Telegram for iOS grows a note while it plays with sound, which Telement follows; Telegram for macOS doesn't.

### TL-MED-019 Video messages outside the timeline

Priority: P1

- Room list previews are formatted by the app from the SDK's latest event; the circle flag needs the raw content
  (`latest_json()`) or ruma's `circle` field.
- Push: the iOS Notification Service Extension and the Android push handler build the notification text, so check the
  flag there too (TL-NTF-001).
- Element X's reply details need a case for the round still.

### TL-MED-020 Voice and audio keep their pitch at any speed

Priority: P1

- iOS: `AVAudioPlayer` with `enableRate` (time stretching keeps the pitch), or `AVPlayer` with `audioTimePitchAlgorithm`
  `.timeDomain`; never `.varispeed`. Android: Media3 `PlaybackParameters(speed)`, which keeps the pitch.
- Element X iOS has a voice message playback speed setting (research); check that it keeps the pitch.

### TL-MED-021 Replying doesn't interrupt a playing voice message

Priority: P2

Keep one player per event in a shared service rather than per timeline cell, so redrawing the item or
showing a reply preview doesn't reset it. Check Element X's behavior when replying to a playing voice message.

### TL-MED-022 One playback speed for voice and video messages

Priority: P1

Store it per device (`UserDefaults`, DataStore). Element X iOS has a voice playback speed setting
(research) whose values would need widening to this range. Telegram's mobile apps may also have a speed button with a
long-press menu holding a 0.2× to 2.5× slider (unconfirmed).

### TL-MED-023 Message player pane

Priority: P1

- Telegram's mobile apps show a similar playing bar under the chat's top bar and above the chat list. Put the pane under
  the chat's top bar and at the top of the chat list and other tabs.
- Playback must survive navigation and the app going to the background: iOS needs an `AVAudioSession` in `.playback` and
  the audio background mode; Android a Media3 `MediaSessionService` (a foreground service).
- Open question: what a round video message does in the background (audio only, or pause).
- The research doesn't cover a player pane in Element X; build it in the app's shell, since it must outlive the chat
  screen.

### TL-MED-024 System media controls for the player

Priority: P2

- iOS: `MPNowPlayingInfoCenter` (title, artist, duration, elapsed time, rate) with `MPRemoteCommandCenter` (play, pause,
  toggle, next, previous, change playback position).
- Android: a Media3 `MediaSession` gives the lock screen, notification and headset controls.
- Same title and artist; the sender's avatar as artwork is optional.

### TL-MED-025 Floating video message

Priority: P2

- Draw it in an overlay at the app's root (a view in the key window or a root SwiftUI overlay on iOS, a composable in
  the root scaffold on Android), so it survives navigation; keep clear of the safe areas, the top bar and the player
  pane.
- Drag with a fling that snaps to the nearest corner. Telegram's mobile apps may float a playing round video this way
  (unconfirmed).
- System picture in picture (`AVPictureInPictureController`, Android PiP) could extend it outside the app; not required.
