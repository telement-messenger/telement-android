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

Maps need a MapTiler key in the environment variables `ELEMENT_ANDROID_MAPTILER_API_KEY`, `ELEMENT_ANDROID_MAPTILER_LIGHT_MAP_ID` and `ELEMENT_ANDROID_MAPTILER_DARK_MAP_ID`, or `services.maptiler.apikey`, `services.maptiler.lightMapId` and `services.maptiler.darkMapId` in `local.properties`. Without a key, locations show as a blurred placeholder and location sharing is hidden. Telement ships no MapTiler key, and none goes in git.
