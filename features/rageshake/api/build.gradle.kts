/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
plugins {
    // Telement: only the local log files are left, with no UI (TL-FND-017)
    id("io.element.android-library")
}

android {
    namespace = "io.element.android.features.rageshake.api"
}

dependencies {
    implementation(projects.libraries.matrix.api)
}
