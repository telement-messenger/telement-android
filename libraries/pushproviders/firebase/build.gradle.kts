/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:Suppress("UnstableApiUsage")

import config.telement.firebaseProject
import extension.setupDependencyInjection
import extension.testCommonDependencies

plugins {
    id("io.element.android-library")
}

android {
    namespace = "io.element.android.libraries.pushproviders.firebase"

    buildFeatures {
        resValues = true
    }

    // Telement: the strings FirebaseApp starts from come from Telement's own project, never from git (TL-FND-011)
    val firebaseProject = project.firebaseProject()
    if (firebaseProject != null) {
        defaultConfig {
            resValue("string", "project_id", firebaseProject.projectId)
            resValue("string", "gcm_defaultSenderId", firebaseProject.senderId)
            resValue("string", "google_api_key", firebaseProject.apiKey)
        }
    }

    buildTypes {
        getByName("debug") {
            firebaseProject?.let { resValue("string", "google_app_id", it.debugAppId) }
        }
        getByName("release") {
            consumerProguardFiles("consumer-rules.keep")
            firebaseProject?.let { resValue("string", "google_app_id", it.releaseAppId) }
        }
        register("nightly") {
            consumerProguardFiles("consumer-rules.keep")
            matchingFallbacks += listOf("release")
            firebaseProject?.let { resValue("string", "google_app_id", it.nightlyAppId) }
        }
    }
}

setupDependencyInjection()

dependencies {
    implementation(libs.androidx.corektx)
    implementation(projects.libraries.architecture)
    implementation(projects.libraries.core)
    implementation(projects.libraries.di)
    implementation(projects.libraries.matrix.api)
    implementation(projects.libraries.push.api)
    implementation(projects.libraries.sessionStorage.api)
    implementation(projects.libraries.troubleshoot.api)
    implementation(projects.services.toolbox.api)

    implementation(projects.libraries.pushstore.api)
    implementation(projects.libraries.pushproviders.api)
    // The keys that Telement's gateway encrypts pushes to (TL-NTF-016)
    implementation(projects.libraries.cryptography.api)
    implementation(projects.telement.appconfig)
    implementation(projects.telement.libraries.pushcrypto)

    api(platform(libs.google.firebase.bom))
    api("com.google.firebase:firebase-messaging") {
        exclude(group = "com.google.firebase", module = "firebase-core")
        exclude(group = "com.google.firebase", module = "firebase-analytics")
        exclude(group = "com.google.firebase", module = "firebase-measurement-connector")
    }

    testCommonDependencies(libs)
    testImplementation(projects.libraries.cryptography.impl)
    testImplementation(projects.libraries.cryptography.test)
    testImplementation(projects.libraries.matrix.test)
    testImplementation(projects.libraries.push.test)
    testImplementation(projects.libraries.pushproviders.test)
    testImplementation(projects.libraries.pushstore.test)
    testImplementation(projects.libraries.sessionStorage.test)
    testImplementation(projects.libraries.troubleshoot.test)
    testImplementation(projects.services.toolbox.test)
}
