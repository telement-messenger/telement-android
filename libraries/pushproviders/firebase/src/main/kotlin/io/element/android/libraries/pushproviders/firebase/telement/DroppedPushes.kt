/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase.telement

import dev.zacsweers.metro.Inject
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.pushproviders.api.PushHandler
import io.element.android.libraries.pushproviders.api.telement.ReceivedPush
import io.element.android.libraries.pushproviders.firebase.FirebaseConfig
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import io.element.android.libraries.pushstore.api.clientsecret.PushClientSecret
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.libraries.sessionstorage.api.toUserList

/** Google drops all pushes that wait for a phone when there are more than 100, and tells only that it did (TL-NTF-016). */
@Inject
class DroppedPushes(
    private val sessionStore: SessionStore,
    private val userPushStoreFactory: UserPushStoreFactory,
    private val pushClientSecret: PushClientSecret,
    private val pushHandler: PushHandler,
) {
    /** Any account may have lost some. So each one syncs, closes what was read on another device meanwhile and tells of what is unread. */
    suspend fun handle() {
        val sessionIds = sessionStore.getAllSessions().toUserList()
            .map { SessionId(it) }
            .filter { userPushStoreFactory.getOrCreate(it).getPushProviderName() == FirebaseConfig.NAME }
        lookForMissed(sessionIds)
    }

    /** For accounts whose homeserver may have sent pushes to an old installation ID or old keys, or does so still. That is put right too. */
    suspend fun lookForMissed(sessionIds: List<SessionId>) {
        sessionIds.forEach { sessionId ->
            pushHandler.handleCounts(
                counts = ReceivedPush.Counts(clientSecret = pushClientSecret.getSecretForUser(sessionId), unread = null),
                providerInfo = FirebaseConfig.NAME,
            )
        }
    }
}
