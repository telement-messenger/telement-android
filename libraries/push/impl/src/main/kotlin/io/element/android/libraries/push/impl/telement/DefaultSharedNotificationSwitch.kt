/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import dev.hloth.telement.libraries.accountdata.api.GlobalAccountData
import dev.hloth.telement.libraries.wire.LocalNotificationSettings
import dev.hloth.telement.libraries.wire.parseJsonObject
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.push.api.PushService
import io.element.android.libraries.push.api.telement.SharedNotificationSwitch
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/** Which of a tap here and the account data counts is up to `NotificationSwitch`. */
@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultSharedNotificationSwitch(
    private val matrixClient: MatrixClient,
    private val globalAccountData: GlobalAccountData,
    private val pushService: PushService,
    userPushStoreFactory: UserPushStoreFactory,
    private val clock: SystemClock,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) : SharedNotificationSwitch {
    private val userPushStore = userPushStoreFactory.getOrCreate(matrixClient.sessionId)
    private val settingsType = LocalNotificationSettings.accountDataType(matrixClient.deviceId.value)

    /** So that an older tap is never told after a newer one. */
    private val tellLock = Mutex()

    override val isOn: Flow<Boolean> = combine(
        userPushStore.getNotificationSwitch(),
        globalAccountData.observe(settingsType),
    ) { switch, settings -> switch.isOn(settings) }
        .distinctUntilChanged()

    override suspend fun set(isOn: Boolean) {
        userPushStore.updateNotificationSwitch { it.tapped(isOn, clock.epochMillis()) }
        sessionCoroutineScope.launch { tellTap() }
    }

    override suspend fun follow() {
        // At the start, back in the foreground and back online
        val syncStarts = matrixClient.roomListService.state.filter { it == RoomListService.State.Running }.map { true }
        val looks = globalAccountData.observe(settingsType).map { false }
        merge(syncStarts, looks).collect { isSyncStart ->
            catchUp()
            if (isSyncStart) {
                sessionCoroutineScope.launch { pushService.retryFailedRegistration(matrixClient) }
                tellTap()
                introduce()
            }
        }
    }

    /** Does what another device has set. */
    private suspend fun catchUp() {
        // What was synced, not the content that a change here leads to
        val settings = globalAccountData.read(settingsType).getOrElse { return }
        userPushStore.updateNotificationSwitch { it.caughtUp(settings) }
        val told = userPushStore.getNotificationSwitch().first()
        if (told.lastTap?.isTold == true) {
            // The sync can bring the tap and what another device set after it between two looks
            val newest = matrixClient.fetchAccountData(settingsType).getOrNull()?.let(::parseJsonObject)
            userPushStore.updateNotificationSwitch { if (it == told) it.caughtUp(settings, newest) else it }
        }
        val switch = userPushStore.getNotificationSwitch().first()
        if (!switch.isOnHere && switch.isOn(settings)) {
            // Turned off here, the device has no pusher. When only another one silences it, it keeps its pusher.
            userPushStore.updateNotificationSwitch { if (it == switch) it.copy(isOnHere = true) else it }
            pushService.ensurePusherIsRegistered(matrixClient)
                .onFailure { Timber.w(it, "Failed to register the pusher after another device turned notifications on") }
        }
    }

    private suspend fun tellTap() {
        tellLock.withLock {
            val switch = userPushStore.getNotificationSwitch().first()
            val tap = switch.lastTap?.takeUnless { it.isTold } ?: return
            globalAccountData.update(settingsType) { LocalNotificationSettings.withSilenced(it, !switch.isOnHere) }
                .onSuccess { userPushStore.updateNotificationSwitch { current -> current.told(tap) } }
                .onFailure { Timber.w(it, "Failed to tell the other devices whether this one notifies") }
        }
    }

    /** Lets the other devices show the switch of a new session. */
    private suspend fun introduce() {
        val settings = globalAccountData.read(settingsType).getOrElse { return }
        val switch = userPushStore.getNotificationSwitch().first()
        if (switch.lastTap != null || settings != null && LocalNotificationSettings.areWritten(settings)) return
        globalAccountData.update(settingsType) {
            if (LocalNotificationSettings.areWritten(it)) null else LocalNotificationSettings.withSilenced(it, !switch.isOnHere)
        }.onFailure { Timber.w(it, "Failed to tell the other devices about this one's notifications") }
    }
}
