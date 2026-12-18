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
    namespace = "dev.hloth.telement.features.license.test"
}

dependencies {
    implementation(projects.telement.features.license.api)
    implementation(projects.libraries.architecture)
    implementation(projects.tests.testutils)
}
