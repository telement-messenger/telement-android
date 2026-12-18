/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

import extension.AssetCopyTask
import extension.setupDependencyInjection
import extension.testCommonDependencies

plugins {
    id("io.element.android-compose-library")
}

android {
    namespace = "dev.hloth.telement.features.license.impl"
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

setupDependencyInjection()

// The AGPL-3.0 text is the repository's LICENSE, so it isn't copied into git
androidComponents {
    onVariants { variant ->
        val copyLicenseTask = tasks.register<AssetCopyTask>("copy${variant.name.replaceFirstChar(Char::titlecase)}LicenseToAssets") {
            inputFile.set(isolated.rootProject.projectDirectory.file("LICENSE"))
            targetFileName.set("LICENSE-AGPL-3.0")
        }
        variant.sources.assets?.addGeneratedSourceDirectory(copyLicenseTask, AssetCopyTask::outputDirectory)
    }
}

dependencies {
    implementation(projects.libraries.architecture)
    implementation(projects.libraries.core)
    implementation(projects.libraries.designsystem)
    implementation(projects.libraries.di)
    implementation(projects.libraries.uiStrings)
    api(projects.telement.features.license.api)

    testCommonDependencies(libs)
    testImplementation(projects.telement.appconfig)
}
