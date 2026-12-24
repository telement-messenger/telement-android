/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushstore.impl.telement

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import io.element.android.libraries.core.bool.orFalse
import io.element.android.libraries.pushstore.api.telement.NotificationSwitch

/** Keeps the user's last tap on this device's notification switch for as long as it counts (TL-NTF-001). */
internal class NotificationTapPreferences {
    private val time = longPreferencesKey("notificationTapTime")
    private val isTold = booleanPreferencesKey("notificationTapIsTold")

    fun read(preferences: Preferences): NotificationSwitch.Tap? = preferences[time]?.let { tapTime ->
        NotificationSwitch.Tap(time = tapTime, isTold = preferences[isTold].orFalse())
    }

    fun write(preferences: MutablePreferences, tap: NotificationSwitch.Tap?) {
        if (tap == null) {
            preferences.remove(time)
            preferences.remove(isTold)
        } else {
            preferences[time] = tap.time
            preferences[isTold] = tap.isTold
        }
    }
}
