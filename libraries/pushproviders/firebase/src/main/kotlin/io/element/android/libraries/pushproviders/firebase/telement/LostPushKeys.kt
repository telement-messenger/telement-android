/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase.telement

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.pushproviders.firebase.FirebaseNewInstallationIdHandler
import io.element.android.libraries.pushproviders.firebase.FirebaseStore
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlin.time.Duration.Companion.hours

/** An unreadable push restores all accounts, so not every one may do that. */
private val INTERVAL = 1.hours

/**
 * This device can lose its keys, as when a system update breaks its Keystore (TL-NTF-016). Then it can't read any push until it has
 * new ones and every homeserver knows them.
 */
@SingleIn(AppScope::class)
@Inject
class LostPushKeys(
    private val firebaseStore: FirebaseStore,
    private val firebaseNewInstallationIdHandler: FirebaseNewInstallationIdHandler,
    private val clock: SystemClock,
) {
    private var lastTry: Long? = null

    /**
     * For a push that couldn't be read: registers all accounts again, with new keys if there are none. Also when there are, as new
     * ones may not have reached every homeserver. The others don't hear of it.
     * @return the accounts that may have missed more than this push.
     */
    suspend fun replace(): List<SessionId> {
        val installationId = firebaseStore.getInstallationId() ?: return emptyList()
        val now = clock.epochMillis()
        val lastTry = lastTry
        if (lastTry != null && now - lastTry in 0..INTERVAL.inWholeMilliseconds) return emptyList()
        this.lastTry = now
        return firebaseNewInstallationIdHandler.handle(installationId)
    }
}
