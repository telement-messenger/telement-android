/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.x.telement

import com.google.common.truth.Truth.assertThat
import io.element.android.x.BuildConfig
import org.junit.Test

class TelementIdentityTest {
    @Test
    fun `installs under Telement's app ID with the build type's suffix`() {
        assertThat(BuildConfig.APPLICATION_ID).matches("""dev\.hloth\.telement(\.debug|\.nightly)?""")
    }

    @Test
    fun `does not claim Element's app ID`() {
        assertThat(BuildConfig.APPLICATION_ID).doesNotContain("io.element")
    }

    @Test
    fun `numbers the version as Element X's version plus a Telement release`() {
        assertThat(BuildConfig.VERSION_NAME).matches("""\d+\.\d{2}\.\d+-[1-9]\d*(-nightly)?""")
    }
}
