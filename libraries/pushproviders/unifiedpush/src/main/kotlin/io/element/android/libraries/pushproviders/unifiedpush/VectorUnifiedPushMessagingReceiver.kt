/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush

import android.content.Context
import android.content.Intent
import dev.hloth.telement.appconfig.PushConfig
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.bindings
import io.element.android.libraries.core.log.logger.LoggerTag
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.push.api.push.FetchPushForegroundServiceManager
import io.element.android.libraries.pushproviders.api.PushHandler
import io.element.android.libraries.pushproviders.api.telement.ReceivedPush
import io.element.android.libraries.pushproviders.unifiedpush.registration.EndpointRegistrationHandler
import io.element.android.libraries.pushproviders.unifiedpush.registration.RegistrationResult
import io.element.android.libraries.pushproviders.unifiedpush.telement.EndpointRefused
import io.element.android.libraries.pushproviders.unifiedpush.telement.RegistrationRefused
import io.element.android.libraries.pushproviders.unifiedpush.telement.SafeKeyManager
import io.element.android.libraries.pushproviders.unifiedpush.telement.UnifiedPushKeys
import io.element.android.libraries.pushproviders.unifiedpush.telement.UnreadablePushes
import io.element.android.libraries.pushproviders.unifiedpush.telement.pushKeyOf
import io.element.android.libraries.pushproviders.unifiedpush.telement.toPushKeySet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.MessagingReceiver
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage
import org.unifiedpush.android.connector.keys.KeyManager
import timber.log.Timber

private val loggerTag = LoggerTag("VectorUnifiedPushMessagingReceiver", LoggerTag.PushLoggerTag)

class VectorUnifiedPushMessagingReceiver : MessagingReceiver() {
    @Inject lateinit var pushParser: UnifiedPushParser
    @Inject lateinit var pushHandler: PushHandler
    @Inject lateinit var unifiedPushStore: UnifiedPushStore
    @Inject lateinit var newGatewayHandler: UnifiedPushNewGatewayHandler
    @Inject lateinit var removedGatewayHandler: UnifiedPushRemovedGatewayHandler
    @Inject lateinit var endpointRegistrationHandler: EndpointRegistrationHandler
    @Inject lateinit var fetchPushForegroundServiceManager: FetchPushForegroundServiceManager
    @Inject lateinit var unifiedPushKeys: UnifiedPushKeys
    @Inject lateinit var unreadablePushes: UnreadablePushes

    @AppCoroutineScope
    @Inject lateinit var coroutineScope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        // We only need to inject this object once
        if (!this::pushParser.isInitialized) {
            context.bindings<VectorUnifiedPushMessagingReceiverBindings>().inject(this)
        }
        super.onReceive(context, intent)
    }

    override fun getKeyManager(context: Context): KeyManager = SafeKeyManager(super.getKeyManager(context))

    /**
     * Called when message is received. The message contains the full POST body of the push message.
     *
     * @param context the Android context
     * @param message the message
     * @param instance connection, for multi-account
     */
    override fun onMessage(context: Context, message: PushMessage, instance: String) {
        // Start the foreground service to ensure the device stays awake while we handle the push and schedule and run the work.
        fetchPushForegroundServiceManager.start()

        Timber.tag(loggerTag.value).d("New message, decrypted: ${message.decrypted}")
        coroutineScope.launch {
            when (val push = pushParser.parse(message, instance)) {
                null -> {
                    Timber.tag(loggerTag.value).w("Invalid data received from UnifiedPush")
                    pushHandler.handleInvalid(
                        providerInfo = "${UnifiedPushConfig.NAME} - $instance",
                        data = "${message.content.size} bytes, decrypted: ${message.decrypted}",
                    )
                    if (!message.decrypted) unreadablePushes.onReceived(instance)
                    fetchPushForegroundServiceManager.stop()
                }
                // Telement: closing what was read on another device can wait for the device to wake up (TL-NTF-016)
                is ReceivedPush.Counts -> {
                    pushHandler.handleCounts(
                        counts = push,
                        providerInfo = "${UnifiedPushConfig.NAME} - $instance",
                    )
                    fetchPushForegroundServiceManager.stop()
                }
                is ReceivedPush.Event -> {
                    val handled = pushHandler.handle(
                        pushData = push.pushData,
                        providerInfo = "${UnifiedPushConfig.NAME} - $instance",
                    )

                    // If we failed to handle the push, we should stop the foreground service early to avoid keeping the device awake for too long.
                    if (!handled) {
                        fetchPushForegroundServiceManager.stop()
                    }
                }
            }
        }
    }

    /**
     * Called when a new endpoint is to be used for sending push messages.
     * You should send the endpoint to your application server and sync for missing notifications.
     */
    override fun onNewEndpoint(context: Context, endpoint: PushEndpoint, instance: String) {
        Timber.tag(loggerTag.value).w("onNewEndpoint: $endpoint")
        coroutineScope.launch {
            val pushKey = pushKeyOf(endpoint.url)
            val keys = endpoint.pubKeySet?.toPushKeySet() ?: unifiedPushKeys.renew(instance)
            val registration = when {
                // A temporary one is from a push app that stands in for the chosen one, whose endpoint may still work
                pushKey == null -> if (endpoint.temporary) Result.failure(EndpointRefused()) else newGatewayHandler.refuse(instance)
                keys == null -> Result.failure(IllegalStateException("No keys to encrypt pushes to"))
                else -> newGatewayHandler.handle(pushKey, PushConfig.GATEWAY_URL, instance, keys)
            }
            val result = registration
                .onFailure {
                    Timber.tag(loggerTag.value).e(it, "Failed to handle new gateway")
                    val lastEndpoint = unifiedPushStore.getEndpoint(instance)
                    if (pushKey != null && lastEndpoint != null && lastEndpoint != pushKey) {
                        // The homeserver has an endpoint that the push app has replaced, and nobody may be waiting for this one.
                        // Trying again doesn't help one that is refused
                        pushHandler.handleCounts(ReceivedPush.Counts(instance, unread = null), "${UnifiedPushConfig.NAME} - $instance")
                    }
                }
                .onSuccess {
                    unifiedPushStore.storeUpEndpoint(instance, pushKey)
                }
            endpointRegistrationHandler.registrationDone(
                RegistrationResult(
                    clientSecret = instance,
                    result = result,
                )
            )
        }
    }

    /**
     * Called when the registration is not possible, eg. no network.
     */
    override fun onRegistrationFailed(context: Context, reason: FailedReason, instance: String) {
        Timber.tag(loggerTag.value).e("onRegistrationFailed for $instance, reason: $reason")
        coroutineScope.launch {
            endpointRegistrationHandler.registrationDone(
                RegistrationResult(
                    clientSecret = instance,
                    result = Result.failure(RegistrationRefused(reason)),
                )
            )
        }
    }

    /**
     * Called when this application is unregistered from receiving push messages.
     */
    override fun onUnregistered(context: Context, instance: String) {
        Timber.tag(loggerTag.value).w("onUnregistered $instance")
        coroutineScope.launch {
            removedGatewayHandler.handle(instance)
        }
    }
}
