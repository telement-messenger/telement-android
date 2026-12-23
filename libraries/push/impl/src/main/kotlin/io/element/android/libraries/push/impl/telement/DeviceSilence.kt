/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import dev.hloth.telement.libraries.wire.LocalNotificationSettings
import dev.zacsweers.metro.Inject
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.push.impl.notifications.model.NotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableMessageEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableRingingCallEvent
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import kotlinx.coroutines.flow.first
import timber.log.Timber

/**
 * Whether this device is silent for an account: another session silenced it (MSC3890), or its own notification switch is
 * off. Nothing notifies then but an incoming call and a missed one, which show without sound or vibration (TL-NTF-001). With
 * its own switch off the device has no pusher (TL-NTF-016), so that is only for a push that was on its way or a pusher that
 * couldn't be removed.
 */
@Inject
class DeviceSilence(
    private val userPushStoreFactory: UserPushStoreFactory,
    private val matrixClientProvider: MatrixClientProvider,
) {
    suspend fun isSilenced(sessionId: SessionId): Boolean {
        val isEnabledHere = userPushStoreFactory.getOrCreate(sessionId).getNotificationEnabledForDevice().first()
        if (!isEnabledHere) return true
        val client = matrixClientProvider.getOrRestore(sessionId).getOrNull() ?: return false
        val settings = client.getAccountData(LocalNotificationSettings.accountDataType(client.deviceId.value))
            .onFailure { Timber.w(it, "Failed to read whether this device is silenced") }
            .getOrNull()
        return settings != null && LocalNotificationSettings.isSilenced(settings)
    }
}

/** What a silenced device shows of an event: an incoming call, or the message that stands for one, without a sound. */
internal fun NotifiableEvent.whenSilenced(): NotifiableEvent? = when {
    this is NotifiableRingingCallEvent -> this
    this is NotifiableMessageEvent && isLiveRing -> withoutSound()
    else -> null
}

internal fun NotifiableEvent.withoutSound(): NotifiableEvent = if (this is NotifiableMessageEvent) copy(noisy = false) else this
