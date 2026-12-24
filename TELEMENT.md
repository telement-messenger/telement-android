# Telement (Android)

Telement Android is a fork of [Element X Android](https://github.com/element-hq/element-x-android) restyled after
Telegram for Android. It is the Android port of [Telement Desktop](https://git.hloth.dev/telement/telement-desktop).

The [parity specification](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/README.md) in the
Desktop repository is the contract: one entry per feature (`TL-…` IDs), with its behavior, data formats and tests, and
the milestones both ports follow. The split: `parity/` holds behavior, data and product decisions; this repository holds
how Android implements them and Android-only decisions. This file holds this repository's rules, Android-only decisions
and the upstream merge log; [telement/notes/](./telement/notes/README.md) holds the implementation notes for each entry,
with the SDK's gaps and the research behind them.

[README.md](./README.md) is Telement's. Upstream documentation ([CONTRIBUTING.md](./CONTRIBUTING.md),
[AGENTS.md](./AGENTS.md), [docs/](./docs)) applies unless this file says otherwise. This file overrides upstream on:

- pull requests: there are no GitHub pull requests, PR labels or changelog entries for Telement work;
- strings: Telement's strings don't go through `temporary.xml` or Localazy (see [strings](#changing-upstream-code));
- screenshots: see [screenshot baselines](#changing-upstream-code).

## Remotes and branches

| Name             | What                                                                                         |
| ---------------- | -------------------------------------------------------------------------------------------- |
| `origin`         | The Telement repository (Forgejo).                                                           |
| `upstream`       | [element-hq/element-x-android](https://github.com/element-hq/element-x-android). Fetch only. |
| `main`           | Default branch: the latest merged upstream release plus all Telement work.                   |
| `feature/<name>` | Work in progress, branched off `main`.                                                       |

- `origin` is [telement/telement-android](https://git.hloth.dev/telement/telement-android)
  (`ssh://git@git.hloth.dev/telement/telement-android.git`).
- `upstream` is fetch only. Make pushing to it impossible once per clone:
  `git remote set-url --push upstream no_push`.
- `main` takes upstream **release tags** (`vX.Y.Z`, Element X's calendar versions such as `v26.12.3`) through signed
  merge commits, never upstream `develop`.
- No local branch mirrors upstream. Use `upstream/develop` and the tags.
- Feature branches rebase onto `main` and fast-forward, so history stays linear between upstream merges.

Useful views of the fork:

```sh
# Last upstream release merged into main
git tag --merged main --sort=-v:refname --list 'v[0-9]*' | head -1
# Every Telement commit, and the total Telement diff, relative to that release
git log --no-merges v26.12.3..main
git diff v26.12.3 main
```

Why release tags and merges, not `develop` and rebases: see Desktop's
[Remotes and branches](https://git.hloth.dev/telement/telement-desktop/src/branch/main/TELEMENT.md#remotes-and-branches).
The same reasons hold here: an Element X release is a tested pairing of the app and its Rust SDK (`sdk-android` in
`gradle/libs.versions.toml`), upstream's changelog then describes what Telement ships, and a merge resolves each
conflict once without rewriting published, signed history.

## Syncing with upstream

One-time local setup:

```sh
git config rerere.enabled true          # reuse conflict resolutions across merges and trial merges
git config merge.conflictStyle zdiff3   # show the common ancestor inside conflict markers
```

For each upstream release:

```sh
git fetch upstream --tags
git switch main
git merge-tree --write-tree --name-only main vX.Y.Z   # preview conflicting files; changes nothing
git merge --no-ff -S299E9A450132A28C -m "Merge upstream vX.Y.Z" vX.Y.Z
git rm -rf --ignore-unmatch .github CODEOWNERS docs/continuous_integration.md docs/install_from_github_release.md \
    docs/installing_from_ci.md tools/compose tools/dependencies/checkDependencies.py tools/github tools/manifest \
    tools/mas tools/release tools/sas tools/test
```

Then build and test as [BUILDING.md](./BUILDING.md) describes: `:app:assembleGplayDebug`, `:tests:konsist:test`
and the unit tests of the modules Telement changed.

- Set `TelementVersion.RELEASE_NUMBER` back to 1 (see [versions](#versions-and-release-tags)).
- Take upstream's version of every `localazy.xml`, and the screenshot baselines of screens Telement doesn't change.
- Keep Telement's `README.md`, and Telement's icons (run `telement/branding/generate-icons.sh` again).
- Files Telement deleted stay deleted (see [Removed from upstream](#removed-from-upstream)); delete them again if the
  merge brings them back, and drop new upstream code that uses them. New files in a deleted folder come back without a
  conflict. The `git rm` above deletes those of Element's CI and release scripts, conflicts included. If the merge had
  no conflicts, it is already committed: then run `git commit --amend -S299E9A450132A28C` after it.
- When upstream raises the compile SDK, the Android Gradle plugin or the Java version, update the platform, the build
  tools or the image in `telement/reproducible/` (`Dockerfile`, `tools.sha256`, `platform.xml`). The container has no
  others, and the build may not download any.
- Add an entry to the [upstream merge log](#upstream-merge-log) with how the conflicts were resolved and anything
  surprising.

Between releases, preview the next merge's conflicts:

```sh
git fetch upstream
git merge-tree --write-tree --name-only main upstream/develop
```

### Git LFS

Paparazzi baselines (`tests/uitests/src/test/snapshots/images`), Compound's screenshots, some docs images and test
assets are in Git LFS (`.gitattributes`). The Telement server holds only the current tree's LFS objects, not those of
upstream's older history, which this clone doesn't have either. `.lfsconfig` sets `lfs.allowincompletepush`, so a push
of commits whose history references LFS objects missing locally doesn't fail.

Before a commit that adds LFS files goes to git.hloth.dev, run `git lfs push` to the GitHub mirror with the owner's
login. The mirror's SSH key can't carry LFS files, and GitHub refuses a push whose LFS files it lacks.

## Commits, tags and upstream contributions

- One concern per commit. Every commit compiles and passes the unit tests of the modules it touches.
- The message is one imperative line, without a conventional-commit prefix, body or trailer (no `Co-Authored-By`).
- Keep history linear; fold a fix into the commit it fixes unless that commit is already pushed.
- Sign every commit and tag with an explicit key: `git commit -S299E9A450132A28C`, `git tag -s -u 299E9A450132A28C`.
- New files carry the author as copyright holder and `AGPL-3.0-only OR GPL-3.0-only`, without Element's commercial
  option. Leave headers on existing files alone. Kotlin and Kotlin script:

    ```
    /*
     * Copyright 2026 Viktor Shchelochkov
     *
     * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
     * Please see LICENSE files in the repository root for full details.
     */
    ```

    XML (after the `<?xml …?>` declaration, as upstream's files do):

    ```
    <!--
      ~ Copyright 2026 Viktor Shchelochkov
      ~
      ~ SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
      ~ Please see LICENSE files in the repository root for full details.
      -->
    ```

    Shell: the same lines as `#` comments.

- Fixes that also apply to Element X go upstream only when they are critical or security fixes, prepared by the
  maintainer in a separate clone of upstream, never from this repository.

### Versions and release tags

- A Telement version is Element X's version plus Telement's release number on it, counted from 1
  ([TL-FND-012](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/foundations.md#tl-fnd-012-version-numbering-and-release-tags)):
  26.12.3-1 is the first Telement release on Element X 26.12.3. The nightly build adds Element's `-nightly`.
- The release number is `TelementVersion.RELEASE_NUMBER` (`plugins/src/main/kotlin/config/telement/TelementVersion.kt`);
  Element's year, month and patch stay in `plugins/src/main/kotlin/Versions.kt`, which Element's release script
  rewrites. Merging an upstream release brings its numbers; set the release number back to 1 in the merge.
- `versionCode` is ((yy·100 + mm)·100 + patch)·100 + release: 26,120,301 for 26.12.3-1. The app build multiplies it by
  10 and adds an ABI digit (0 for the bundle and the universal APK, 1 to 4 for split APKs), giving 261,203,010 to
  261,203,014, under Google Play's 2,100,000,000. It stays valid while patch and release are below 100, which
  `Versions.kt` checks.
- Tag the released `main` commit `telement-android-v<version>` (owner, 2026-12-20,
  [open question 5](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/porting-guide.md#open-questions)),
  for example `git tag -s -u 299E9A450132A28C -m "Telement Android v26.12.3-1" telement-android-v26.12.3-1`.
- Every build keeps the push gateway's VAPID key pair (`PushConfig.VAPID_PUBLIC_KEY`, TL-NTF-016), and the owner has a
  backup of the private key. With another pair, UnifiedPush would stop until every phone has an update.
- Plain `vX.Y.Z` names belong to upstream: `git fetch upstream` puts its tags in the same local namespace. Push tags by
  name; `git push --tags` would also push every upstream tag to origin.

## CI

- Forgejo Actions runs the first of `.forgejo/workflows/`, `.gitea/workflows/` and `.github/workflows/` that exists,
  even an empty one. `.forgejo/workflows/.gitkeep` keeps that directory present, so upstream's GitHub workflows (with
  Element's secrets, Codecov, Sentry, Firebase App Distribution and Localazy) never run on git.hloth.dev
  ([TL-FND-014](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/foundations.md#tl-fnd-014-ci-on-forgejo)).
  Element's `.github/` is deleted, as the GitHub mirror would run it. A merge can bring new files into it without a
  conflict; `TelementModulesTest` fails until they are deleted.
- The GitHub mirror is `telement-messenger/telement-android`, a standalone repository with Actions off for now.
- Telement has no workflows yet; add them (`*.yml`) next to the `.gitkeep`. Every run costs money, so build and test
  locally before pushing.

## Changing upstream code

Every upstream merge is reviewed by hand, so Telement doesn't keep unused code just to ease merges
([TL-FND-002](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/foundations.md#tl-fnd-002-fork-principles-delete-what-telement-replaces-hardcode-telements-choices)).

1. **Remove what Telement doesn't use.** When Telement replaces or drops an upstream feature, delete its code with its
   tests, fakes, previews, DI bindings, navigation targets, Gradle includes and dependencies, and the docs that describe
   it. Never hide it behind a feature flag, a `BuildTimeConfig` switch or a config value. The same goes for analytics,
   metrics and anything that contacts Element's servers.
2. **Hardcode Telement's choices.** Write behavior Telement always wants into the code. A `FeatureFlags.kt` or Labs
   feature Telement needs is turned on in code.
3. **Touch no more than the change needs.** Don't reformat, reorder or rename upstream code around a change.
4. **Mark each modified upstream file once**, at the changed or added code: `// Telement: <why>` in Kotlin and Kotlin
   script, `<!-- Telement: <why> -->` in XML, `# Telement: <why>` in shell, TOML and properties files. A file with only
   deleted lines needs no marker. Whole deleted files and modules are listed under
   [Removed from upstream](#removed-from-upstream) in the same commit.
5. **Telement's own code goes in `telement` folders** (see [module and package layout](#module-and-package-layout)).
6. **Strings.** Never edit a `localazy.xml`; every merge takes it from upstream. Telement's strings are named
   `telement_<group>_<key>` and live in `:telement:libraries:ui-strings`, not in `temporary.xml`.
7. **Screenshot baselines.** A commit that deletes a preview deletes its baselines (renumbered preview indices
   included). Baselines of changed or new previews are recorded in one batch, never per commit.
8. **Spec items.** A commit that removes or changes what a parity entry covers adds its rows to
   [Removed from upstream](#removed-from-upstream), the [decision log](#decision-log) or [known gaps](#known-gaps) in
   the same commit.

### Module and package layout

- Telement's own Gradle modules live under `telement/` at the repository root and are included as `:telement:…`:
    - `telement/appconfig` (`:telement:appconfig`);
    - `telement/features/<name>/{api,impl,test}` (`:telement:features:<name>:…`);
    - `telement/libraries/<name>[/{api,impl,test}]`, such as `telement/libraries/ui-strings`.
- Folders that aren't Gradle modules, such as `telement/branding/` (icon source and script), `telement/notes/`
  (implementation notes) and `telement/reproducible/` (release builds in a pinned container, by `build.sh`), live there
  too.
- Their Kotlin package root is `dev.hloth.telement`: `dev.hloth.telement.appconfig`,
  `dev.hloth.telement.features.<name>.impl`, `dev.hloth.telement.libraries.<name>`.
- A Telement file that has to sit inside an upstream module (a test of upstream code, or a class an upstream mechanism
  needs there) goes in a `telement` subpackage of that module's package, such as `io.element.android.x.telement`.
- Upstream namespaces and packages stay, including the app's `io.element.android.x`.
- `settings.gradle.kts` includes every folder under `telement/` that has a `build.gradle.kts`, down to
  `telement/features/<name>/<api|impl|test>`. The app and the screenshot tests depend on every `:telement:…:impl` module
  through `allTelementImpl` (`plugins/src/main/kotlin/extension/telement/TelementDependencies.kt`), as they do on
  upstream's features through `allFeaturesImpl`.
- `:telement:appconfig` holds Telement's constants, as upstream's `:appconfig` does. `:telement:libraries:ui-strings`
  holds Telement's English strings, read through `TelementStrings` as upstream's are through `CommonStrings`.
- `:telement:libraries:accountdata` reads account data the Rust SDK doesn't know and changes it one change at a time,
  starting from the homeserver's copy (TL-DAT-011, TL-DAT-013). Its `WebSettings` is the only way to the settings
  shared with Element Web and Desktop, one key at a time, which Konsist's `WebSettingsTest` checks. Nothing sets one
  yet: that comes with the settings themselves, in Milestones 5 and 7.
- `:telement:libraries:eventnames` holds the short names of stickers, video messages and verification requests that the
  chat list and notifications share (TL-LST-006, TL-NTF-001). A module like it, with injected classes but no `impl`,
  needs its own line in `app/build.gradle.kts`, as the app's dependency graph has to see them.
- `:telement:libraries:mediavisibility` decides whether a message's pictures, videos and stickers show, and keeps each
  room's own choice on the device, as the Rust SDK's bindings don't sync it, and the user's choices for single messages
  (TL-MED-009). Everything that draws, loads or announces media asks it.
- `:telement:libraries:pushcrypto` holds the keys that pushes are encrypted to and reads what Telement's push gateway
  writes (TL-NTF-016), with no Matrix code. UnifiedPush's library decrypts its own pushes; these keys are for Firebase.
- `:telement:libraries:stickers` reads the sticker packs the user can send from (TL-STK-003). No screen shows them until
  Milestone 5, so for now only its tests use `ImagePackRepository`. It is here already because Milestone 2 makes the
  data formats match Desktop's.
- `:telement:libraries:webmsticker` reads WebM stickers and plays them as a Coil decoder (TL-STK-013). Only a sticker's
  own request sets it, so that other pictures never take the phone's video decoders.
- `:telement:libraries:wire` holds the names Telement reads and writes on the wire beyond Element's
  ([TL-DAT-016](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/data-protocol.md#tl-dat-016-telement-wire-keys-index))
  and the readers of raw event JSON that use them, with no Matrix code. Upstream modules call them where the Rust SDK
  doesn't read a field: the timeline through `RawMessageContent` (`libraries/matrix/impl/…/telement/timeline/`), which
  asks for an item's latest JSON once, and only for the kinds of items that need it. It also builds the fields that
  go out as the SDK's extra content (`VoiceMessageFormat`).
- Upstream checks that list `io.element.android` packages also cover `dev.hloth.telement`: the screenshot tests' preview
  scan (`tests/uitests/…/ComposablePreviewProvider.kt`), and Kover's instrumented classes and Metro exclusions
  (`plugins/src/main/kotlin/extension/KoverExtension.kt`, which leaves out `:telement:appconfig` as it leaves out
  `:appconfig`). Konsist's `TelementModulesTest` checks that the Kotlin files in `telement/` are in `dev.hloth.telement`
  packages, that the files there carry only Telement's header, and that Telement's files in upstream modules are in a
  `telement` package.

## Branding

- **Name** (TL-FND-005): the launcher label is Telement (`Telement dbg` and `Telement nightly` in debug and nightly
  builds), from `BuildTimeConfig.APPLICATION_NAME`, which also names the OAuth client. Strings that name the app on
  this device or on a desktop say Telement (`ApplicationConfig`). A password login names its session
  `Telement Android`. The log header links Telement's commits.
- **Icons** ([TL-FND-008](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/foundations.md#tl-fnd-008-app-icon-logos-and-element-trademarks)):
  `telement/branding/generate-icons.sh` renders every icon from `telement/branding/icon.svg`, a white "T" on a blue
  gradient (needs `rsvg-convert` and ImageMagick 7 with WebP). `icon.svg` is a copy of Desktop's: when Desktop changes
  it, copy it again and run the script. On an unchanged `icon.svg` the script changes no file. It writes:
    - the adaptive launcher icon's layers as vectors in `appicon/element/src/main/res/`: the gradient
      (`drawable/ic_launcher_background.xml`) and the "T" as foreground and monochrome layers
      (`mipmap-anydpi/ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`). The 1024 artwork fills the 72dp
      visible area of the 108dp canvas (viewport 1536, offset 256), which keeps the "T" inside the 66dp safe zone;
    - the launcher icons of Android 7 and 7.1, which have no adaptive icons, on Android Studio's legacy keylines:
      `mipmap-*/ic_launcher.webp` (a 38dp square with 3dp corners) and `ic_launcher_round.webp` (a 44dp circle);
    - the notifications' small icon, a 24dp white "T" with 2dp of padding
      (`libraries/designsystem/src/main/res/drawable/ic_notification.xml`);
    - the onboarding logo, a round 110dp vector like Desktop's
      (`libraries/designsystem/src/main/res/drawable/element_logo.xml`);
    - 512px full squares for Google Play, which applies its own mask
      (`appicon/element/src/main/ic_launcher-playstore.png`, `fastlane/metadata/android/en-US/images/icon.png`), and
      Android Studio's round project icon (`.idea/icon.png`).
- The icons keep upstream's file and resource names, so no code changed. If an upstream merge conflicts on one, keep
  ours and run the script again. Debug, nightly and release builds use the same icon.
- Notifications are tinted with TL-FND-021's light accent `#FF2481CC` (`NotificationConfig.NOTIFICATION_ACCENT_COLOR`),
  which colors the small icon on Android 7 to 11, instead of Element's green.
- **Element trademarks:** Element's name, logo and device are registered trademarks of Element Creations Ltd. Their
  [trademark policy](https://element.io/legal/trademark-policy) asks projects not to alter Element's logos or create
  confusingly similar ones and not to use Element trademarks in app names. The AGPL covers copyright only; section 7(e)
  lets licensors withhold trademark rights. Telement never ships Element X's icon.

## License

- Telement Android as a whole is AGPL-3.0-only ([TL-FND-013](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/foundations.md#tl-fnd-013-license-and-third-party-notices)):
  upstream's files are `AGPL-3.0-only OR LicenseRef-Element-Commercial`. `LICENSE` is the AGPL-3.0 text;
  `LICENSE-GPL-3.0` (copied from Desktop) is for the GPL-3.0 option of Telement's own files; Element's
  `LICENSE-COMMERCIAL` is removed, as its option covers only agreements with Element; upstream's headers still name it.
- `KonsistLicenseTest` accepts upstream's header or Telement's ([header forms](#commits-tags-and-upstream-contributions)).
  A file with Telement's header has exactly one and no `Element Creations Ltd.` line.
- Android Studio inserts Telement's header in new files: `.idea/copyright/Telement.xml` is the default profile in
  `profiles_settings.xml`. Check what it adds; the IDE may also rewrite these files without the `Telement:` comment.
- Settings › About lists Copyright, Source code and Open source licenses:
    - Copyright opens Telement's license screen (`:telement:features:license`): the copyright notice
      (`telement/features/license/impl/src/main/assets/COPYRIGHT`, which names Telement's author and Element X
      Android's holders, New Vector Ltd and Element Creations Ltd.), then the AGPL-3.0 text. The build copies the text
      from `LICENSE` into the module's assets as `LICENSE-AGPL-3.0`, so git holds it once.
    - Source code, the AGPL's source offer, opens `https://git.hloth.dev/telement/telement-android`
      (`AboutConfig.SOURCE_CODE_URL` in `:telement:appconfig`; string `telement_about_source_code`).
    - Open source licenses is Element X's screen, fed by licensee's report of the app's Maven dependencies. It shows
      each library's name, license name and link, not the license's text (see [known gaps](#known-gaps)). It includes
      Element's own libraries, third-party for Telement: Element Call (`element-call`, `element-call-api`,
      `element-call-ui`, `element-call-embedded`), `matrix-rtc-android`, the rich text editor (`wysiwyg`,
      `wysiwyg-compose`), `emojibase-bindings` and `opusencoder`. Licensee accepts the dual-licensed ones by their
      AGPL-3.0 URLs (`app/build.gradle.kts`).

## Removed from upstream

Upstream pieces Telement deleted, by parity entry. Files and modules deleted whole are named by path.

- TL-SEC-001: the OAuth client URL path (`BuildTimeConfig.OAUTH_CLIENT_URL_PATH`, `apps/android`), the element.io
  fallbacks for the client, logo, terms and privacy URIs, and Third Room's static `elementx` client registration.
- TL-SEC-002: Element's mobile login links (`https://mobile.element.io/element/?account_provider=…&login_hint=…`): their
  intent filter, `BuildTimeConfig.ELEMENT_MOBILE_LINK_PATH`, `ResolvedIntent.Login` and `RootFlowNode.onLoginLink`.
  Deleted files: `features/login/api/…/LoginIntentResolver.kt`, `features/login/impl/…/DefaultLoginIntentResolver.kt`
  and its test, `features/login/test/…/FakeLoginIntentResolver.kt`, `tools/adb/deeplink_mobile.sh`.
- TL-SEC-002: the login parameters those links carried, a server to pre-select and a login hint to pre-fill, and their
  path through `RootFlowNode.pendingLoginParams`, `NotLoggedInFlowNode`, `LoginEntryPoint.Params`,
  `LoginFlowNode.Params` and onboarding, which offered QR code login only when no link named a server. Deleted file:
  `features/login/api/…/LoginParams.kt`.
- TL-SEC-002, TL-FND-004: the `element://room` and `element://user` intent filter and its conversion in
  `DefaultMatrixToConverter` (with `String.replacePrefix`, left unused), and the `.ElementLinksActivity` alias with its
  verified App Links for app.element.io, develop.element.io and staging.element.io
  (`BuildTimeConfig.ELEMENT_LINKS_ENABLED`). Deleted files: `tools/adb/deeplink_element.sh`,
  `tools/adb/deeplink_external.sh`.
- TL-NTF-001: the "Message removed" line a deleted message left in its chat's notification; the message goes, and the
  notification with its last one.
- TL-NTF-002, TL-NTF-001: the separate notification of each thread, with its own title. A chat has one notification; the
  messages of its threads are in it, and leave it when their thread is read.
- TL-NTF-016: the fallback to Element's pusher app ID `im.vector.app.android`.
- TL-NTF-016, TL-DAT-018: Element's push gateway at matrix.org, UnifiedPush's public gateway
  (`matrix.gateway.unifiedpush.org`) and the look for a gateway on the UnifiedPush server, with the stored gateway
  (`UnifiedPushStore`). All pushers name Telement's (`PushConfig.GATEWAY_URL`). Deleted files, with their fakes and
  tests: `libraries/pushproviders/firebase/…/FirebaseGatewayProvider.kt`, and in
  `libraries/pushproviders/unifiedpush/…/` `DefaultPushGatewayHttpUrlProvider.kt`, `UnifiedPushGatewayResolver.kt` and
  `UnifiedPushGatewayUrlResolver.kt`.
- TL-NTF-016: the plain pushes that Element's gateway sends through Firebase (`FirebasePushParser`) and UnifiedPush's
  through the push app (`UnifiedPushParser`). Telement's gateway encrypts them. Deleted files:
  `libraries/pushproviders/firebase/…/PushDataFirebase.kt`,
  `libraries/pushproviders/unifiedpush/…/PushDataUnifiedPush.kt`.
- TL-NTF-016: the way from the start's push error to the troubleshooting screen
  (`PreferencesEntryPoint.InitialTarget.NotificationTroubleshoot`). It opens the notification settings, where a push
  app can be chosen.
- TL-NTF-016, TL-DAT-018, TL-FND-011: Element's Firebase project (`vector-alpha`, sender 912726360885) with its keys,
  and the instructions for updating them. Google Play builds have Firebase push only with Telement's own project
  (`plugins/src/main/kotlin/config/telement/FirebaseProject.kt`, [BUILDING.md](./BUILDING.md)); without one, a session
  that registered through Firebase registers again through UnifiedPush, and moves to Firebase in a later build that has
  the project if it never had a UnifiedPush distributor. Deleted files:
  `libraries/pushproviders/firebase/src/{main,debug,nightly,release}/res/values/firebase.xml`,
  `libraries/pushproviders/firebase/README.md`; the `gms_google_services` version catalog entry.
- TL-DAT-018: the upload of nightly builds to Element's Firebase App Distribution (app IDs
  `1:912726360885:android:e17435e0beb0303000427c` and `…3f7e1fe644d99d5a00427c`): the nightly build type's
  `firebaseAppDistribution` block, the `com.google.firebase.appdistribution` plugin and its version catalog entries.
  Deleted files: `docs/nightly_build.md`, `tools/release/ReleaseNotesNightly.md`.
- TL-DAT-018: Element's installer for the Diawi builds attached to its GitHub pull requests. Deleted file:
  `tools/diawi/install_pr_build.py`.
- TL-FND-015: the native call's PostHog client, which sent element-call-android's call analytics to Element Call's
  PostHog project; the call stack keeps the component's no-op analytics. Deleted: the `features/callnative/posthog`
  module, `features/callnative/api/…/analytics/CallAnalyticsClient.kt`, `features/callnative/impl/…/analytics/`
  (`ElementXCallAnalytics`, `CallAnalyticsBindings`) and its test.
- TL-DAT-019, TL-FND-015, TL-FND-016: Element Call's `posthogUserId` (with the legacy `analyticsId` the SDK derives
  from it), `posthogApiHost`, `posthogApiKey`, `rageshakeSubmitUrl`, `sentryDsn` and `sentryEnvironment` widget
  parameters, and the build settings that filled them (`ELEMENT_CALL_SENTRY_DSN`, `ELEMENT_CALL_POSTHOG_USER_ID`,
  `ELEMENT_CALL_POSTHOG_API_HOST`, `ELEMENT_CALL_POSTHOG_API_KEY` and `ELEMENT_CALL_RAGESHAKE_URL`, or `features.call.*`
  in `local.properties`). Deleted files: `libraries/matrix/api/…/widget/CallAnalyticCredentialsProvider.kt`,
  `features/call/impl/…/utils/DefaultCallAnalyticCredentialsProvider.kt`.
- TL-DAT-019, TL-FND-017: Element Call's capabilities to read and send `org.matrix.rageshake_request` events, which
  `JoinedRustRoom` granted with the rest of `getElementCallRequiredPermissions`; Telement refuses both without asking
  the user (`libraries/matrix/impl/…/telement/widget/RageshakeRequestCapabilities.kt`).
- TL-FND-016: the Rust SDK's Sentry configuration (`TracingConfiguration.sdkSentryDsn` and `AppBindings.sentrySdkDsn`,
  filled from `ELEMENT_SDK_SENTRY_DSN`); `RustTracingService` passes the SDK no `SentryConfig`.
- TL-FND-016, TL-DAT-018: the Sentry crash reporter (its DSN from `ELEMENT_ANDROID_SENTRY_DSN` or `local.properties`)
  and the Sentry Gradle plugin, which uploaded R8 mappings to `https://sentry.tools.element.io` when `SENTRY_AUTH_TOKEN`
  was set; `BuildTimeConfig.SERVICES_SENTRY_DSN` and `SERVICES_SENTRY_DSN_RUST`, `AnalyticsConfig.withSentry`, and the
  `sentry` and `sentry_gradle_plugin` version catalog entries. Deleted: the `services/analyticsproviders/sentry` module,
  `plugins/src/main/kotlin/extension/SentryExtensions.kt`, `libraries/di/…/identifiers/SentryDsn.kt` and
  `SentrySdkDsn.kt`, `services/analytics/noop/…/di/NoopAnalyticsBindingContainer.kt` and `docs/analytics.md`.
- TL-FND-017: the "Report a problem" items in Settings, in the chat list's menu (already hidden by
  `RoomListConfig.SHOW_REPORT_PROBLEM_MENU_ITEM`) and on onboarding, where tapping the version seven times revealed it.
- TL-FND-017: shake to report (the `com.squareup:seismic` shake detector, its dialog, and its switch and threshold in
  Developer options) and the dialog that offered to send a crash report after a crash. Deleted, with their tests:
  `features/rageshake/api/…/RageshakeFeatureAvailability.kt`, `crash/`, `detection/`, `preferences/`,
  `screenshot/Screenshot.kt` and the module's strings (`src/main/res/`); `features/rageshake/impl/…/`
  `DefaultRageshakeFeatureAvailability.kt`, `crash/DefaultCrashDetectionPresenter.kt`, `detection/`, `preferences/`,
  `rageshake/` and `di/RageshakeBindingContainer.kt`.
- TL-FND-017, TL-DAT-019: the bug report screen and its upload to `https://rageshakes.element.io/api/submit` (app name
  `element-x-android`, with the user and device IDs, device keys, push rules, logcat, a screenshot, the crash data and
  the logs), with its configuration (`BuildTimeConfig.BUG_REPORT_URL` and `BUG_REPORT_APP_NAME`, appconfig's
  `RageshakeConfig` and build config fields, `EnterpriseService.bugReportUrlFlow`) and the log folders per bug report
  server, with `TracingService.updateWriteToFilesConfiguration`, which switched between them. Only debuggable builds
  write log files (owner, 2026-12-18, TL-FND-017). Element X's log viewer, which the bug report screen opened (a folder
  and file browser with Share and Save), goes with it; the text file viewer for text attachments stays. Deleted, with
  their tests: `features/rageshake/api/…/bugreport/` and `reporter/`; `features/rageshake/impl/…/bugreport/`,
  `reporter/`, `screenshot/`, `crash/CrashDataStore.kt`, `crash/PreferencesCrashDataStore.kt`, `di/` and the module's
  strings (`src/main/res/`); `features/rageshake/test/…/FakeBugReportEntryPoint.kt`;
  `libraries/matrix/test/…/tracing/FakeTracingService.kt`; `appconfig/…/RageshakeConfig.kt`;
  `features/enterprise/api/…/BugReportUrl.kt`; `features/viewfolder/api/…/ViewFolderEntryPoint.kt`, all of
  `features/viewfolder/impl` but `DefaultTextFileViewer.kt`, `file/FileContent.kt` and `ColorationMode` (moved from
  `file/ViewFileState.kt` to `file/ColorationMode.kt`, without the log viewer's `Logcat` and `RustLogs` colorings), and
  the `features/viewfolder/test` module.
- TL-FND-015, TL-DAT-014: the analytics opt-in, a sign-in step after the lock screen setup ("Help improve …"), and
  Settings › Analytics, with the link to Element's cookie policy (`https://element.io/cookie-policy`: appconfig's
  `URL_POLICY` build config field and `BuildTimeConfig.URL_POLICY`). Deleted: the `features/analytics` modules (api and
  impl), `features/preferences/impl/…/analytics/` and its test, `appconfig/…/AnalyticsConfig.kt` and
  `.maestro/tests/assertions/assertAnalyticsDisplayed.yaml`.
- TL-FND-015, TL-DAT-019: the decryption failure reports, Element X's counterpart of `DecryptionFailureTracker`: an
  `Error` event for each message that couldn't be decrypted, with its cause, the time to decrypt and whether the sender
  was on another server or on matrix.org. Deleted: `libraries/matrix/impl/…/analytics/UtdTracker.kt` and its test. The
  timelines' `reportUtds = true` stays; with no delegate on the client, the SDK reports to nothing.
- TL-FND-015: the analytics event for joining a room (`JoinedRoom`: whether the room is a DM or a space, its size and
  what led to the join), with the join trigger that `JoinRoom`, `JoinRoomEntryPoint.Inputs` and the room navigation
  targets carried for it. Deleted: `libraries/matrix/impl/…/analytics/JoinedRoomExt.kt` and its test.
- TL-FND-015, TL-DAT-019: every analytics event and screen view: screens (`MobileScreen`, through
  `AnalyticsService.screen` and `ScreenTracker.TrackScreen`); interactions (`Interaction`: call buttons, favourites,
  unread toggles, pinned messages, text formatting, media upload settings); composer events for text, voice, location
  and poll messages; poll, room creation, room moderation and pinning events; notification troubleshooting results; room
  views (`ViewRoom`); the super properties (the crypto SDK and its version); the verification and recovery state as user
  properties and changes; and the hashed homeserver name added to every event. `StartDMResult.Success.isNew`, which only
  fed the DM creation event, goes too. Deleted: the `services/analytics/compose` module (`LocalAnalyticsService`),
  `libraries/matrix/api/…/analytics/ViewRoomExt.kt`, `appnav/…/loggedin/AnalyticsVerificationStateExt.kt` and its test,
  `features/rolesandpermissions/impl/…/analytics/AnalyticUtils.kt`.
- TL-DAT-015, TL-FND-015, TL-FND-016: the client-side performance metrics, which went to Sentry as transactions: cold
  start, first rooms displayed, opening a room and loading its timeline and messages, notification to message, push to
  notification and push to WorkManager (with the network wait and the event fetching), the first sync, the opportunistic
  sync, the database vacuuming, getting a room and its timeline from the SDK, and the send-time metric ("Send a
  message"). The errors Element X reported to Sentry (`trackError`) are only logged on the device: the composer's, voice
  messages' and polls' errors, the SDK's background task failures and the duplicate rooms found in the room and space
  lists (room IDs only). `VoiceMessageException.PermissionMissing`, which was only built to be reported, goes too.
  Deleted: `appnav/…/di/TimelineBindings.kt` (the room graph's send-message watcher) and
  `services/appnavstate/api/…/IntentNavigationExtras.kt` (the flag that marked a room opened from a notification).
- TL-FND-015, TL-DAT-014, TL-DAT-018, TL-DAT-019: PostHog (`com.posthog:posthog-android`), which sent the events to
  Element's `posthog.element.io` from release builds and `posthog.element.dev` from debug and nightly ones (or to
  `BuildTimeConfig.SERVICES_POSTHOG_HOST` with `SERVICES_POSTHOG_APIKEY` in enterprise builds), and the analytics event
  plan (`com.github.matrix-org:matrix-analytics-events`, with its JitPack filter and licensee exception); the analytics
  service with its build switch (`ModulesConfig.analyticsConfig`), its consent store (the `vector_analytics` DataStore,
  whose analytics ID nothing ever filled) and the SDK's Sentry logging switch and spans; `BuildMeta.isElement()`, the R8
  rule PostHog needed and the "Sync analytics plan" section of `docs/pull_request.md`. Deleted: the `services/analytics`
  (api, impl, noop, test) and `services/analyticsproviders` (api, posthog, test) modules,
  `plugins/…/config/AnalyticsConfig.kt`, `libraries/core/…/extensions/BuildMeta.kt`,
  `libraries/matrix/impl/…/analytics/RustAnalyticsSdkManager.kt` and `RustAnalyticsSdkSpan.kt`,
  `libraries/matrix/test/…/analytics/FakeAnalyticsSdkManager.kt`.
- TL-FND-018, TL-DAT-018: the Element Pro enforcement: the request for `<server>/.well-known/element/element.json`
  (`enforce_element_pro`) each time a server was chosen or a QR code named one
  (`EnterpriseService.isElementProEnforced`), the "Element Pro required" dialog with its Google Play link to
  `io.element.enterprise` (`openGooglePlay`), and `MatrixQrCodeLoginData.serverName`, which only this check read.
  Deleted file: `libraries/matrix/impl/…/auth/qrlogin/SdkQrCodeLoginDataTest.kt`.
- TL-FND-018, TL-DAT-018: Element X's Element Classic session import (owner, 2026-12-18): the binding to Element
  Classic's importer service (`im.vector.app` and its `.debug` and `.nightly` variants, with the package query and
  `BuildConfig.elementClassicPackage`), the "Welcome back" screen that offered to sign in to Element Classic's account,
  the import of its secrets after signing in (`MatrixAuthenticationService.setElementClassicSession` and
  `doSecretsContainBackupKey`), and the steps that sent the user to Element Classic to turn on key storage first.
  Deleted, with their tests: `features/login/impl/…/classic/` and `screens/classic/`, the Element and Element Pro
  logos those screens showed (`element_foss_logo.png`, `element_pro_logo.png`),
  `libraries/androidutils/…/service/ServiceBinder.kt` and `libraries/matrix/api/…/auth/ElementClassicSession.kt`.
- TL-FND-009, TL-DAT-014: Element's Copyright, Acceptable use policy and Privacy policy links in Settings › About
  (`https://element.io/copyright`, `https://element.io/acceptable-use-policy-terms` and `https://element.io/privacy`),
  with their build config fields and `BuildTimeConfig.URL_COPYRIGHT`, `URL_ACCEPTABLE_USE` and `URL_PRIVACY`. About
  keeps Open source licenses. Deleted, with their test: `features/preferences/impl/…/about/ElementLegal.kt`,
  `AboutPresenter.kt`, `AboutState.kt` and `AboutStatePreviewParam.kt`.
- TL-FND-008, TL-DAT-014: Element Pro's launcher icon, which enterprise builds used. Deleted: the `appicon/enterprise`
  module.
- TL-FND-008: Element X's launcher icon backgrounds per build type (yellow for debug, navy for nightly, black for
  release), its raster foreground and monochrome layers with their lint exception, and its logo. Deleted:
  `appicon/element/src/{debug,nightly,release}/res/drawable/ic_launcher_background.xml`,
  `appicon/element/src/main/res/mipmap-*/ic_launcher_foreground.webp` and `ic_launcher_monochrome.webp`,
  `libraries/designsystem/src/main/res/drawable-xxhdpi/element_logo.png` and `drawable-night-xxhdpi/element_logo.png`.
- TL-DAT-014, TL-FND-011, TL-FND-002: the private `enterprise` submodule
  (`git@github.com:element-hq/element-android-enterprise.git`) and the enterprise build switch: the
  `element.enterprise` Gradle property and the detection in `settings.gradle.kts`, `Project.isEnterpriseBuild`,
  `allEnterpriseImpl`, the enterprise build's min SDK 33 and its lint exception, the FOSS or Enterprise label in the
  build log, `BuildTimeConfig.SERVICES_MAPTILER_APIKEY`, `SERVICES_MAPTILER_LIGHT_MAPID` and
  `SERVICES_MAPTILER_DARK_MAPID`, and the IDE's Enterprise scope and copyright profile.
  Deleted: `.gitmodules` and the `enterprise` gitlink, `plugins/src/main/kotlin/Enterprise.kt`,
  `.idea/scopes/Enterprise.xml`, `.idea/copyright/Element_Enterprise.xml`.
- TL-FND-002, TL-DAT-014: the runtime hooks Element's enterprise build filled in (owner, 2026-12-19):
  `EnterpriseService`, `SessionEnterpriseService`, `AppStartupHook`, `ClientBuilderEnterpriseHook`, `ClientEnterpriseHook`,
  `CustomMapTilerConfigProvider` and `BuildMeta.isEnterpriseBuild`. Telement hardcodes what Element's open source build
  answered, and what that left unused is deleted with its previews and tests:
    - colors: the brand color per account, and the color picker in Developer options that set it
      (`io.mhssn:colorpicker`). The app always uses Compound's colors, and notifications Telement's accent color;
      `ElementThemeApp` and `ForcedDarkElementTheme` no longer take colors;
    - sign-in: the allow-list of account providers, with the server it could force on onboarding, the "Choose account
      provider" screen, the "not allowed" errors, `AccountProvider.Managed` and `AccountProvider.matches`;
    - calls: the switch that made calls unavailable (`RoomCallState.Unavailable`);
    - rooms: the homeserver's ban on encryption (new private rooms and DMs are always encrypted) and on public rooms;
    - URLs: the rewriting of the authentication server's URL, with the SDK's HTTP client it used (`HttpClient`);
    - push: an account's own noisy notification channel and the deployment's push gateways;
    - maps: the homeserver's MapTiler configuration. `MapTilerConfig` moved to `features/location/api`, and its test
      fixture to `features/location/test`.

  Deleted, with their tests: the `features/enterprise` modules (api, impl-foss and test);
  `features/login/api/…/accesscontrol/`, `features/login/impl/…/accesscontrol/`, `screens/chooseaccountprovider/`,
  `changeserver/AccountProviderAccessException.kt`, `accountprovider/AccountProviderView.kt` and
  `AccountProviderPreviewParam.kt`, `features/login/test/…/accesscontrol/`;
  `libraries/compound/…/colors/SemanticColorsLightDark.kt`; `libraries/matrix/api/…/MatrixClientBuilder.kt` and
  `network/`, `libraries/matrix/impl/…/RustMatrixClientBuilder.kt` and `network/`,
  `libraries/matrix/test/…/network/` and `accountprovider/`.
- TL-FND-001, TL-ROM-004: the Threads switch in Labs, with the cache clear and the progress dialog that followed it.
  Threads are always on (`FeatureFlags.Threads`).
- TL-CMP-002, TL-FND-002: sending several files as one gallery message (MSC4274), which Telement Desktop can't show,
  with its switch in Labs and the pickers of a single file it needed while the switch was off. Several picked files are
  one message each; galleries from others still show. Deleted files:
  `libraries/matrix/api/…/media/GalleryItemInfo.kt`, `libraries/matrix/impl/…/media/GalleryItemInfoMapper.kt` and
  `GalleryMediaUploadHandlerImpl.kt`.
- TL-ROM-021: the number of votes allowed per person when creating a poll, and voting for several answers, with its
  checkboxes. A vote has one answer whatever the poll allows, also in an older poll that is edited; other people's votes
  with several answers still count. Starting a poll in a thread is gone too; polls already in one can still be edited.
- TL-DAT-017: the Rust SDK's emoji history (`MatrixClient.getRecentEmojis` and `addRecentEmoji`), which reads and writes
  `io.element.recent_emoji`. Telement has Element Web's, `m.recent_emoji`, in `RecentEmojiStore`.
- TL-MED-009: moving the media settings that older versions of Element X kept only on the device into the account data.
  Telement never had them. Deleted: `appnav/…/loggedin/MediaPreviewConfigMigration.kt` and its test.
- TL-TML-020: Element X's suggested reactions and the up to 100 recent emoji after them in a message's menu. It offers
  six: the most used ones, then Telegram's.
- TL-FND-013: licensee's exception for Element's own libraries (`ignoreDependencies(groupId = "io.element.android")`),
  which left them out of Open source licenses.
- TL-FND-005, TL-FND-013: Element X's README (its badges, store links, Element Classic and bug reporting text and
  Element's licensing), replaced by Telement's. Deleted: its screenshots,
  `docs/images-lfs/screen_{1,2,3,4}_{light,dark}.png`.
- TL-FND-002: Element's German translation screenshots (1,285 images in Git LFS) and the web page that showed them next
  to the English ones (owner, 2026-12-19), which Element's CI generated after each Localazy sync. Deleted: `screenshots/`
  with its `.gitattributes` entry, `tools/test/generateAllScreenshots.py`, `tools/test/generateWorldScreenshots.py`
  (which only ran it) and the Element X Android Gallery section of `CONTRIBUTING.md`.
- TL-FND-014: Element's GitHub files, which the GitHub mirror would run, Dependabot's settings even with Actions turned
  off, and what only Element's CI and Renovate used: ktlint's Checkstyle report, the `composeCompilerReports` and
  `composeCompilerMetrics` Gradle properties, the `ktlint-cli` version catalog entry, and what `AGENTS.md`,
  `CONTRIBUTING.md`, `.maestro/README.md` and `docs/` say about them. Deleted: `.github/`, `CODEOWNERS`,
  `docs/continuous_integration.md`, `docs/installing_from_ci.md`, `tools/compose/`,
  `tools/dependencies/checkDependencies.py`, `tools/mas/`, `tools/sas/`, `tools/test/`.
- TL-FND-012: Element's release scripts, which publish to Element's Play listing and write its fastlane changelogs, with
  the dump of its release APK's manifest and `Versions.BUILD_TOOLS_VERSION`, which only they read, and the page on
  installing its GitHub releases. Deleted: `tools/release/`, `tools/github/`, `tools/manifest/`,
  `docs/install_from_github_release.md`.

## Known gaps

- Telement's push gateway doesn't send to UnifiedPush servers on http, on a port below 1024 other than 443, or in a
  private network (TL-NTF-016). Telement refuses the first two when a push app is chosen. It can't tell the third, so a
  push app with a server at home seems to work and gets nothing.
- Telement has no Firebase project yet, so Google Play builds have only UnifiedPush (TL-NTF-016).
- The keys that pushes through UnifiedPush are encrypted to are the UnifiedPush library's (TL-NTF-016). It keeps the
  private key encrypted with the Keystore, but the authentication secret in the clear in the app's private database,
  while the spec asks for secure storage for both. The homeserver and the gateway know that secret too, and alone it
  reads nothing.
- Upstream English strings that name Element's apps stay until Telement's English overrides arrive (TL-FND-019,
  milestone 3), which take the owner's wording (2026-12-20): "Be in your element" (`screen_onboarding_welcome_title`)
  becomes "Welcome to Telement"; `screen_room_timeline_legacy_call` ("Unsupported call. Ask if the caller can use the
  new Element X app.") becomes "Unsupported call. Ask if the caller can use Element Call."; the "Element Default" and
  "Element Fade" notification sounds become "Telement default" and "Telement fade".
- Maps still use Element X's MapTiler client and show only in builds with a MapTiler key (see
  [BUILDING.md](./BUILDING.md)). Telement's maps take the homeserver's advertised tile server (`m.tile_server` in
  `.well-known`, which Element X doesn't read), else OpenFreeMap, with no key or account (owner, 2026-12-20, TL-FND-009,
  TL-FND-011). Check OpenFreeMap's terms before building them.
- Upstream strings of features Telement removed stay in `localazy.xml`, which Telement never edits; nothing uses them
  and lint ignores them there. Among them are the "Element Pro required" error
  (`screen_change_server_error_element_pro_required_*`), the account provider allow-list's
  `screen_change_server_error_unauthorized_homeserver*`, and the Element Classic import's `screen_missing_key_backup_*`
  and `screen_onboarding_welcome_back`, which TL-FND-005 says to delete.
- OAuth login hasn't been tried against a server yet. The consent page shows `https://telement.hloth.dev/logo.png`,
  which must be served, and links to the site's root (TL-SEC-001).
- Open source licenses shows each library's license name and link, not its text, and lists no works that aren't Maven
  dependencies: the Rust crates in `libmatrix_sdk_ffi.so` and the rich text editor, Element Call's web bundle and
  libopus. TL-FND-013 asks for every text and notice; the Rust and Element Call notices wait for the first release.
- The Rust SDK's Sentry client is compiled into `libmatrix_sdk_ffi.so` (sdk-android). It stays off because the app
  passes no `SentryConfig` (`RustTracingService.kt`); removing it needs Telement's own SDK build (TL-FND-016). An
  upstream merge that passes the SDK a Sentry DSN again must drop it.
- A chat's Threads button and thread list mark unread threads only with the dot for activity, never with the accent one
  for notifications and mentions, as the Rust SDK keeps its counts per thread to itself (TL-ROM-004, TL-ROM-005). The
  dot goes by read receipts and only among the threads the chat has loaded: it leaves out older threads, threads started
  while the chat is open, and those whose last message is from before this session signed in. It looks only at a
  thread's last event: when that one was deleted, can't be decrypted or doesn't count as unread, an unread message
  before it gives no dot. A chat with only unread thread messages shows no counter, as on Desktop, and there is no
  "Threads activity".
- What is read or deleted on another device leaves its notification only after a push says that the unread count changed
  (TL-NTF-001, TL-NTF-016); the app then syncs for up to 10 seconds. No push rule matches a deletion, so a deleted
  message's text stays until the next such push or until the chat is read. With the app open, the Rust SDK syncs read
  receipts only for the chats on the screen.
- Only a read receipt closes a message's notification (TL-NTF-001). A chat answered on another device without one keeps
  its notification until it is opened. A receipt on a message that isn't in the notification is compared by time: in a
  thread, whose unread counts the Rust SDK keeps to itself, a message delivered late with an earlier time can close with
  it.
- The general notification, "You have new messages", which an app PIN puts in place of all others, is one per account
  and not one per chat (TL-NTF-001). A message leaves it once it can be shown or has a read receipt on it, not when it
  was deleted, when the receipt is on a later message or when its chat's other notification closes. It closes when the
  chat list opens, and a chat's messages leave it when that chat opens, those in its threads too.
- Android lists a notification only a moment after it is posted. When another one closes or loses a message in that
  moment, a message that was just added can go with it (TL-NTF-001).
- A silence set by another session reaches this device with the sync (TL-NTF-001), so one set while the app is closed
  can miss the first notification or call after it. Its end counts at once, unless the homeserver takes more than 3
  seconds to confirm it when a message arrives. The open notification settings show either within half a minute, as the
  Rust SDK's bindings don't tell when such account data changes.
- Notifications that were turned off here and on again on another device come back when the app is opened (TL-NTF-001,
  TL-NTF-016): without a pusher the closed app doesn't hear of it. The same goes for notifications that were turned on
  here without a connection, once the app was closed. Messages from before that aren't notified.
- Account data has no times, so this device can't always know who set its notification switch last (TL-NTF-001). A tap
  here counts until the homeserver has it for sure. So it also undoes, a silence as well as its end, what another device
  sets while this one is offline or has lost the answer to the tap, until its app is next opened with a connection. All
  devices then show the switch as the tap set it. The other way round, a request that the homeserver carries out only
  minutes after this device gave it up counts as set by another device.
- On a homeserver with MSC3881, which is off by default in Synapse, Desktop turns this device's pusher off instead of
  its switch (TL-NTF-016). It stays off, while the switch here still shows on, until Desktop turns it on again or the
  user turns the switch here off and on. New push keys, a new endpoint and another gateway turn it on too, as the Rust
  SDK can't register a pusher that is off.
- A pusher that the homeserver has dropped, as it does when the push gateway rejects it, comes back only once the app is
  opened with that account, and at most a day after it was last seen (TL-NTF-016). Until then nothing arrives.
- With several accounts, an experimental setting, all have to use the same push app (TL-NTF-016), as the UnifiedPush
  library keeps one for the whole phone. Choosing another one for one account takes it from the others without a word,
  and each time an account is opened it takes it back.
- A missed call on a silenced device leaves a silent notification, where Desktop shows nothing, on purpose (TL-NTF-001).
- A new push, a call's too, can still wait behind an older one's fetch when the system stops that fetch, as it does when
  the network changes, or restores it after killing the app (TL-NTF-016). It waits out the rest of that fetch's retry
  delay, at most 30 seconds at first and about two hours after many failures, unless another push comes. When the fetch
  fails because the session can't be restored, the pushes behind it wait for the next one.
- After pushes were lost, as when Google drops more than 100 that wait for a phone without a connection, messages in
  threads aren't told of (TL-NTF-016). One "You have new messages" then stands for the chats and invites without a
  notification of their own, but the Rust SDK's unread counts, which it goes by, leave out threads. So a chat whose
  missed messages are all in threads shows nothing, and one with others too leaves the notification once those are read.
  The homeserver's `GET /_matrix/client/v3/notifications` lists the missed messages one by one and could close this. Its
  `read` flag can't be used: Synapse sets it by the chat's receipt, not the thread's.
- Telement doesn't wake a push app that was never opened or was force-stopped (TL-NTF-016). Android leaves such apps out
  of broadcasts, and only the user is meant to bring them back, so Telement asks to open it. Switching to a push app
  that can't be set up leaves the previous one unregistered, as Telement and the UnifiedPush library keep one at a time.
  Who leaves the settings while a push app is being set up, and comes back before that ends, sees an error there until
  the settings are opened again.
- With "Enable notifications for this device" off, an incoming call doesn't show at all, while it should show without
  ringing as long as the app is open (TL-NTF-001, TL-NTF-016): the switch removes the pusher, and nothing on Android
  raises a call without a push.
- The app's badge is what the launcher makes of the notifications on the screen, as Android has no API for a number:
  each chat's notification counts as one. Unsent messages and chats whose notification was dismissed aren't in it
  (TL-NTF-002).
- The chat list previews a chat's newest message even when it is in a thread, where Desktop previews the newest one
  outside threads, as the Rust SDK's latest message doesn't say that it is in a thread (TL-LST-006).
- A chat can show as unread, sometimes with a large count, when its last read receipt covers the whole chat but is on a
  thread message, as a client without threads sends (Element X with its default settings, for one). With threads on, the
  Rust SDK looks for the receipt only among the messages outside threads. Opening the chat, or marking it as read here
  or on Desktop, clears it (TL-LST-014).
- The room directory still lists image pack rooms this device has never synced, as the Rust SDK gives directory results
  no room type (TL-LST-023). Telement's own pack rooms aren't in the directory (TL-STK-016), so only other clients'
  public ones show.
- An invite to an image pack room still notifies when the homeserver leaves the room's create event out of the invite,
  as nothing else tells its type (TL-LST-023).
- One picked file that is too large or can't be prepared keeps the files picked with it from being sent, and the preview
  can't leave a file out. Desktop offers to upload the others (TL-CMP-002).
- When sending several files stops partway, the preview still shows the ones already sent, though Send leaves them out.
  If Android ends the app while it sends in the background, the restored preview offers the files sent since the app was
  left again (TL-CMP-002).
- Stickers and live locations can't be forwarded, as in Element X (TL-ROM-014). Desktop forwards a sticker, and a live
  location's position as a pin.
- Polls are read and counted only under the unstable names `org.matrix.msc3381.poll.*`; the Rust SDK shows a poll under
  the stable `m.poll.*` as an unknown event (TL-ROM-021, TL-TML-037). No client writes those yet.
- The event that ends a poll has its text only in `org.matrix.msc1767.text`, without `body` and `msgtype`, as the Rust
  SDK writes it (TL-ROM-021).
- That text names the top answer only when the poll is ended in the chat itself while the app is connected; votes still
  arriving right after a reconnect may be missing. In a thread, in a part of the chat opened from a link, a pin or a
  quote, and offline, it is "The poll has ended.", as votes may be missing and the Rust SDK doesn't say when it has
  counted what it loads. Desktop loads all votes first (TL-ROM-021).
- A live location share has no `description`, which the Rust SDK's bindings don't take, and one with only the stable
  names in its content isn't read (TL-ROM-022). No client writes those yet.
- A dropped pin, forwarded locations included, is sent without its time (`org.matrix.msc3488.ts`), and with `m.mentions`
  only when it replies to someone else; a reply with the user's own location is sent without the time (TL-ROM-022,
  TL-TML-034). The Rust SDK's bindings take no more for them.
- Voice messages are sent without `org.matrix.msc1767.file` (TL-DAT-010), as the Rust SDK takes extra fields only before
  the upload, when the file has no URL yet. Element, and so Desktop, plays them from `url` or `file`.
- An edited reply keeps the quoted sender in its mentions (TL-TML-030, TL-TML-034), except when the chat hasn't loaded
  the reply itself, as after restoring the draft of an edit, or when the quoted message isn't loaded and the reply has
  no `m.mentions`. They were notified by the reply itself.
- `m.circle` (TL-DAT-009), legacy MSC2516 voice messages (TL-DAT-010) and the stable `m.location` and `m.asset` of
  shared locations (TL-ROM-022) are read in the timeline, and the first two in notifications too. The Rust SDK gives
  reply quotes and the chat list's latest message without their JSON, so there a video note flagged only with
  `m.circle` is an ordinary video, a legacy voice message an audio file, and a location with only stable names the
  sender's position, until ruma reads those names.
- When another device changes the same account data between Telement's read and its write, that change is lost, as the
  Matrix API has no condition to write under (TL-DAT-011, TL-DAT-013). That is usually a few hundred milliseconds. On a
  bad connection the Rust SDK sends the same content up to three times, so it can be up to two minutes, and longer when
  the phone sleeps meanwhile. Everything written before the read stays. Desktop has the same gap: it starts from its
  last synced copy and sends the content up to five times.
- Telement's own requests to the homeserver (`HomeserverApi`, TL-DAT-013) fail with some homeservers the Rust SDK works
  with. Android blocks them to plain http, except for `localhost`, onion addresses and the local domains in the app's
  `network_security_config.xml`; an address like `http://192.168.1.2` isn't among them. And they follow no redirects, so
  that the access token stays with the homeserver of the session. There, emoji picked on Android don't go into the emoji
  history (TL-DAT-017), and the user's other sessions neither show nor change this device's notification switch
  (TL-NTF-001).
- Element X, also its newest version, knows only the older emoji history, `io.element.recent_emoji` (TL-DAT-017). On the
  same account it shows and counts its own, without the emoji picked in Telement. Telement shows both, but takes the
  higher total of an emoji and not the sum, as the older history was copied from the same uses.
- A room's choice of which media show (TL-MED-009) that was made on another device reaches an open chat only when the
  app returns to the foreground, the network changes or the chat opens again, as the Rust SDK's bindings don't sync a
  room's account data. Until the homeserver answers, usually within a second, the last known choice counts, so media
  hidden elsewhere can still show that long. On the homeservers where Telement's own requests fail (above), a room's
  choice stays unknown and its media stay hidden, except the user's own and those shown one by one.
- An account's choice of which media show (TL-MED-009) that was made on another device reaches notifications with the
  sync that follows a push, at most once a minute (`SyncOnNotifiableEvent`), so the first picture after the change can
  still show. A room's choice counts at once, as the homeserver is asked before a picture shows. A notification that is
  shown already keeps its picture when media get hidden.
- Hidden media show Element X's dark box with a Show button (TL-MED-009). The gray placeholder that names what it hides,
  `Show image` and so on, comes with Milestones 3 and 4.
- Which sticker packs are on for every room, and the legacy personal pack, change here within half a minute when another
  device changes them, or when the app returns to the foreground (TL-STK-003), as the Rust SDK's bindings don't tell
  when such account data changes.
- The Rust SDK never asks the homeserver for packs under MSC2545's name `im.ponies.room_emotes`, as Cinny, FluffyChat
  and Nheko write them, so Telement does with a sliding sync request of its own (`MatrixClient.fetchRoomStateEvents`,
  TL-STK-003). It gets all of them each time, so it asks when packs are opened or the app returns to the foreground,
  and otherwise only every 10 minutes: a change to such a copy can take that long to show. They are missing until the
  first answer after a start, as offline, and where Telement's own requests fail (above), take more than a minute or
  bring more than 8 MB. By its code Synapse answers such a request, but it hasn't been tried with any homeserver yet,
  and other kinds of them are unchecked.
- A sticker pack that was redacted, not deleted with empty content as apps do, stays until the packs are opened again,
  and for good when the redaction came while the app was away and other messages followed (TL-STK-003), as to the Rust
  SDK a redaction isn't a change of the room's state.
- Of the packs in an open room and in each of its spaces only the first 4 MB are read, about 70 full packs, and of the
  spaces a room names as its canonical ones only 20 are looked at (TL-STK-003). Others write those, and any number of
  them would use up the phone's memory. The user's own packs and those that are on for every room have no limit.
- WebM stickers (TL-STK-013) haven't played on a device or an emulator yet, only against fake decoders in unit tests:
  the look, the speed and the behavior of the phones' own decoders are unchecked. `MediaCodecVp9DecoderTest` in
  `:telement:libraries:webmsticker` checks the decoders of a connected phone and is run by hand.
- At most 6 WebM stickers play at once, 2 on phones with little memory and fewer while pictures come late; the others
  wait for their turn on their first or last picture. The ones on the screen share 16 MiB for their files and alpha (8
  on phones with little memory), and those beyond stay on their first picture.
- A WebM sticker within TL-STK-013's limits still doesn't play when its alpha takes more than 3 MiB compressed, which
  long or large ones with detailed edges reach, or when a phone needs more than 10 s to load it, 30 s for a long one.
- Without a still, a WebM sticker shows only its blurhash, if any, where TL-STK-013 asks for its first picture: in the
  two cases above, when its file is over 1 MiB or 1024px or isn't 8-bit 4:2:0 VP9, and when no decoder of the phone can
  play it. Android 10 to 13's software decoder takes only even sizes.
- WebM stickers loop even under the system's reduced motion, and start over when they come back on the screen, where
  TL-STK-010 lets them resume.

## Decision log

| Date       | Decision                                                                                                                                                           | Details                                                           |
| ---------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------ | ----------------------------------------------------------------- |
| 2026-12-18 | The app ID is `dev.hloth.telement`; debug and nightly keep Element X's `.debug` and `.nightly` suffixes.                                                           | TL-FND-004                                                        |
| 2026-12-18 | No release before the last milestone. Store listing, Rust and Element Call notices, release signing and Paparazzi recording wait for it.                           | TL-FND-012, TL-FND-013                                            |
| 2026-12-18 | Push stays as Element X has it until Milestone 2; pushers use the app ID `dev.hloth.telement.android`.                                                             | TL-FND-010, TL-NTF-016                                            |
| 2026-12-18 | Element X's Element Classic session import is deleted.                                                                                                             | TL-FND-018                                                        |
| 2026-12-18 | Android has no log export; Element X's log viewing and sharing goes with the bug report screen.                                                                    | TL-FND-017                                                        |
| 2026-12-18 | Element X's login parameters (`account_provider` and `login_hint`) are deleted with Element's login links; Telement's own links would rebuild them.                | TL-SEC-002, TL-NTF-015                                            |
| 2026-12-18 | Telement's modules are under `telement/` with package root `dev.hloth.telement`; files in upstream modules use a `telement` subpackage. Default, owner may revise. | [Layout](#module-and-package-layout)                              |
| 2026-12-18 | Debug and nightly use the same Telement icon. Default, owner may revise.                                                                                           | TL-FND-008                                                        |
| 2026-12-18 | Maps stay off in builds without a MapTiler key. Default, replaced on 2026-12-20.                                                                                   | TL-FND-009, TL-FND-011                                            |
| 2026-12-19 | Element's enterprise hooks are deleted, with what they switched; Telement hardcodes the open source build's answers.                                               | TL-FND-002, TL-DAT-014                                            |
| 2026-12-19 | Element's German translation screenshots and their viewer are deleted; Telement keeps English baselines only.                                                      | TL-FND-002                                                        |
| 2026-12-20 | Telegram for Android is Android's reference for gestures, menus, sheets and navigation; colors, shapes and wording stay Telement's.                                | [Platform conventions][pg-conventions]                            |
| 2026-12-20 | Milestone 2 (interop and push) comes next.                                                                                                                         | [Milestones][pg-milestones]                                       |
| 2026-12-20 | None of Element Web's features Element X lacks for now (multiple accounts, widgets, slash commands); threads are on by default.                                    | [Q1, Q25][pg-questions]; TL-FND-001, TL-CMP-006                   |
| 2026-12-20 | Telement ships on Google Play and as a build without Google services for F-Droid or Forgejo.                                                                       | [Q3][pg-questions]                                                |
| 2026-12-20 | A version is Element X's plus Telement's release number (26.12.3-1); release tags are `telement-android-v26.12.3-1`.                                               | [Q5][pg-questions]; TL-FND-012                                    |
| 2026-12-20 | Telement never looks at Google Play's crash reports, and its privacy text doesn't mention them. Signing keys stay offline on the owner's Mac, never in CI.         | [Q6, Q7][pg-questions]; TL-FND-014, TL-FND-016                    |
| 2026-12-20 | Milestone 2's push uses the newest encrypted push format of an MSC that homeservers can support, through Telement's gateway at `telement.hloth.dev`.               | [Q8][pg-questions]; TL-NTF-016, TL-DAT-018                        |
| 2026-12-20 | `telement.hloth.dev` serves `assetlinks.json`, so its links open the app, and its root stops returning 404.                                                        | [Q9][pg-questions]; TL-FND-007, TL-NTF-015                        |
| 2026-12-20 | Android builds the Telegram account import too, in the last milestone; its own questions are settled then.                                                         | [Q11][pg-questions]; TL-TGM-001, TL-TGM-010                       |
| 2026-12-20 | Maps use the homeserver's advertised tile server, else OpenFreeMap, which needs no key or account; no MapTiler key. Check OpenFreeMap's terms first.               | TL-FND-009, TL-FND-011                                            |
| 2026-12-20 | `screen_onboarding_welcome_title` says "Welcome to Telement"; the notification sounds are "Telement default" and "Telement fade".                                  | TL-FND-005, TL-FND-019                                            |
| 2026-12-20 | `screen_room_timeline_legacy_call` says "Unsupported call. Ask if the caller can use Element Call."                                                                | TL-FND-005, TL-FND-019                                            |
| 2026-12-20 | Phones use the system font (Roboto) at the system font scale, native menus with the check at the row's end, and the system's Noto Color Emoji.                     | [Q12 to Q14][pg-questions]; TL-FND-027, TL-FND-035, TL-FND-055    |
| 2026-12-20 | Fields and search are native, styled like Telegram for Android's, not Desktop's. The online dot shows when the server delivers presence, never polled.             | [Q15, Q16][pg-questions]; TL-FND-039, TL-FND-040, TL-FND-045      |
| 2026-12-20 | A strip of space tabs, "All chats" first, sits above the chat list, with the filter chips under it.                                                                | [Q17, Q18][pg-questions]; TL-LST-024, TL-ROM-008, TL-LST-002      |
| 2026-12-20 | Chat rows (option A): full-width pressed shading, with Desktop's sizes: 72dp rows, 48dp avatars, two preview lines.                                                | [Q19][pg-questions]; TL-LST-004, TL-LST-005                       |
| 2026-12-20 | Times follow the account's `showTwelveHourTimestamps` when set, else the system's 12 or 24 hours.                                                                  | [Q20][pg-questions]; TL-LST-010                                   |
| 2026-12-20 | Long press selects chats, with actions for all of them in the top bar; swiping left runs one action chosen in Settings: mute, pin or mark as read.                 | [Q21][pg-questions]; TL-LST-014                                   |
| 2026-12-20 | Incoming calls ring as system calls; other toasts show only at the top of the chat list.                                                                           | [Q22][pg-questions]; TL-LST-016                                   |
| 2026-12-20 | New chat (option A): a floating pencil button opens New message, with New room, Explore rooms and Dial pad (if the server has calls) above recent people.          | [Q23][pg-questions]; TL-LST-018                                   |
| 2026-12-20 | The encrypted search notice says "Encrypted messages are found from the time this device started indexing them."                                                   | [Q24][pg-questions]; TL-LST-022                                   |
| 2026-12-20 | Recording uses the platform's touch slop, with haptics on start, lock and cancel.                                                                                  | [Q26][pg-questions]; TL-CMP-011                                   |
| 2026-12-20 | Video messages start on the front camera, with a flip button, and a locked recording can be reviewed before sending.                                               | [Q38][pg-questions]; TL-MED-013                                   |
| 2026-12-20 | Sender names go inside the bubble. Bubbles take Telegram's phone width on phones, measured on a 360dp phone; tablets keep Desktop's rule.                          | [Q27, Q28][pg-questions]; TL-TML-002, TL-TML-003                  |
| 2026-12-20 | Voice waveforms fit the bubble's width. Typing shows in the header's subtitle on phones; tablets keep the timeline row.                                            | [Q29, Q30][pg-questions]; TL-TML-011, TL-TML-017                  |
| 2026-12-20 | A "Select text" menu item opens a message's text for selection; double tap sends the quick reaction chosen in Settings, a heart by default.                        | [Q31, Q32][pg-questions]; TL-TML-019, TL-TML-020                  |
| 2026-12-20 | An open chat in the foreground counts as read on phones.                                                                                                           | [Q33][pg-questions]; TL-TML-026                                   |
| 2026-12-20 | Desktop first: notifications use the chat list's wording, reply quotes follow the sticker modes, Room settings › Stickers leaves out packs without stickers.       | [Q34, Q40, Q41][pg-questions]; TL-NTF-001, TL-STK-010, TL-STK-021 |
| 2026-12-20 | The upload shortcut (Ctrl+Shift+U) is fixed upstream first; Android doesn't list it until then.                                                                    | [Q35][pg-questions]; TL-CMP-018                                   |
| 2026-12-20 | With autoplay off, a GIF's first tap plays it in place and the next opens the viewer. A video message keeps its sound in the background.                           | [Q37, Q39][pg-questions]; TL-MED-010, TL-MED-023                  |
| 2026-12-20 | Copied sticker packs match Desktop: copies keep `imported_from`.                                                                                                   | [Q43][pg-questions]; TL-DAT-003                                   |
| 2026-12-20 | The room header's title and avatar open Room info; it shows the call button and an overflow with Search, Threads and People.                                       | [Q44][pg-questions]; TL-ROM-005                                   |
| 2026-12-20 | New groups keep Element's order: name, topic, privacy, then invites.                                                                                               | [Q45][pg-questions]; TL-ROM-020                                   |
| 2026-12-20 | Android ticks a parity entry's box once the entry is merged and tested on `main`.                                                                                  | [Parity legend][parity-legend]                                    |
| 2026-12-20 | iOS questions wait for an iOS port: icon variants and room emoticons in reactions. Android adds no room emoticons to its reaction picker.                          | [Q10, Q42][pg-questions]; TL-FND-008, TL-STK-021                  |
| 2026-12-21 | Element's `LICENSE-COMMERCIAL` is removed from Android and Desktop; upstream's file headers are left as they are.                                                  | [License](#license); TL-FND-013                                   |
| 2026-12-21 | Fields the Rust SDK doesn't read come from each sticker, video, audio and location item's latest JSON, read once; an edit counts by its `m.new_content`.           | TL-DAT-007 to TL-DAT-010, TL-ROM-022                              |
| 2026-12-21 | Chat list previews and reply quotes drop plain text reply fallbacks (first line starting `> <@` or `> * <@`), reply or not, unless no text would be left.          | TL-TML-034                                                        |
| 2026-12-21 | A vote in a poll has one answer and a new one replaces it, whatever another client's `max_selections` says.                                                        | TL-ROM-021                                                        |
| 2026-12-21 | Telement makes its own requests with the session's token (`HomeserverApi`) for what the Rust SDK's bindings lack. No SDK build of its own (owner).                 | TL-DAT-013, TL-DAT-017                                            |
| 2026-12-22 | WebM stickers play through Telement's own WebM reader and Android's VP9 decoder, not libvpx. Their alpha is decoded once and kept compressed in memory.            | TL-STK-013                                                        |
| 2026-12-22 | A video sticker that isn't WebM shows its still, else a file. Transparent stickers lose Element X's white background and their blurhash once they show.            | TL-STK-013                                                        |
| 2026-12-22 | A received WebM sticker over 1 MiB, 1024px or 600 frames doesn't play; its still shows, else its first picture where that is safe.                                 | TL-STK-013                                                        |
| 2026-12-22 | A device silenced by another session never rings; incoming and missed calls still show there, without sound or vibration (owner).                                  | TL-NTF-001                                                        |
| 2026-12-22 | Several picked files are sent as one message each (owner), in the order picked, all replies when the composer replies, as on Desktop.                              | TL-CMP-002                                                        |
| 2026-12-23 | Every push gets fetch work of its own, appended. Never take `KEEP` for it (element-x-android#8424): it would drop pushes that arrive during a fetch.               | TL-NTF-016                                                        |
| 2026-12-23 | A push app that can't be set up stays the chosen one and is tried again at every start. It counts as set up once the homeserver has its pusher.                    | TL-NTF-016                                                        |
| 2026-12-23 | Release builds are unsigned. They carry no list of the app's libraries for Google, so Play Console doesn't warn about old ones.                                    | TL-FND-012                                                        |
| 2026-12-23 | Release files come from `telement/reproducible/build.sh`, which must give the same ones on every machine. Plain Gradle builds differ, such as in the branch name.  | TL-FND-012                                                        |
| 2026-12-23 | A caption goes with the first of several picked files. Android's own choice, as Desktop sends files without captions. Default, owner may revise.                   | TL-CMP-002                                                        |
| 2026-12-24 | Whoever sets a device's notification switch last counts, on the device or elsewhere, and a tap made offline is told later. Default, owner may revise.              | TL-NTF-001                                                        |
| 2026-12-24 | Every pusher names Telement's gateway at `telement.hloth.dev`, with the keys that pushes are encrypted to. A push app needs a server on https that it can reach.   | TL-NTF-016, TL-DAT-018                                            |
| 2026-12-24 | Media stay hidden while the room's own choice of which media show isn't known, instead of following the account's. Owner's decision.                               | TL-MED-009                                                        |
| 2026-12-24 | A room's choice of which media show is in its notification settings, below the notification mode, as on Desktop. Element X has no such choice.                     | TL-MED-009                                                        |
| 2026-12-24 | A reaction that is a picture is an icon where the room hides media. A tap shows it, and only the next one reacts. Default, owner may revise.                       | TL-MED-009                                                        |
| 2026-12-24 | Telement asks for the notification permission a second time once per device, whichever account sends the first message. Default, owner may revise.                 | TL-NTF-001                                                        |

[pg-questions]: https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/porting-guide.md#open-questions
[pg-conventions]: https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/porting-guide.md#platform-conventions
[pg-milestones]: https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/porting-guide.md#milestones
[parity-legend]: https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/README.md#parity-legend

## Upstream merge log

- `v26.12.3`: the fork point. `main` is the tag plus the `.lfsconfig` commit.
