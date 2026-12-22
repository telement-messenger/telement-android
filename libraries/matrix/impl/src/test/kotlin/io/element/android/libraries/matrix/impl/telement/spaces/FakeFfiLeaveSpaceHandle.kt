/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.spaces

import io.element.android.tests.testutils.lambda.lambdaError
import org.matrix.rustcomponents.sdk.LeaveSpaceHandle
import org.matrix.rustcomponents.sdk.LeaveSpaceRoom
import org.matrix.rustcomponents.sdk.NoHandle

class FakeFfiLeaveSpaceHandle(
    private val roomsResult: () -> List<LeaveSpaceRoom> = { lambdaError() },
) : LeaveSpaceHandle(NoHandle) {
    override fun rooms(): List<LeaveSpaceRoom> = roomsResult()
}
