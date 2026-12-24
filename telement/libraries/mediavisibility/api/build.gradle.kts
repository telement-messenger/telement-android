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
    namespace = "dev.hloth.telement.libraries.mediavisibility.api"
}

dependencies {
    api(libs.coroutines.core)
    api(libs.kotlinx.collections.immutable)
    api(projects.libraries.matrix.api)

    testImplementation(libs.coroutines.test)
    testImplementation(libs.test.junit)
    testImplementation(libs.test.truth)
    testImplementation(projects.libraries.matrix.test)
    testImplementation(projects.telement.libraries.mediavisibility.test)
}
