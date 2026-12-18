/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.features.license.impl

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.libraries.architecture.AsyncData
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

open class TelementLicenseStatePreviewParam : PreviewParameterProvider<TelementLicenseState> {
    override val values: Sequence<TelementLicenseState>
        get() = sequenceOf(
            aTelementLicenseState(),
            aTelementLicenseState(
                paragraphs = AsyncData.Failure(Exception("Failed to load the license")),
            ),
            aTelementLicenseState(
                paragraphs = AsyncData.Success(
                    persistentListOf(
                        "Telement",
                        "Copyright (c) 2026 Viktor Shchelochkov\nCopyright (c) 2020-2026 New Vector Ltd",
                        "Source code: https://git.hloth.dev/telement/telement-android",
                        "GNU AFFERO GENERAL PUBLIC LICENSE Version 3, 19 November 2007",
                        "Copyright (C) 2007 Free Software Foundation, Inc. <https://fsf.org/> Everyone is permitted to copy and " +
                            "distribute verbatim copies of this license document, but changing it is not allowed.",
                    )
                ),
            ),
        )
}

private fun aTelementLicenseState(
    paragraphs: AsyncData<ImmutableList<String>> = AsyncData.Loading(),
) = TelementLicenseState(
    paragraphs = paragraphs,
)
