/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

import config.AnalyticsConfig
import config.BuildTimeConfig
import config.PushProvidersConfig

object ModulesConfig {
    val pushProvidersConfig = PushProvidersConfig(
        includeFirebase = BuildTimeConfig.PUSH_CONFIG_INCLUDE_FIREBASE,
        includeUnifiedPush = BuildTimeConfig.PUSH_CONFIG_INCLUDE_UNIFIED_PUSH,
    )

    fun analyticsConfig(isEnterpriseBuild: Boolean): AnalyticsConfig = if (isEnterpriseBuild) {
        // Is Posthog configuration available?
        val withPosthog = BuildTimeConfig.SERVICES_POSTHOG_APIKEY.isNullOrEmpty().not() &&
            BuildTimeConfig.SERVICES_POSTHOG_HOST.isNullOrEmpty().not()
        // Telement: no Sentry (TL-FND-016)
        if (withPosthog) {
            println("Analytics enabled with Posthog")
            AnalyticsConfig.Enabled(
                withPosthog = withPosthog,
            )
        } else {
            println("Analytics disabled")
            AnalyticsConfig.Disabled
        }
    } else {
        println("Analytics enabled with Posthog")
        AnalyticsConfig.Enabled(
            withPosthog = true,
        )
    }
}
