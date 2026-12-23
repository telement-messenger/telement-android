/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import kotlinx.serialization.json.JsonObject

/** A device's notification settings in the account data (MSC3890), by which another session silences it (TL-NTF-001). */
object LocalNotificationSettings {
    /** The type of the account data that holds a device's settings. */
    fun accountDataType(deviceId: String): String = WireKeys.LOCAL_NOTIFICATION_SETTINGS_PREFIX + deviceId

    /** Whether the settings silence the device: only the boolean `true` does. */
    fun isSilenced(contentJson: String): Boolean = (EventJson.parse(contentJson) as? JsonObject)?.get("is_silenced").isTrue()
}
