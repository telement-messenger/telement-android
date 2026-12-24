/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.extensions.flatMap
import io.element.android.libraries.core.log.logger.LoggerTag
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.pushproviders.api.PusherSubscriber
import io.element.android.libraries.pushproviders.firebase.telement.FirebasePushKeys
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.libraries.sessionstorage.api.toUserList
import timber.log.Timber

private val loggerTag = LoggerTag("FirebaseNewInstallationIdHandler", LoggerTag.PushLoggerTag)

/**
 * Handle new installationId received from Firebase. Will update all the sessions which are using Firebase as a push provider.
 */
interface FirebaseNewInstallationIdHandler {
    /**
     * Telement: also with the same installation ID, when the keys may have changed (TL-NTF-016).
     * @return the sessions that may have missed pushes: their homeserver had something else until now, or couldn't be told.
     */
    suspend fun handle(installationId: String): List<SessionId>
}

@ContributesBinding(AppScope::class)
class DefaultFirebaseNewInstallationIdHandler(
    private val pusherSubscriber: PusherSubscriber,
    private val sessionStore: SessionStore,
    private val userPushStoreFactory: UserPushStoreFactory,
    private val matrixClientProvider: MatrixClientProvider,
    private val firebaseStore: FirebaseStore,
    private val firebaseGatewayProvider: FirebaseGatewayProvider,
    private val firebasePushKeys: FirebasePushKeys, // Telement: Google can't read the pushes (TL-NTF-016)
) : FirebaseNewInstallationIdHandler {
    override suspend fun handle(installationId: String): List<SessionId> {
        firebaseStore.storeInstallationId(installationId)
        // Register the pusher for all the sessions
        return sessionStore.getAllSessions().toUserList()
            .map { SessionId(it) }
            .filter { sessionId ->
                val userDataStore = userPushStoreFactory.getOrCreate(sessionId)
                if (userDataStore.getPushProviderName() == FirebaseConfig.NAME) {
                    val lastPusher = userDataStore.getRegisteredPusher()
                    val result = matrixClientProvider
                        .getOrRestore(sessionId)
                        .onFailure {
                            Timber.tag(loggerTag.value).e(it, "Failed to restore session $sessionId")
                        }
                        .flatMap { client ->
                            firebasePushKeys.getOrCreate()
                                .flatMap { keys ->
                                    pusherSubscriber.registerPusher(
                                        matrixClient = client,
                                        pushKey = installationId,
                                        gateway = firebaseGatewayProvider.getFirebaseGateway(),
                                        keys = keys.publicKeySet,
                                    )
                                }
                                .onFailure {
                                    Timber.tag(loggerTag.value).e(it, "Failed to register pusher for session $sessionId")
                                }
                        }
                    // The first registration has missed nothing
                    lastPusher != null && (result.isFailure || userDataStore.getRegisteredPusher()?.fingerprint != lastPusher.fingerprint)
                } else {
                    Timber.tag(loggerTag.value).d("This session is not using Firebase pusher")
                    false
                }
            }
    }
}
