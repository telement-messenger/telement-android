/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.features.license.impl

import io.element.android.tests.testutils.lambda.lambdaError

class FakeLicenseTextProvider(
    private val paragraphsResult: () -> List<String> = { lambdaError() },
) : LicenseTextProvider {
    override suspend fun paragraphs(): List<String> {
        return paragraphsResult()
    }
}
