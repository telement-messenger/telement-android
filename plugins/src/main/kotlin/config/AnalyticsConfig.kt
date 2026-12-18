/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package config

sealed interface AnalyticsConfig {
    data class Enabled(
        val withPosthog: Boolean,
    ) : AnalyticsConfig {
        init {
            // Telement: PostHog is the only analytics provider left (TL-FND-016)
            require(withPosthog) {
                "At least one analytics provider must be enabled"
            }
        }
    }

    object Disabled : AnalyticsConfig
}
