/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushstore.impl.telement

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import io.element.android.libraries.pushstore.api.telement.RegisteredPusher

/** Keeps what the homeserver has of this device's pusher (TL-NTF-016). */
internal class RegisteredPusherPreferences {
    private val fingerprint = stringPreferencesKey("pusherFingerprint")
    private val seenAt = longPreferencesKey("pusherSeenAt")
    private val oldPushKeys = stringSetPreferencesKey("pusherOldPushKeys")

    fun read(preferences: Preferences): RegisteredPusher? {
        if (fingerprint !in preferences) return null
        return RegisteredPusher(
            fingerprint = preferences[fingerprint].orEmpty(),
            seenAt = preferences[seenAt] ?: 0,
            oldPushKeys = preferences[oldPushKeys].orEmpty(),
        )
    }

    fun write(preferences: MutablePreferences, pusher: RegisteredPusher?) {
        if (pusher == null) {
            preferences.remove(fingerprint)
            preferences.remove(seenAt)
            preferences.remove(oldPushKeys)
        } else {
            preferences[fingerprint] = pusher.fingerprint
            preferences[seenAt] = pusher.seenAt
            preferences[oldPushKeys] = pusher.oldPushKeys
        }
    }
}
