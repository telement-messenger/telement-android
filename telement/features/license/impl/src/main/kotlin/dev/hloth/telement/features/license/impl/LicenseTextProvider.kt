/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.features.license.impl

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.annotations.ApplicationContext
import kotlinx.coroutines.withContext

interface LicenseTextProvider {
    /**
     * Telement's copyright notice, then the AGPL-3.0 text, in paragraphs.
     */
    suspend fun paragraphs(): List<String>
}

@ContributesBinding(AppScope::class)
class AssetLicenseTextProvider(
    @ApplicationContext private val context: Context,
    private val dispatchers: CoroutineDispatchers,
) : LicenseTextProvider {
    override suspend fun paragraphs(): List<String> = withContext(dispatchers.io) {
        readAsset("COPYRIGHT").toParagraphs() + readAsset("LICENSE-AGPL-3.0").toParagraphs().map(String::unwrapLines)
    }

    private fun readAsset(fileName: String): String {
        return context.assets.open(fileName).bufferedReader().use { it.readText() }
    }
}

internal fun String.toParagraphs(): List<String> {
    return split(Regex("""\n[ \t]*\n""")).map(String::trim).filter(String::isNotEmpty)
}

/**
 * Joins the lines of a paragraph that the license text wraps at 80 columns, so that it wraps to the screen instead.
 */
internal fun String.unwrapLines(): String {
    return lines().joinToString(separator = " ", transform = String::trim)
}
