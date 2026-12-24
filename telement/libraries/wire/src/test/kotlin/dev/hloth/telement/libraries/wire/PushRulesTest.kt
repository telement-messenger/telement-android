/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PushRulesTest {
    @Test
    fun `everything is off only with the master rule`() {
        for ((rules, areAllOff) in listOf(
            master(isEnabled = true) to true,
            master(isEnabled = false) to false,
            master(isEnabled = true).replace("master", "suppress_notices") to false,
            "{}" to false,
            "[]" to false,
            "no JSON" to false,
        )) {
            assertThat(PushRules.areAllOff(rules)).isEqualTo(areAllOff)
        }
    }

    private fun master(isEnabled: Boolean): String {
        return """{"global": {"override": [{"rule_id": ".m.rule.master", "enabled": $isEnabled, "actions": []}]}}"""
    }
}
