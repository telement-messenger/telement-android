/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import dev.hloth.telement.libraries.wire.LocalNotificationSettings
import dev.hloth.telement.libraries.wire.parseJsonObject
import dev.zacsweers.metro.Inject
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.push.impl.notifications.model.NotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableMessageEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableRingingCallEvent
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

/** Longer than an answer usually takes. The pushes of all accounts wait for it. */
private val ANSWER_TIME = 3.seconds

/**
 * Whether this device is silent for an account: the user has turned its notifications off, here or on another device (MSC3890).
 * Nothing notifies then but an incoming call and a missed one, which show without sound or vibration (TL-NTF-001). Turned off here
 * the device has no pusher (TL-NTF-016), so that is only for a push that was on its way or a pusher that couldn't be removed.
 */
@Inject
class DeviceSilence(
    private val userPushStoreFactory: UserPushStoreFactory,
    private val matrixClientProvider: MatrixClientProvider,
) {
    suspend fun isSilenced(sessionId: SessionId): Boolean {
        val userPushStore = userPushStoreFactory.getOrCreate(sessionId)
        val client = matrixClientProvider.getOrRestore(sessionId).getOrNull() ?: return !userPushStore.getNotificationSwitch().first().isOnHere
        val type = LocalNotificationSettings.accountDataType(client.deviceId.value)
        val synced = client.getAccountData(type)
            .onFailure { Timber.w(it, "Failed to read whether this device is silenced") }
            .getOrNull()
            ?.let(::parseJsonObject)
        // Nothing else ends a tap while the app is closed
        userPushStore.updateNotificationSwitch { it.caughtUp(synced) }
        val switch = userPushStore.getNotificationSwitch().first()
        if (switch.isOn(synced) && switch.lastTap?.isTold != true) return false
        // Another device may have changed it since the last sync or a told tap, and the next sync comes only after this push
        val newest = withTimeoutOrNull(ANSWER_TIME) { client.fetchAccountData(type).getOrNull() }?.let(::parseJsonObject)
        val isOn = if (newest == null) switch.isOn(synced) else switch.isOnNow(newest)
        return !isOn
    }
}

/** What a silenced device shows of an event: an incoming call, or the message that stands for one, without a sound. */
internal fun NotifiableEvent.whenSilenced(): NotifiableEvent? = when {
    this is NotifiableRingingCallEvent -> this
    this is NotifiableMessageEvent && isLiveRing -> withoutSound()
    else -> null
}

internal fun NotifiableEvent.withoutSound(): NotifiableEvent = if (this is NotifiableMessageEvent) copy(noisy = false) else this
