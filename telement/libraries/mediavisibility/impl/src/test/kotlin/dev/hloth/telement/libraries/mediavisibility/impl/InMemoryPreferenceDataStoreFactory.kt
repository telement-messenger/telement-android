/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.mediavisibility.impl

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One store per name, as in the app, in memory and on the test's clock. */
internal class InMemoryPreferenceDataStoreFactory : PreferenceDataStoreFactory {
    val stores = mutableMapOf<String, InMemoryPreferences>()

    override fun create(name: String): DataStore<Preferences> = stores.getOrPut(name) { InMemoryPreferences() }
}

internal class InMemoryPreferences : DataStore<Preferences> {
    private val mutex = Mutex()

    /** With it, nothing can be written. */
    var writeFailure: Exception? = null

    override val data = MutableStateFlow(emptyPreferences())

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences = mutex.withLock {
        writeFailure?.let { throw it }
        transform(data.value).toPreferences().also { data.value = it }
    }
}
