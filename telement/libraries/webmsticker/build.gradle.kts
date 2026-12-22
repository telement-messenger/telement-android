import extension.testCommonDependencies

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
    namespace = "dev.hloth.telement.libraries.webmsticker"

    sourceSets {
        // The device tests decode the unit tests' files.
        getByName("androidTest").resources.directories.add("src/test/resources")
    }
}

dependencies {
    implementation(libs.coil)
    implementation(libs.coroutines.core)

    testCommonDependencies(libs)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.coroutines.core)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.truth)
}
