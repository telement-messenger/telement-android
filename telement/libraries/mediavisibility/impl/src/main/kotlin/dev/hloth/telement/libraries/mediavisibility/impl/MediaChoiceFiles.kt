/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.impl

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import io.element.android.libraries.androidutils.hash.hash
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory

/** What is known of the choices of the account's rooms, by room ID. */
internal fun PreferenceDataStoreFactory.roomMediaChoices(sessionId: SessionId): DataStore<Preferences> = create(fileName(sessionId, "room"))

/** Whether the media of the messages with a choice show, by event ID. */
internal fun PreferenceDataStoreFactory.messageMediaChoices(sessionId: SessionId): DataStore<Preferences> = create(fileName(sessionId, "message"))

private fun fileName(sessionId: SessionId, of: String) = "session_${sessionId.value.hash().take(16)}_${of}_media_choices"
