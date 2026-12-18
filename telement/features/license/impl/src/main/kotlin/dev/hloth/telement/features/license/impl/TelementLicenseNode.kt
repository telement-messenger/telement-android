/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.features.license.impl

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode

@ContributesNode(AppScope::class)
@AssistedInject
class TelementLicenseNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    private val presenter: TelementLicensePresenter,
) : Node(
    buildContext = buildContext,
    plugins = plugins,
) {
    @Composable
    override fun View(modifier: Modifier) {
        val state = presenter.present()
        TelementLicenseView(
            state = state,
            onBackClick = ::navigateUp,
            modifier = modifier,
        )
    }
}
