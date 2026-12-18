/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2022-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.x.initializer

import android.content.Context
import androidx.startup.Initializer
import io.element.android.features.rageshake.impl.crash.VectorUncaughtExceptionHandler

class CrashInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        // Telement: no crash report prompt, so the handler only logs the crash (TL-FND-017)
        VectorUncaughtExceptionHandler().activate()
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
