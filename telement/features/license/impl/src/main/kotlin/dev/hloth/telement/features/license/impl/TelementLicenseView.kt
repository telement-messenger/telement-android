/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.features.license.impl

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.designsystem.components.ClickableLinkText
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.designsystem.utils.lazyColumnContentPadding
import io.element.android.libraries.designsystem.utils.scaffoldScrollableContentInsets
import io.element.android.libraries.ui.strings.CommonStrings

@Composable
fun TelementLicenseView(
    state: TelementLicenseState,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                titleStr = stringResource(CommonStrings.common_copyright),
                navigationIcon = { BackButton(onClick = onBackClick) },
            )
        },
        contentWindowInsets = scaffoldScrollableContentInsets,
    ) { contentPadding ->
        when (state.paragraphs) {
            is AsyncData.Success -> LazyColumn(
                contentPadding = contentPadding + lazyColumnContentPadding,
            ) {
                items(state.paragraphs.data) { paragraph ->
                    ClickableLinkText(
                        text = paragraph,
                        interactionSource = remember { MutableInteractionSource() },
                        style = ElementTheme.typography.fontBodyMdRegular,
                        color = ElementTheme.colors.textPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
            is AsyncData.Failure -> Text(
                text = stringResource(CommonStrings.common_error),
                modifier = Modifier
                    .padding(contentPadding)
                    .padding(16.dp),
            )
            AsyncData.Uninitialized,
            is AsyncData.Loading -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
    }
}

@PreviewsDayNight
@Composable
internal fun TelementLicenseViewPreview(
    @PreviewParameter(TelementLicenseStatePreviewParam::class) state: TelementLicenseState
) = ElementPreview {
    TelementLicenseView(
        state = state,
        onBackClick = {},
    )
}
