/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SpaceParentTest {
    @Test
    fun `is canonical only when it says so and names servers`() {
        assertThat(SpaceParent.isCanonical("""{"canonical": true, "via": ["example.org"]}""")).isTrue()

        val others = listOf(
            """{"via": ["example.org"]}""",
            """{"canonical": false, "via": ["example.org"]}""",
            """{"canonical": "true", "via": ["example.org"]}""",
            """{"canonical": true}""",
            """{"canonical": true, "via": []}""",
            """{"canonical": true, "via": "example.org"}""",
            "{}",
            "[]",
        )
        for (content in others) {
            assertThat(SpaceParent.isCanonical(content)).isFalse()
        }
    }
}
