/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

plugins {
    id("io.element.android-library")
}

android {
    namespace = "dev.hloth.telement.libraries.wire"
}

dependencies {
    api(libs.serialization.json)
    implementation(libs.sigpwned.emoji4j)

    testImplementation(libs.test.junit)
    testImplementation(libs.test.truth)
}
