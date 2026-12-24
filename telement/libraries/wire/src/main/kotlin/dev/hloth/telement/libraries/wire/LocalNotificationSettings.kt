/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A device's notification settings in the account data (MSC3890), by which another session silences it (TL-NTF-001). */
object LocalNotificationSettings {
    private const val IS_SILENCED = "is_silenced"

    /** The type of the account data that holds a device's settings. */
    fun accountDataType(deviceId: String): String = WireKeys.LOCAL_NOTIFICATION_SETTINGS_PREFIX + deviceId

    /** Whether the settings silence the device: only the boolean `true` does. */
    fun isSilenced(contentJson: String): Boolean = parseJsonObject(contentJson)?.let { isSilenced(it) } == true

    /** Whether the settings silence the device: only the boolean `true` does. */
    fun isSilenced(content: JsonObject): Boolean = content[IS_SILENCED].isTrue()

    /** Whether a session has written its settings, silenced or not. */
    fun areWritten(content: JsonObject): Boolean = IS_SILENCED in content

    /** The settings that silence the device or don't, with everything else as it is. */
    fun withSilenced(content: JsonObject, isSilenced: Boolean): JsonObject = JsonObject(content + (IS_SILENCED to JsonPrimitive(isSilenced)))
}
