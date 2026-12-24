/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HomeserverErrorTest {
    @Test
    fun `the code of an error`() {
        assertThat(HomeserverError.code("""{"errcode": "M_NOT_FOUND", "error": "Account data not found"}""")).isEqualTo("M_NOT_FOUND")
        assertThat(HomeserverError.code("""{"errcode": "ORG.EXAMPLE.MSC1234_FAILED"}""")).isEqualTo("ORG.EXAMPLE.MSC1234_FAILED")
    }

    @Test
    fun `no code when the answer isn't an error of the API or could be anything`() {
        assertThat(HomeserverError.code("<html>404 Not Found</html>")).isNull()
        assertThat(HomeserverError.code("")).isNull()
        assertThat(HomeserverError.code("[]")).isNull()
        assertThat(HomeserverError.code("""{"errcode": 404}""")).isNull()
        assertThat(HomeserverError.code("""{"errcode": "syt_YWxpY2U_secret"}""")).isNull()
        assertThat(HomeserverError.code("""{"errcode": "${"A".repeat(65)}"}""")).isNull()
    }
}
