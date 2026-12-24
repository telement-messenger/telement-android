/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush

import dev.hloth.telement.libraries.pushcrypto.PushKeySet
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.extensions.flatMap
import io.element.android.libraries.core.log.logger.LoggerTag
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.push.api.PushService
import io.element.android.libraries.pushproviders.api.PusherSubscriber
import io.element.android.libraries.pushproviders.unifiedpush.telement.EndpointRefused
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import io.element.android.libraries.pushstore.api.clientsecret.PushClientSecret
import timber.log.Timber

private val loggerTag = LoggerTag("DefaultUnifiedPushNewGatewayHandler", LoggerTag.PushLoggerTag)

/**
 * Handle new endpoint received from UnifiedPush. Will update the session matching the client secret.
 */
interface UnifiedPushNewGatewayHandler {
    // Telement: only this device can read its pushes (TL-NTF-016)
    suspend fun handle(endpoint: String, pushGateway: String, clientSecret: String, keys: PushKeySet): Result<Unit>

    /**
     * For an endpoint that the push gateway doesn't send to. The pusher of the one before it is removed, as its pushes would get lost,
     * or arrive through another gateway that doesn't encrypt them. If there was one, the user is told: a push app can change its
     * server at any time, and nothing arrives from then on.
     *
     * @return always a failure with [EndpointRefused].
     */
    suspend fun refuse(clientSecret: String): Result<Unit>
}

@ContributesBinding(AppScope::class)
class DefaultUnifiedPushNewGatewayHandler(
    private val pusherSubscriber: PusherSubscriber,
    private val userPushStoreFactory: UserPushStoreFactory,
    private val pushClientSecret: PushClientSecret,
    private val matrixClientProvider: MatrixClientProvider,
    private val unregisterUnifiedPushUseCase: UnregisterUnifiedPushUseCase,
    private val pushService: PushService,
) : UnifiedPushNewGatewayHandler {
    override suspend fun handle(endpoint: String, pushGateway: String, clientSecret: String, keys: PushKeySet): Result<Unit> {
        // Register the pusher for the session with this client secret, if is it using UnifiedPush.
        val userId = pushClientSecret.getUserIdFromSecret(clientSecret) ?: return Result.failure<Unit>(
            IllegalStateException("Unable to retrieve session")
        ).also {
            Timber.tag(loggerTag.value).w("Unable to retrieve session")
        }
        val userDataStore = userPushStoreFactory.getOrCreate(userId)
        return if (userDataStore.getPushProviderName() == UnifiedPushConfig.NAME) {
            matrixClientProvider
                .getOrRestore(userId)
                .flatMap { client ->
                    pusherSubscriber.registerPusher(client, endpoint, pushGateway, keys)
                }
                .onFailure {
                    Timber.tag(loggerTag.value).w(it, "Unable to register pusher")
                }
        } else {
            Timber.tag(loggerTag.value).d("This session is not using UnifiedPush pusher")
            Result.failure(
                IllegalStateException("This session is not using UnifiedPush pusher")
            )
        }
    }

    override suspend fun refuse(clientSecret: String): Result<Unit> {
        val refusal = Result.failure<Unit>(EndpointRefused())
        val userId = pushClientSecret.getUserIdFromSecret(clientSecret) ?: return refusal
        val userPushStore = userPushStoreFactory.getOrCreate(userId)
        if (userPushStore.getPushProviderName() == UnifiedPushConfig.NAME) {
            val hadPusher = userPushStore.getCurrentRegisteredPushKey() != null
            matrixClientProvider
                .getOrRestore(userId)
                .flatMap { client -> unregisterUnifiedPushUseCase.unregister(client, clientSecret, unregisterUnifiedPush = false) }
                .onFailure { Timber.tag(loggerTag.value).w(it, "Unable to remove the pusher of the last endpoint") }
            if (hadPusher) pushService.onServiceUnregistered(userId)
        }
        return refusal
    }
}
