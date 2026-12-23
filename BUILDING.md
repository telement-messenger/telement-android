# Building Telement for Android

Use JDK 21:

```sh
export JAVA_HOME=/path/to/jdk-21
./gradlew :app:assembleGplayDebug    # or :app:assembleFdroidDebug, without Google Play services
```

On a machine with 16 GB of memory, run one Gradle build at a time with capped memory, and stop the daemons when done:

```sh
./gradlew --max-workers=4 -Dorg.gradle.jvmargs="-Xmx4g -XX:+UseG1GC -Dfile.encoding=UTF-8" -Pkotlin.daemon.jvmargs=-Xmx2g <tasks>
./gradlew --stop
```

Release builds need `-Xmx8g` instead of `-Xmx4g`, so close other apps first on a machine with 16 GB. Their APKs are unsigned. To try one, sign it with `apksigner` from the Android SDK's build tools: `apksigner sign --ks app/signature/debug.keystore --ks-pass pass:android <apk>`.

Maps need a MapTiler key in the environment variables `ELEMENT_ANDROID_MAPTILER_API_KEY`, `ELEMENT_ANDROID_MAPTILER_LIGHT_MAP_ID` and `ELEMENT_ANDROID_MAPTILER_DARK_MAP_ID`, or `services.maptiler.apikey`, `services.maptiler.lightMapId` and `services.maptiler.darkMapId` in `local.properties`. Without a key, locations show as a blurred placeholder and location sharing is hidden. Telement ships no MapTiler key, and none goes in git.

Firebase push needs Telement's own Firebase project, with one Android app per build type: `TELEMENT_ANDROID_FIREBASE_PROJECT_ID`, `TELEMENT_ANDROID_FIREBASE_SENDER_ID`, `TELEMENT_ANDROID_FIREBASE_API_KEY`, `TELEMENT_ANDROID_FIREBASE_APP_ID`, `TELEMENT_ANDROID_FIREBASE_APP_ID_DEBUG` and `TELEMENT_ANDROID_FIREBASE_APP_ID_NIGHTLY` in the environment, or `telement.firebase.projectId`, `telement.firebase.senderId`, `telement.firebase.apiKey`, `telement.firebase.appId`, `telement.firebase.appIdDebug` and `telement.firebase.appIdNightly` in `local.properties`. Unless all six are set, Google Play builds have only UnifiedPush, which needs a distributor app such as ntfy. None of them goes in git.
