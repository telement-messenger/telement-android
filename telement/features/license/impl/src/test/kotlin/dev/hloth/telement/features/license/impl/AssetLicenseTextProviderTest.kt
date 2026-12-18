/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.features.license.impl

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.appconfig.AboutConfig
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.robolectric.RuntimeEnvironment

class AssetLicenseTextProviderTest : RobolectricTest() {
    @Test
    fun `the copyright notice names Telement's and Element X's holders, the license and the source code`() = runTest {
        val paragraphs = createProvider().paragraphs()
        assertThat(paragraphs.first()).isEqualTo("Telement")
        val holders = paragraphs[1].lines()
        assertThat(holders).hasSize(3)
        assertThat(holders[0]).isEqualTo("Copyright (c) 2026 Viktor Shchelochkov")
        assertThat(holders[1]).isEqualTo("Copyright (c) 2020-2026 New Vector Ltd")
        assertThat(holders[2]).startsWith("Copyright (c) 2025-2026 Element Creations")
        assertThat(paragraphs).contains("SPDX-License-Identifier: AGPL-3.0-only")
        assertThat(paragraphs).contains("Source code: ${AboutConfig.SOURCE_CODE_URL}")
    }

    @Test
    fun `the AGPL-3_0 text follows the copyright notice, with its lines unwrapped`() = runTest {
        val paragraphs = createProvider().paragraphs()
        val licenseStart = paragraphs.indexOf("GNU AFFERO GENERAL PUBLIC LICENSE Version 3, 19 November 2007")
        assertThat(licenseStart).isGreaterThan(paragraphs.indexOf("Source code: ${AboutConfig.SOURCE_CODE_URL}"))
        assertThat(paragraphs[licenseStart + 1]).isEqualTo(
            "Copyright (C) 2007 Free Software Foundation, Inc. <https://fsf.org/> Everyone is permitted to copy and distribute " +
                "verbatim copies of this license document, but changing it is not allowed."
        )
        assertThat(paragraphs.last()).startsWith("You should also get your employer")
    }

    @Test
    fun `paragraphs are split at blank lines, and lines are joined with spaces`() {
        assertThat("A\nB\n\n  \nC\n".toParagraphs()).containsExactly("A\nB", "C").inOrder()
        assertThat("  A first\n  line".unwrapLines()).isEqualTo("A first line")
    }

    private fun TestScope.createProvider() = AssetLicenseTextProvider(
        context = RuntimeEnvironment.getApplication(),
        dispatchers = testCoroutineDispatchers(useUnconfinedTestDispatcher = true),
    )
}
