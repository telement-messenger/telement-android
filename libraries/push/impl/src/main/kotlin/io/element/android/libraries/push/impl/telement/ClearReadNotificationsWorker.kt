/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import io.element.android.features.networkmonitor.api.NetworkMonitor
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.push.impl.notifications.model.FallbackNotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.InviteNotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableMessageEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableRingingCallEvent
import io.element.android.libraries.push.impl.notifications.model.SimpleNotifiableEvent
import io.element.android.libraries.workmanager.api.WorkManagerRequestBuilder
import io.element.android.libraries.workmanager.api.WorkManagerRequestWrapper
import io.element.android.libraries.workmanager.api.WorkManagerScheduler
import io.element.android.libraries.workmanager.api.WorkManagerWorkerType
import io.element.android.libraries.workmanager.api.di.MetroWorkerFactory
import io.element.android.libraries.workmanager.api.di.WorkerKey
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.flow.first
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap

/** Runs [ClearReadNotifications] after a push with only the unread count, or once Google has dropped pushes (TL-NTF-016). */
@AssistedInject
class ClearReadNotificationsWorker(
    @Assisted private val params: WorkerParameters,
    @ApplicationContext private val context: Context,
    private val clearReadNotifications: ClearReadNotifications,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val sessionId = inputData.getString(SESSION_ID)?.let(::SessionId) ?: return Result.failure()
        // The next push or opening the app looks again, so there is no retry
        runCatchingExceptions { clearReadNotifications(sessionId, wereDropped = inputData.getBoolean(WERE_DROPPED, false)) }
            .onFailure { Timber.w(it, "Failed to clear the notifications read on another device") }
        return Result.success()
    }

    @ContributesIntoMap(AppScope::class, binding = binding<MetroWorkerFactory.WorkerInstanceFactory<*>>())
    @WorkerKey(ClearReadNotificationsWorker::class)
    @AssistedFactory
    interface Factory : MetroWorkerFactory.WorkerInstanceFactory<ClearReadNotificationsWorker>

    companion object {
        const val SESSION_ID = "session_id"
        const val WERE_DROPPED = "were_dropped"
    }
}

/**
 * Schedules [ClearReadNotificationsWorker] when it may have something to do. With the chat open on another device, the push
 * that says a message was read usually comes while this device still fetches the message. So the time of that push is kept
 * before looking at the screen, and is looked at again once the message is on it: one of the two always finds the other.
 */
@SingleIn(AppScope::class)
@Inject
class ClearReadNotificationsScheduler(
    private val readNotifications: ReadNotifications,
    private val networkMonitor: NetworkMonitor,
    private val workManagerScheduler: WorkManagerScheduler,
    private val systemClock: SystemClock,
) {
    private val lastCountsAt = ConcurrentHashMap<SessionId, Long>()

    /** A push with only the unread count has come. Does nothing without a message or an invite on the screen. */
    suspend fun onCounts(sessionId: SessionId) {
        lastCountsAt[sessionId] = systemClock.epochMillis()
        if (readNotifications.roomIds(sessionId).isNotEmpty()) schedule(sessionId)
    }

    /** Pushes have been dropped, which may have been for messages that aren't on the screen. */
    suspend fun onDropped(sessionId: SessionId) = schedule(sessionId, wereDropped = true)

    /** These events are on the screen now. Does nothing unless such a push has come since the oldest was sent, or at all when that isn't known. */
    suspend fun onShown(events: List<NotifiableEvent>) {
        events.groupBy { it.sessionId }.forEach { (sessionId, eventsOfSession) ->
            val countsAt = lastCountsAt[sessionId] ?: return@forEach
            if (eventsOfSession.any { it.sentAt() <= countsAt }) schedule(sessionId)
        }
    }

    private suspend fun schedule(sessionId: SessionId, wereDropped: Boolean = false) {
        workManagerScheduler.submit(ClearReadNotificationsRequestBuilder(sessionId, wereDropped, networkMonitor))
    }

    /** An invite and an event that couldn't be read only have the time this device handled them, which is after the push. */
    private fun NotifiableEvent.sentAt(): Long = when (this) {
        is NotifiableMessageEvent -> timestamp
        is SimpleNotifiableEvent -> timestamp
        is NotifiableRingingCallEvent -> timestamp
        is InviteNotifiableEvent,
        is FallbackNotifiableEvent -> 0L
    }
}

/**
 * One run per session: each push starts it anew, as reading several chats on another device sends one for each. That must not end a run
 * for dropped pushes, so those have their own.
 */
class ClearReadNotificationsRequestBuilder(
    private val sessionId: SessionId,
    private val wereDropped: Boolean,
    private val networkMonitor: NetworkMonitor,
) : WorkManagerRequestBuilder {
    override suspend fun build(): Result<List<WorkManagerRequestWrapper>> {
        // Without the internet the system never sees a usable network
        val networkType = if (networkMonitor.isInAirGappedEnvironment.first()) NetworkType.NOT_REQUIRED else NetworkType.CONNECTED
        val request = OneTimeWorkRequestBuilder<ClearReadNotificationsWorker>()
            .setInputData(
                workDataOf(
                    ClearReadNotificationsWorker.SESSION_ID to sessionId.value,
                    ClearReadNotificationsWorker.WERE_DROPPED to wereDropped,
                )
            )
            .setConstraints(Constraints.Builder().setRequiredNetworkType(networkType).build())
            .build()
        val name = if (wereDropped) "dropped-pushes-$sessionId" else "read-notifications-$sessionId"
        val type = WorkManagerWorkerType.Unique(name = name, policy = ExistingWorkPolicy.REPLACE)
        return Result.success(listOf(WorkManagerRequestWrapper(request, type)))
    }
}
