/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.features.license.test

import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import dev.hloth.telement.features.license.api.TelementLicenseEntryPoint
import io.element.android.tests.testutils.lambda.lambdaError

class FakeTelementLicenseEntryPoint : TelementLicenseEntryPoint {
    override fun createNode(
        parentNode: Node,
        buildContext: BuildContext,
    ): Node {
        lambdaError()
    }
}
