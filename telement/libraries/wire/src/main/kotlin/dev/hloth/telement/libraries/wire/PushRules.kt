/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** The user's push rules, the content of `m.push_rules`. */
object PushRules {
    /** Whether the user has turned off every notification of the account. False when [json] isn't push rules. */
    fun areAllOff(json: String): Boolean {
        val overrides = (parseJsonObject(json)?.get("global") as? JsonObject)?.get("override") as? JsonArray
        return overrides.orEmpty().any { it is JsonObject && it["rule_id"].stringOrNull() == ".m.rule.master" && it["enabled"].isTrue() }
    }
}
