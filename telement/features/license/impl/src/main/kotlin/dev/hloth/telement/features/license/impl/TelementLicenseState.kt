/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.features.license.impl

import io.element.android.libraries.architecture.AsyncData
import kotlinx.collections.immutable.ImmutableList

data class TelementLicenseState(
    val paragraphs: AsyncData<ImmutableList<String>>,
)
