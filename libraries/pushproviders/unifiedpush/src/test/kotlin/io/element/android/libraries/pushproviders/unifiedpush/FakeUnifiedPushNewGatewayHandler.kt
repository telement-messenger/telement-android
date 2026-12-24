/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush

import dev.hloth.telement.libraries.pushcrypto.PushKeySet
import io.element.android.tests.testutils.lambda.lambdaError

class FakeUnifiedPushNewGatewayHandler(
    private val handleResult: (String, String, String, PushKeySet) -> Result<Unit> = { _, _, _, _ -> lambdaError() },
    private val refuseResult: (String) -> Result<Unit> = { lambdaError() },
) : UnifiedPushNewGatewayHandler {
    // Telement: with the keys that pushes are encrypted to (TL-NTF-016)
    override suspend fun handle(endpoint: String, pushGateway: String, clientSecret: String, keys: PushKeySet): Result<Unit> {
        return handleResult(endpoint, pushGateway, clientSecret, keys)
    }

    override suspend fun refuse(clientSecret: String): Result<Unit> = refuseResult(clientSecret)
}
