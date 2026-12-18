/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.features.license.impl

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.architecture.AsyncData
import io.element.android.tests.testutils.WarmUpRule
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class TelementLicensePresenterTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    @Test
    fun `present - loads the paragraphs`() = runTest {
        val presenter = createTelementLicensePresenter { listOf("Telement", "GNU AFFERO GENERAL PUBLIC LICENSE") }
        moleculeFlow(RecompositionMode.Immediate) {
            presenter.present()
        }.test {
            assertThat(awaitItem().paragraphs).isInstanceOf(AsyncData.Loading::class.java)
            assertThat(awaitItem().paragraphs.dataOrNull()).containsExactly("Telement", "GNU AFFERO GENERAL PUBLIC LICENSE").inOrder()
        }
    }

    @Test
    fun `present - a failure to read the text is shown`() = runTest {
        val presenter = createTelementLicensePresenter { error("No asset") }
        moleculeFlow(RecompositionMode.Immediate) {
            presenter.present()
        }.test {
            assertThat(awaitItem().paragraphs).isInstanceOf(AsyncData.Loading::class.java)
            assertThat(awaitItem().paragraphs).isInstanceOf(AsyncData.Failure::class.java)
        }
    }

    private fun createTelementLicensePresenter(
        paragraphsResult: () -> List<String>,
    ) = TelementLicensePresenter(
        licenseTextProvider = FakeLicenseTextProvider(paragraphsResult),
    )
}
