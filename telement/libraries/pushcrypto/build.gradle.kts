/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

plugins {
    id("io.element.android-library")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "dev.hloth.telement.libraries.pushcrypto"
}

dependencies {
    implementation(libs.google.tink)
    implementation(libs.serialization.json)
    // Has the decryption of Web Push messages in its copy of Tink's apps-webpush
    implementation(libs.unifiedpush)
    implementation(projects.libraries.core)

    testImplementation(libs.test.junit)
    testImplementation(libs.test.truth)
    testImplementation(projects.libraries.pushproviders.test)
}
