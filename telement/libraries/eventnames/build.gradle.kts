/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

import extension.setupDependencyInjection
import extension.testCommonDependencies

plugins {
    id("io.element.android-library")
}

android {
    namespace = "dev.hloth.telement.libraries.eventnames"
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

setupDependencyInjection()

dependencies {
    api(projects.telement.libraries.wire)
    implementation(projects.telement.libraries.uiStrings)
    implementation(projects.services.toolbox.api)

    testCommonDependencies(libs)
    testImplementation(projects.services.toolbox.impl)
}
