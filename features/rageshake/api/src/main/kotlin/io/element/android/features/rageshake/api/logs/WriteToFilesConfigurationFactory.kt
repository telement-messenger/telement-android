/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.rageshake.api.logs

import io.element.android.libraries.matrix.api.tracing.WriteToFilesConfiguration
import java.io.File

// Telement: the bug reporter, which chose the log folder by bug report server, is gone, and only debuggable builds write log files (TL-FND-017)
fun createWriteToFilesConfiguration(cacheDirectory: File, isDebuggable: Boolean): WriteToFilesConfiguration {
    if (!isDebuggable) return WriteToFilesConfiguration.Disabled
    return WriteToFilesConfiguration.Enabled(
        directory = File(cacheDirectory, LOG_DIRECTORY_NAME).apply { mkdirs() }.absolutePath,
        filenamePrefix = "logs",
        // Keep a maximum of 1 week of log files.
        numberOfFiles = 7 * 24,
    )
}
