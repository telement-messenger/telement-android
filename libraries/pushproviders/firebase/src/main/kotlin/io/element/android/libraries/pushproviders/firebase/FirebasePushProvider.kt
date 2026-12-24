/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.extensions.flatMap
import io.element.android.libraries.core.log.logger.LoggerTag
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.pushproviders.api.Config
import io.element.android.libraries.pushproviders.api.Distributor
import io.element.android.libraries.pushproviders.api.PushProvider
import io.element.android.libraries.pushproviders.api.PusherSubscriber
import io.element.android.libraries.pushproviders.firebase.telement.FirebaseAutoInit
import io.element.android.libraries.pushproviders.firebase.telement.FirebasePushKeys
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.libraries.sessionstorage.api.toUserList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

private val loggerTag = LoggerTag("FirebasePushProvider", LoggerTag.PushLoggerTag)

@SingleIn(AppScope::class)
@ContributesIntoSet(AppScope::class)
class FirebasePushProvider(
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val firebaseStore: FirebaseStore,
    private val pusherSubscriber: PusherSubscriber,
    private val isPlayServiceAvailable: IsPlayServiceAvailable,
    private val rotateFirebaseSession: RotateFirebaseSession,
    private val registerFirebaseSession: RegisterFirebaseSession,
    private val unregisterFirebaseSession: UnregisterFirebaseSession,
    private val firebaseAutoInit: FirebaseAutoInit,
    private val firebaseGatewayProvider: FirebaseGatewayProvider,
    private val firebasePushKeys: FirebasePushKeys, // Telement: Google can't read the pushes (TL-NTF-016)
    private val sessionStore: SessionStore,
    private val userPushStoreFactory: UserPushStoreFactory,
) : PushProvider {
    override val index = FirebaseConfig.INDEX
    override val name = FirebaseConfig.NAME
    override val supportMultipleDistributors = false

    private val requestInstallationIdMutex = Mutex()

    override fun getDistributors(): List<Distributor> {
        return listOfNotNull(
            firebaseDistributor.takeIf { isPlayServiceAvailable.isAvailable() }
        )
    }

    override suspend fun registerWith(matrixClient: MatrixClient, distributor: Distributor): Result<Unit> {
        val pushKey = firebaseStore.getInstallationId() ?: requestInstallationId() ?: return Result.failure<Unit>(
            IllegalStateException(
                "Unable to register pusher, Firebase token is not known."
            )
        ).also {
            Timber.tag(loggerTag.value).w("Unable to register pusher, Firebase token is not known.")
        }
        firebaseAutoInit.set(true)
        return firebasePushKeys.getOrCreate().flatMap { keys ->
            pusherSubscriber.registerPusher(
                matrixClient = matrixClient,
                pushKey = pushKey,
                gateway = firebaseGatewayProvider.getFirebaseGateway(),
                keys = keys.publicKeySet,
            )
        }
    }

    /**
     * Firebase only delivers the installation id through [VectorFirebaseMessagingService.onRegistered].
     * If that callback was missed, nothing would ever store it, so ask Firebase to register again:
     * [RegisterFirebaseSession] always triggers [VectorFirebaseMessagingService.onRegistered] with the current installation id.
     *
     * Only one request is done at a time: when several sessions need the installation id, the first one asks Firebase
     * and the others get the stored installation id, so Firebase is asked only once.
     */
    private suspend fun requestInstallationId(): String? = requestInstallationIdMutex.withLock {
        // The installation id may have been received while waiting for the lock
        firebaseStore.getInstallationId()?.let { return@withLock it }
        Timber.tag(loggerTag.value).w("Firebase installation id is not known, requesting it")
        // The timeout covers both the registration and the reception of the installation id
        withTimeoutOrNull(INSTALLATION_ID_TIMEOUT) {
            registerFirebaseSession().fold(
                onSuccess = { firebaseStore.fcmInstallationIdFlow().filterNotNull().firstOrNull() },
                onFailure = { null },
            )
        }.also { installationId ->
            if (installationId == null) {
                Timber.tag(loggerTag.value).w("Unable to get the Firebase installation id")
            }
        }
    }

    override suspend fun getCurrentDistributorValue(sessionId: SessionId): String = firebaseDistributor.value

    override suspend fun getCurrentDistributor(sessionId: SessionId) = firebaseDistributor

    override suspend fun unregister(matrixClient: MatrixClient): Result<Unit> {
        val pushKey = firebaseStore.getInstallationId()
        return if (pushKey == null) {
            Timber.tag(loggerTag.value).w("Unable to unregister pusher, Firebase token is not known.")
            Result.success(Unit)
        } else {
            pusherSubscriber.unregisterPusher(matrixClient, pushKey, firebaseGatewayProvider.getFirebaseGateway())
        }
    }

    override suspend fun onSessionDeleted(sessionId: SessionId) = endRegistrationUnlessUsed(sessionId)

    override suspend fun onSessionLeft(sessionId: SessionId) = endRegistrationUnlessUsed(sessionId)

    /** The accounts share the registration with Google and the keys, so they go with the last account that uses them. */
    private suspend fun endRegistrationUnlessUsed(sessionId: SessionId) {
        val isAnotherAccountLeft = sessionStore.getAllSessions().toUserList()
            .map { SessionId(it) }
            .any { it != sessionId && userPushStoreFactory.getOrCreate(it).getPushProviderName() == name }
        if (isAnotherAccountLeft) return
        firebaseAutoInit.set(false)
        firebasePushKeys.delete()
        // Also when Google can't be reached, so that an account that comes back to Firebase registers again
        firebaseStore.storeInstallationId(null)
        // Not awaited, as the rest of the sign-out must not depend on Google. An account that comes back to Firebase meanwhile waits for it
        appCoroutineScope.launch {
            requestInstallationIdMutex.withLock {
                val isUsedAgain = firebaseStore.getInstallationId() != null
                if (!isUsedAgain) withTimeoutOrNull(INSTALLATION_ID_TIMEOUT) { unregisterFirebaseSession() }
            }
        }
    }

    override suspend fun getPushConfig(sessionId: SessionId): Config? {
        val keys = firebasePushKeys.get() ?: return null
        return firebaseStore.getInstallationId()?.let { fcmToken ->
            Config(
                url = firebaseGatewayProvider.getFirebaseGateway(),
                pushKey = fcmToken,
                keys = keys.publicKeySet,
            )
        }
    }

    override fun canRotateToken(): Boolean = true

    override suspend fun rotateToken(): Result<Unit> {
        return rotateFirebaseSession()
    }

    companion object {
        private val INSTALLATION_ID_TIMEOUT = 15.seconds
        private val firebaseDistributor = Distributor("Firebase", "Firebase")
    }
}
