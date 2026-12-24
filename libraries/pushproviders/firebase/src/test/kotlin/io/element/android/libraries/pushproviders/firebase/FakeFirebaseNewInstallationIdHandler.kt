/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase

import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.tests.testutils.lambda.lambdaError

class FakeFirebaseNewInstallationIdHandler(
    private val handleResult: (String) -> List<SessionId> = { lambdaError() }
) : FirebaseNewInstallationIdHandler {
    // Telement: who may have missed pushes (TL-NTF-016)
    override suspend fun handle(installationId: String): List<SessionId> = handleResult(installationId)
}
