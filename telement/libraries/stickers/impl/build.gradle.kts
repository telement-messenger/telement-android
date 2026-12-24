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
    namespace = "dev.hloth.telement.libraries.stickers.impl"
}

setupDependencyInjection()

dependencies {
    api(projects.telement.libraries.stickers.api)
    implementation(libs.coroutines.core)
    implementation(libs.kotlinx.collections.immutable)
    implementation(projects.libraries.core)
    implementation(projects.libraries.di)
    implementation(projects.libraries.matrix.api)
    implementation(projects.services.appnavstate.api)
    implementation(projects.services.toolbox.api)
    implementation(projects.telement.libraries.accountdata.api)
    implementation(projects.telement.libraries.wire)

    testCommonDependencies(libs)
    testImplementation(projects.libraries.matrix.test)
    testImplementation(projects.services.appnavstate.test)
    testImplementation(projects.services.toolbox.test)
    testImplementation(projects.telement.libraries.accountdata.test)
}
