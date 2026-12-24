#!/usr/bin/env bash

# Copyright 2026 Viktor Shchelochkov
#
# SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
# Please see LICENSE files in the repository root for full details.

# Builds a release from the source on stdin into /out. build.sh runs it in the container.
set -euo pipefail
: "${COMMIT:?}"

readonly source=/telement
mkdir "$source"
tar -x -C "$source"
cd "$source"

# With another value no push app would hand out an endpoint, so nobody with UnifiedPush would be notified
grep -Eq 'VAPID_PUBLIC_KEY = "B[A-Za-z0-9_-]{86}"' telement/appconfig/src/main/kotlin/dev/hloth/telement/appconfig/PushConfig.kt || {
    echo "VAPID_PUBLIC_KEY in PushConfig.kt isn't the push gateway's public key" >&2
    exit 1
}

# The build asks git for its commit. A repository with only a detached HEAD answers like a checkout of the commit
git init --quiet
echo "$COMMIT" > .git/HEAD

# Two calls, as one that builds a bundle makes no APK per processor type. Kotlin compiles inside Gradle's process, as with
# one of its own the build takes 18 GB of memory instead of 12, and GitHub's machines have 16
for task in :app:assembleFdroidRelease :app:bundleGplayRelease; do
    ./gradlew --no-build-cache -Pandroid.builder.sdkDownload=false -Pkotlin.compiler.execution.strategy=in-process "$task"
done

cd app/build/outputs
version=$(sed -n '/"versionName"/{s/.*: "\(.*\)".*/\1/p;q;}' apk/fdroid/release/output-metadata.json)
readonly name="telement-android-v$version"
for abi in arm64-v8a armeabi-v7a x86 x86_64; do
    cp "apk/fdroid/release/app-fdroid-$abi-release-unsigned.apk" "/out/$name-$abi-unsigned.apk"
done
cp bundle/gplayRelease/app-gplay-release.aab "/out/$name-google-play.aab"
cd /out
# The folder may hold other releases or signed APKs
sha256sum -- "$name"-*-unsigned.apk "$name-google-play.aab" | tee SHA256SUMS
