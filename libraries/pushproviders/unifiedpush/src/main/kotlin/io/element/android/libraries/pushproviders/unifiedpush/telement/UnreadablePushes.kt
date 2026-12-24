/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush.telement

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.extensions.flatMap
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.push.api.PushService
import io.element.android.libraries.pushproviders.api.PushHandler
import io.element.android.libraries.pushproviders.api.telement.ReceivedPush
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushConfig
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import io.element.android.libraries.pushstore.api.clientsecret.PushClientSecret
import io.element.android.services.toolbox.api.systemclock.SystemClock
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.hours

/** Anyone who knows the endpoint can send something unreadable. */
private val INTERVAL = 1.hours

/**
 * A push that isn't encrypted to this device's keys (TL-NTF-016) can mean that the homeserver has other ones, or another gateway:
 * after an update until the app is opened, or when this device has lost its keys. Every message would be missed then.
 */
@SingleIn(AppScope::class)
@Inject
class UnreadablePushes(
    private val pushClientSecret: PushClientSecret,
    private val matrixClientProvider: MatrixClientProvider,
    private val pushService: PushService,
    private val userPushStoreFactory: UserPushStoreFactory,
    private val pushHandler: PushHandler,
    private val clock: SystemClock,
) {
    private val lastTries = ConcurrentHashMap<String, Long>()

    /**
     * Registers the account again, which makes keys where there are none. The homeserver only hears of it when something has changed.
     * Then, or when that fails, more pushes than this one may have been missed, which a run in the background looks for.
     */
    suspend fun onReceived(clientSecret: String) {
        val now = clock.epochMillis()
        val lastTry = lastTries[clientSecret]
        if (lastTry != null && now - lastTry in 0..INTERVAL.inWholeMilliseconds) return
        lastTries[clientSecret] = now
        val sessionId = pushClientSecret.getUserIdFromSecret(clientSecret) ?: return
        val userPushStore = userPushStoreFactory.getOrCreate(sessionId)
        val lastFingerprint = userPushStore.getRegisteredPusher()?.fingerprint
        val result = matrixClientProvider.getOrRestore(sessionId)
            .flatMap { it.registerAgain() }
            .onFailure { Timber.w(it, "Failed to register the pusher again after a push that can't be read") }
        if (result.isFailure || userPushStore.getRegisteredPusher()?.fingerprint != lastFingerprint) {
            pushHandler.handleCounts(ReceivedPush.Counts(clientSecret, unread = null), "${UnifiedPushConfig.NAME} - $clientSecret")
        }
    }

    private suspend fun MatrixClient.registerAgain(): Result<Unit> {
        val pushProvider = pushService.getCurrentPushProvider(sessionId)
        val distributor = pushProvider?.getCurrentDistributor(sessionId) ?: return Result.success(Unit)
        return pushService.registerWith(matrixClient = this, pushProvider = pushProvider, distributor = distributor)
    }
}
