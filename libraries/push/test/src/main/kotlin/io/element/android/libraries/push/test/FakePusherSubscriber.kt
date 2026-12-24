/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.test

import dev.hloth.telement.libraries.pushcrypto.PushKeySet
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.pushproviders.api.PusherSubscriber
import io.element.android.tests.testutils.lambda.lambdaError

class FakePusherSubscriber(
    private val registerPusherResult: (MatrixClient, String, String, PushKeySet) -> Result<Unit> = { _, _, _, _ -> lambdaError() },
    private val unregisterPusherResult: (MatrixClient, String, String) -> Result<Unit> = { _, _, _ -> lambdaError() },
    private val removeOldPushersResult: (MatrixClient) -> Unit = { lambdaError() },
) : PusherSubscriber {
    // Telement: with the keys that pushes are encrypted to (TL-NTF-016)
    override suspend fun registerPusher(matrixClient: MatrixClient, pushKey: String, gateway: String, keys: PushKeySet): Result<Unit> {
        return registerPusherResult(matrixClient, pushKey, gateway, keys)
    }

    override suspend fun unregisterPusher(matrixClient: MatrixClient, pushKey: String, gateway: String): Result<Unit> {
        return unregisterPusherResult(matrixClient, pushKey, gateway)
    }

    override suspend fun removeOldPushers(matrixClient: MatrixClient) = removeOldPushersResult(matrixClient)
}
