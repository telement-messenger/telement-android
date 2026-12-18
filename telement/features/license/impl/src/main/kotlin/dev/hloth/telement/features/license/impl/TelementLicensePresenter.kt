/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.features.license.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.extensions.runCatchingExceptions
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

@Inject
class TelementLicensePresenter(
    private val licenseTextProvider: LicenseTextProvider,
) : Presenter<TelementLicenseState> {
    @Composable
    override fun present(): TelementLicenseState {
        val paragraphs by produceState<AsyncData<ImmutableList<String>>>(AsyncData.Loading()) {
            value = runCatchingExceptions { licenseTextProvider.paragraphs() }.fold(
                onSuccess = { AsyncData.Success(it.toImmutableList()) },
                onFailure = { AsyncData.Failure(it) },
            )
        }
        return TelementLicenseState(
            paragraphs = paragraphs,
        )
    }
}
