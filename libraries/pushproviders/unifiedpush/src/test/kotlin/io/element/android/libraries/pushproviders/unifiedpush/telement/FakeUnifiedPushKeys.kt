/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush.telement

import dev.hloth.telement.libraries.pushcrypto.PushKeySet
import io.element.android.tests.testutils.lambda.lambdaError

class FakeUnifiedPushKeys(
    private val getResult: (String) -> PushKeySet? = { lambdaError() },
    private val renewResult: (String) -> PushKeySet? = { lambdaError() },
) : UnifiedPushKeys {
    override fun get(clientSecret: String): PushKeySet? = getResult(clientSecret)

    override fun renew(clientSecret: String): PushKeySet? = renewResult(clientSecret)
}
