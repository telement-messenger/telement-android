/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.fixtures

import org.matrix.rustcomponents.sdk.NoHandle
import org.matrix.rustcomponents.sdk.SendAttachmentJoinHandle

class FakeFfiSendAttachmentJoinHandle : SendAttachmentJoinHandle(NoHandle) {
    override suspend fun join() = Unit
    override fun cancel() = Unit
    override fun destroy() = Unit
}
