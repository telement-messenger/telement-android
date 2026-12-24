/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.tests.konsist.telement

import com.google.common.truth.Truth.assertThat
import com.lemonappdev.konsist.api.Konsist
import org.junit.Test

class WebSettingsTest {
    // Writing them any other way can wipe the settings of the user's Element Web and Desktop
    @Test
    fun `only WebSettings touches the settings shared with Element Web`() {
        val files = Konsist.scopeFromProduction().files

        assertThat(files.filter { """"im.vector.web.settings"""" in it.text }.map { it.name }).containsExactly("WireKeys")
        assertThat(files.filter { "WireKeys.WEB_SETTINGS" in it.text }.map { it.name }).containsExactly("DefaultWebSettings")
    }
}
