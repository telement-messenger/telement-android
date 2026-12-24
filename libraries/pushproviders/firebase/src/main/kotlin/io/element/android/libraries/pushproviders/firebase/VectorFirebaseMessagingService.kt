/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.google.firebase.messaging.RemoteMessage.PRIORITY_HIGH
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.bindings
import io.element.android.libraries.core.log.logger.LoggerTag
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.push.api.push.FetchPushForegroundServiceManager
import io.element.android.libraries.pushproviders.api.PushHandler
import io.element.android.libraries.pushproviders.api.telement.ReceivedPush
import io.element.android.libraries.pushproviders.firebase.telement.DroppedPushes
import io.element.android.libraries.pushproviders.firebase.telement.LostPushKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber

private val loggerTag = LoggerTag("VectorFirebaseMessagingService", LoggerTag.PushLoggerTag)

class VectorFirebaseMessagingService : FirebaseMessagingService() {
    @Inject lateinit var firebaseNewInstallationIdHandler: FirebaseNewInstallationIdHandler
    @Inject lateinit var pushParser: FirebasePushParser
    @Inject lateinit var pushHandler: PushHandler
    @Inject lateinit var fetchPushForegroundServiceManager: FetchPushForegroundServiceManager
    @Inject lateinit var lostPushKeys: LostPushKeys
    @Inject lateinit var droppedPushes: DroppedPushes
    @AppCoroutineScope
    @Inject lateinit var coroutineScope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        bindings<VectorFirebaseMessagingServiceBindings>().inject(this)
    }

    override fun onRegistered(installationId: String) {
        super.onRegistered(installationId)

        Timber.tag(loggerTag.value).w("New Firebase installation id")
        coroutineScope.launch {
            droppedPushes.lookForMissed(firebaseNewInstallationIdHandler.handle(installationId))
        }
    }

    override fun onDeletedMessages() {
        super.onDeletedMessages()
        Timber.tag(loggerTag.value).w("Firebase has dropped messages")
        coroutineScope.launch { droppedPushes.handle() }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        Timber.tag(loggerTag.value).w("New Firebase message. Priority: ${message.priority}/${message.originalPriority}")

        val isHighPriority = message.priority == PRIORITY_HIGH
        if (isHighPriority) {
            // Acquire wakelock to ensure the device stays awake while we handle the push and schedule and run the work
            fetchPushForegroundServiceManager.start()
        }

        coroutineScope.launch {
            when (val push = pushParser.parse(message.data)) {
                null -> {
                    Timber.tag(loggerTag.value).w("Invalid data received from Firebase")
                    pushHandler.handleInvalid(
                        providerInfo = FirebaseConfig.NAME,
                        data = message.data.entries.joinToString("\n") { (key, value) -> "$key: ${value.length} characters" },
                    )
                    droppedPushes.lookForMissed(lostPushKeys.replace())
                    if (isHighPriority) {
                        fetchPushForegroundServiceManager.stop()
                    }
                }
                // Telement: closing what was read on another device can wait for the device to wake up (TL-NTF-016)
                is ReceivedPush.Counts -> {
                    pushHandler.handleCounts(
                        counts = push,
                        providerInfo = FirebaseConfig.NAME,
                    )
                    if (isHighPriority) {
                        fetchPushForegroundServiceManager.stop()
                    }
                }
                is ReceivedPush.Event -> {
                    val handled = pushHandler.handle(
                        pushData = push.pushData,
                        providerInfo = FirebaseConfig.NAME,
                    )

                    // If we failed to handle the push, we should release the wakelock early to avoid keeping the device awake for too long.
                    if (!handled && isHighPriority) {
                        fetchPushForegroundServiceManager.stop()
                    }
                }
            }
        }
    }
}
