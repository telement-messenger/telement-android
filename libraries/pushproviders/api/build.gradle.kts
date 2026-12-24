/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
plugins {
    id("io.element.android-compose-library")
}

android {
    namespace = "io.element.android.libraries.pushproviders.api"
}

dependencies {
    implementation(projects.libraries.core)
    implementation(projects.libraries.matrix.api)
    // Telement: what the user can do about a push app that can't be set up (TL-NTF-016)
    implementation(projects.telement.libraries.uiStrings)
    // The keys that a pusher has its pushes encrypted to
    api(projects.telement.libraries.pushcrypto)
}
