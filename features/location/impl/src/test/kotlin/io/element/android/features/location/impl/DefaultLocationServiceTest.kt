/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.location.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.features.location.api.buildTimeMapTilerConfig
import org.junit.Test

class DefaultLocationServiceTest {
    // Telement: the homeserver can't provide a config (TL-FND-011)
    @Test
    fun `the build time config is used`() {
        val locationService = DefaultLocationService()
        assertThat(locationService.mapTilerConfig.value).isEqualTo(buildTimeMapTilerConfig())
        assertThat(locationService.isServiceAvailable().value).isEqualTo(buildTimeMapTilerConfig() != null)
    }
}
