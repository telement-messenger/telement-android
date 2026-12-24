/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase.telement

import dev.hloth.telement.libraries.pushcrypto.WebPushKeys
import io.element.android.libraries.pushproviders.test.telement.GatewayMessages
import io.element.android.tests.testutils.lambda.lambdaError

class FakeFirebasePushKeys(
    private var keys: WebPushKeys? = GatewayMessages.phone(),
    private val makeKeys: () -> Result<WebPushKeys> = { lambdaError() },
) : FirebasePushKeys {
    override suspend fun get(): WebPushKeys? = keys

    override suspend fun getOrCreate(): Result<WebPushKeys> = keys?.let { Result.success(it) } ?: makeKeys().onSuccess { keys = it }

    override suspend fun delete() {
        keys = null
    }
}
