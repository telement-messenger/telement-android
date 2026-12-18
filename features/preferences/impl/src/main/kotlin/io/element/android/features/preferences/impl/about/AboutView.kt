/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.about

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.hloth.telement.libraries.uistrings.TelementStrings
import io.element.android.libraries.designsystem.components.preferences.PreferencePage
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.ui.strings.CommonStrings

@Composable
fun AboutView(
    onCopyrightClick: () -> Unit,
    onSourceCodeClick: () -> Unit,
    onOpenSourceLicensesClick: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PreferencePage(
        modifier = modifier,
        onBackClick = onBackClick,
        title = stringResource(id = CommonStrings.common_about)
    ) {
        // Telement: Telement's copyright, license and source code instead of Element's legal links (TL-FND-009, TL-FND-013)
        ListItem(
            content = {
                Text(stringResource(id = CommonStrings.common_copyright))
            },
            onClick = onCopyrightClick,
        )
        ListItem(
            content = {
                Text(stringResource(id = TelementStrings.telement_about_source_code))
            },
            onClick = onSourceCodeClick,
        )
        ListItem(
            content = {
                Text(stringResource(id = CommonStrings.common_open_source_licenses))
            },
            onClick = onOpenSourceLicensesClick,
        )
    }
}

@PreviewsDayNight
@Composable
internal fun AboutViewPreview() = ElementPreview {
    AboutView(
        onCopyrightClick = {},
        onSourceCodeClick = {},
        onOpenSourceLicensesClick = {},
        onBackClick = {},
    )
}
