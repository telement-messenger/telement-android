/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.preferences.impl.about

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import dev.hloth.telement.libraries.uistrings.TelementStrings
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.EnsureNeverCalled
import io.element.android.tests.testutils.clickOn
import io.element.android.tests.testutils.ensureCalledOnce
import io.element.android.tests.testutils.pressBack
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test

class AboutViewTest : RobolectricTest() {
    @Test
    fun `clicking on back invokes back callback`() = runAndroidComposeUiTest {
        ensureCalledOnce { callback ->
            setAboutView(
                onBackClick = callback,
            )
            pressBack()
        }
    }

    @Test
    fun `clicking on copyright invokes the expected callback`() = runAndroidComposeUiTest {
        ensureCalledOnce { callback ->
            setAboutView(
                onCopyrightClick = callback,
            )
            clickOn(CommonStrings.common_copyright)
        }
    }

    @Test
    fun `clicking on source code invokes the expected callback`() = runAndroidComposeUiTest {
        ensureCalledOnce { callback ->
            setAboutView(
                onSourceCodeClick = callback,
            )
            clickOn(TelementStrings.telement_about_source_code)
        }
    }

    @Test
    fun `clicking on the open source licenses invokes the expected callback`() = runAndroidComposeUiTest {
        ensureCalledOnce { callback ->
            setAboutView(
                onOpenSourceLicensesClick = callback,
            )
            clickOn(CommonStrings.common_open_source_licenses)
        }
    }
}

// Telement: Telement's copyright, license and source code instead of Element's legal links (TL-FND-009, TL-FND-013)
private fun AndroidComposeUiTest<ComponentActivity>.setAboutView(
    onCopyrightClick: () -> Unit = EnsureNeverCalled(),
    onSourceCodeClick: () -> Unit = EnsureNeverCalled(),
    onOpenSourceLicensesClick: () -> Unit = EnsureNeverCalled(),
    onBackClick: () -> Unit = EnsureNeverCalled(),
) {
    setContent {
        AboutView(
            onCopyrightClick = onCopyrightClick,
            onSourceCodeClick = onSourceCodeClick,
            onOpenSourceLicensesClick = onOpenSourceLicensesClick,
            onBackClick = onBackClick,
        )
    }
}
