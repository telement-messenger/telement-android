/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.location.test

import io.element.android.features.location.api.MapTilerConfig

fun aMapTilerConfig( // Telement: moved here from the enterprise test fixtures (TL-FND-011)
    apiKey: String = "test_api_key",
    baseUrl: String? = null,
    lightStyleId: String? = null,
    darkStyleId: String? = null,
) = MapTilerConfig(
    apiKey = apiKey,
    baseUrl = baseUrl,
    lightStyleId = lightStyleId,
    darkStyleId = darkStyleId,
)
