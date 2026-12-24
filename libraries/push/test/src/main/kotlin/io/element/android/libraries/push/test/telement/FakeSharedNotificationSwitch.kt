/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.test.telement

import io.element.android.libraries.push.api.telement.SharedNotificationSwitch
import kotlinx.coroutines.flow.MutableStateFlow

class FakeSharedNotificationSwitch(
    private val setLambda: suspend (Boolean) -> Unit = {},
    private val followLambda: () -> Unit = {},
) : SharedNotificationSwitch {
    override val isOn = MutableStateFlow(true)

    override suspend fun set(isOn: Boolean) {
        setLambda(isOn)
        this.isOn.value = isOn
    }

    override suspend fun follow() = followLambda()
}
