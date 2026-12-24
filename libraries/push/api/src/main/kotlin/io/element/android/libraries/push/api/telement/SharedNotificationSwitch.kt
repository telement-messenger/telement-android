/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.api.telement

import kotlinx.coroutines.flow.Flow

/** This device's notification switch, which the user's other devices show and set too (TL-NTF-001). Whoever was last counts. */
interface SharedNotificationSwitch {
    /** Whether this device notifies. */
    val isOn: Flow<Boolean>

    /** The user sets it on this device. It counts at once, and the other devices are told when the homeserver can be reached. */
    suspend fun set(isOn: Boolean)

    /** Tells the other devices what was set here and couldn't be told, and does what they set. Goes on until it is cancelled. */
    suspend fun follow()
}
