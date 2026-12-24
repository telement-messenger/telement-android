/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushstore.api.telement

import dev.hloth.telement.libraries.wire.LocalNotificationSettings
import kotlinx.serialization.json.JsonObject

/**
 * Whether the user wants notifications on this device. Their other devices show and set it too, through its settings in the account
 * data (MSC3890, TL-NTF-001), and whoever was last counts. But the settings this device has can be older than the last tap here. So
 * the tap counts until the homeserver has it and the settings here have caught up with the homeserver's. Otherwise the settings count.
 */
data class NotificationSwitch(
    /** As it was last set on this device, by the user or after another device. The pusher goes by it. */
    val isOnHere: Boolean = true,
    /** The user's last tap here, for as long as it counts. */
    val lastTap: Tap? = null,
) {
    data class Tap(
        /** When it was made, in milliseconds. It tells the tap from another one with the same value. */
        val time: Long,
        /** Whether the homeserver got it. Until then no settings end it, not even when they agree: they can be from before it. */
        val isTold: Boolean,
    )

    /** Whether this device notifies, by the synced [settings]. */
    fun isOn(settings: JsonObject?): Boolean = if (lastTap == null) settings.orHere() else isOnHere

    /** The same by the [newest] settings, which the homeserver has right now. */
    fun isOnNow(newest: JsonObject?): Boolean = if (lastTap?.isTold == false) isOnHere else newest.orHere()

    /** The user has set it on this device. */
    fun tapped(isOn: Boolean, now: Long) = NotificationSwitch(isOnHere = isOn, lastTap = Tap(time = now, isTold = false))

    /** The homeserver got the [tap], unless there is a newer one. */
    fun told(tap: Tap): NotificationSwitch = if (lastTap == tap) copy(lastTap = tap.copy(isTold = true)) else this

    /**
     * Without a told tap that the synced [settings] have caught up with. When they don't agree with it, they are from before it, or from
     * another device after it: then the [newest] ones, which the homeserver has right now, say the same.
     */
    fun caughtUp(settings: JsonObject?, newest: JsonObject? = null): NotificationSwitch {
        val isOnInSettings = settings.saysOn()
        val isOver = lastTap?.isTold == true && isOnInSettings != null && (isOnInSettings == isOnHere || isOnInSettings == newest.saysOn())
        return if (isOver) copy(lastTap = null) else this
    }

    /** Without settings nobody but this device has set it. */
    private fun JsonObject?.orHere(): Boolean = saysOn() ?: isOnHere

    /** Null when the settings don't say, as before any session has written them. */
    private fun JsonObject?.saysOn(): Boolean? {
        return this?.takeIf { LocalNotificationSettings.areWritten(it) }?.let { !LocalNotificationSettings.isSilenced(it) }
    }
}
