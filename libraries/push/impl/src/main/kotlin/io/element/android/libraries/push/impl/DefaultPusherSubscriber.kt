/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl

import dev.hloth.telement.libraries.pushcrypto.PushKeySet
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.appconfig.ApplicationConfig
import io.element.android.libraries.androidutils.hash.hash
import io.element.android.libraries.core.extensions.mapFailure
import io.element.android.libraries.core.log.logger.LoggerTag
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.exception.ClientException
import io.element.android.libraries.matrix.api.pusher.SetHttpPusherData
import io.element.android.libraries.matrix.api.pusher.UnsetHttpPusherData
import io.element.android.libraries.push.impl.telement.FailedRegistrations
import io.element.android.libraries.push.impl.telement.pusherPayload
import io.element.android.libraries.pushproviders.api.PusherSubscriber
import io.element.android.libraries.pushproviders.api.RegistrationFailure
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import io.element.android.libraries.pushstore.api.clientsecret.PushClientSecret
import io.element.android.libraries.pushstore.api.telement.RegisteredPusher
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.libraries.sessionstorage.api.toUserList
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import timber.log.Timber

private val loggerTag = LoggerTag("DefaultPusherSubscriber", LoggerTag.PushLoggerTag)

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultPusherSubscriber(
    private val pushClientSecret: PushClientSecret,
    private val userPushStoreFactory: UserPushStoreFactory,
    private val sessionStore: SessionStore,
    private val clock: SystemClock,
    private val failedRegistrations: FailedRegistrations,
) : PusherSubscriber {
    /**
     * Ensure that pushers are registered one at a time, so that the value of `append` is computed
     * knowing the push keys registered by the other sessions.
     */
    private val registerMutex = Mutex()

    /**
     * Register a pusher to the server if not done yet.
     */
    override suspend fun registerPusher(
        matrixClient: MatrixClient,
        pushKey: String,
        gateway: String,
        keys: PushKeySet,
    ): Result<Unit> {
        val userDataStore = userPushStoreFactory.getOrCreate(matrixClient.sessionId)
        // Telement: a new push key can arrive while notifications are off on this device (TL-NTF-016)
        if (!userDataStore.getNotificationEnabledForDevice().first()) {
            Timber.tag(loggerTag.value).d("Notifications are off on this device, not registering a pusher")
            return Result.success(Unit)
        }
        val isRegisteringAgain = userDataStore.getCurrentRegisteredPushKey() == pushKey
        val payload = Json.encodeToString(pusherPayload(pushClientSecret.getSecretForUser(matrixClient.sessionId), keys))
        // The homeserver deletes a session's pusher with it, and the next session of the account can find this store as the last one left it
        val fingerprint = listOf(matrixClient.deviceId.value, pushKey, gateway, payload).joinToString("\n").hash()
        return registerMutex
            .withLock {
                if (userDataStore.getRegisteredPusher()?.fingerprint == fingerprint) {
                    // Another session may have turned it off, and registering it would turn it on
                    Timber.tag(loggerTag.value).d("The homeserver has this pusher")
                    failedRegistrations.remove(matrixClient.sessionId)
                    unsetOldPushers(matrixClient)
                    return@withLock Result.success(Unit)
                }
                val oldPushKey = userDataStore.getCurrentRegisteredPushKey()
                if (pushKey != oldPushKey) {
                    // The homeserver may accept it though its answer gets lost, and the next try can have another push key
                    userDataStore.updateRegisteredPusher { registered ->
                        val pusher = registered ?: RegisteredPusher()
                        pusher.copy(oldPushKeys = pusher.oldPushKeys + pushKey)
                    }
                }
                matrixClient.pushersService
                    .setHttpPusher(
                        createHttpPusher(pushKey, gateway, payload, matrixClient.sessionId)
                    )
                    .onSuccess {
                        userDataStore.updateRegisteredPusher { registered ->
                            RegisteredPusher(
                                fingerprint = fingerprint,
                                seenAt = clock.epochMillis(),
                                oldPushKeys = registered?.oldPushKeys.orEmpty() + setOfNotNull(oldPushKey) - pushKey,
                            )
                        }
                        userDataStore.setCurrentRegisteredPushKey(pushKey)
                        failedRegistrations.remove(matrixClient.sessionId)
                        unsetOldPushers(matrixClient)
                    }
                    .onFailure { failedRegistrations.add(matrixClient.sessionId) }
            }
            .mapFailure { throwable ->
                Timber.tag(loggerTag.value).e(throwable, "Unable to register the pusher")
                if (throwable is ClientException) {
                    // It should always be the case.
                    RegistrationFailure(throwable, isRegisteringAgain = isRegisteringAgain)
                } else {
                    throwable
                }
            }
    }

    private suspend fun createHttpPusher(
        pushKey: String,
        gateway: String,
        payload: String,
        userId: SessionId,
    ): SetHttpPusherData =
        SetHttpPusherData(
            pushKey = pushKey,
            appId = BuildConfig.PUSHER_APP_ID,
            profileTag = null,
            // TODO localeProvider.current().language
            lang = "en",
            appDisplayName = ApplicationConfig.PRODUCTION_APPLICATION_NAME,
            // The Rust SDK doesn't give the session's own name
            deviceDisplayName = "${ApplicationConfig.PRODUCTION_APPLICATION_NAME} Android",
            url = gateway,
            defaultPayload = payload,
            append = isPushKeyUsedByOtherSessionsOnSameServer(pushKey, userId),
        )

    /** Not while one is registered, whose push key counts as an old one until the homeserver has accepted it. */
    override suspend fun removeOldPushers(matrixClient: MatrixClient) = registerMutex.withLock { unsetOldPushers(matrixClient) }

    private suspend fun unsetOldPushers(matrixClient: MatrixClient) {
        val userPushStore = userPushStoreFactory.getOrCreate(matrixClient.sessionId)
        userPushStore.getRegisteredPusher()?.oldPushKeys.orEmpty().forEach { oldPushKey ->
            matrixClient.pushersService
                .unsetHttpPusher(UnsetHttpPusherData(pushKey = oldPushKey, appId = BuildConfig.PUSHER_APP_ID))
                .onSuccess { userPushStore.updateRegisteredPusher { pusher -> pusher?.copy(oldPushKeys = pusher.oldPushKeys - oldPushKey) } }
                .onFailure { Timber.tag(loggerTag.value).w(it, "Unable to remove the pusher of an old push key") }
        }
    }

    /**
     * The push key (e.g. the Firebase token) can be shared by several sessions of the application.
     * If other sessions on the same homeserver use the same push key, append = true must be used, else
     * the homeserver would remove their pushers (same app id and push key, different user).
     * Sessions on other homeservers are not impacted, since a homeserver can only remove its own pushers.
     */
    private suspend fun isPushKeyUsedByOtherSessionsOnSameServer(
        pushKey: String,
        sessionId: SessionId,
    ): Boolean {
        val serverName = sessionId.domainName ?: return false
        return sessionStore.getAllSessions()
            .toUserList()
            .map(::SessionId)
            .filter { it != sessionId && it.domainName == serverName }
            .any { userPushStoreFactory.getOrCreate(it).getCurrentRegisteredPushKey() == pushKey }
            .also { Timber.tag(loggerTag.value).d("Push key used by other sessions on the same server as $sessionId: $it") }
    }

    override suspend fun unregisterPusher(
        matrixClient: MatrixClient,
        pushKey: String,
        gateway: String,
    ): Result<Unit> {
        val userDataStore = userPushStoreFactory.getOrCreate(matrixClient.sessionId)
        removeOldPushers(matrixClient)
        return matrixClient.pushersService
            .unsetHttpPusher(
                unsetHttpPusherData = UnsetHttpPusherData(
                    pushKey = pushKey,
                    appId = BuildConfig.PUSHER_APP_ID
                )
            )
            .onSuccess {
                userDataStore.setCurrentRegisteredPushKey(null)
                userDataStore.updateRegisteredPusher { pusher -> pusher?.removed() }
                failedRegistrations.remove(matrixClient.sessionId)
            }
            .onFailure { throwable ->
                Timber.tag(loggerTag.value).e(throwable, "Unable to unregister the pusher")
                // The next registration has to reach the homeserver, which may have a pusher that another session has turned off
                userDataStore.updateRegisteredPusher { it?.copy(fingerprint = "") }
                failedRegistrations.add(matrixClient.sessionId)
            }
    }
}
