/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.workmanager

import android.content.Context
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.binding
import io.element.android.features.networkmonitor.api.NetworkMonitor
import io.element.android.features.networkmonitor.api.NetworkStatus
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.auth.SessionRestorationException
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.exception.ClientException
import io.element.android.libraries.matrix.api.exception.isNetworkError
import io.element.android.libraries.push.api.push.FetchPushForegroundServiceManager
import io.element.android.libraries.push.impl.db.PushRequest
import io.element.android.libraries.push.impl.history.PushHistoryService
import io.element.android.libraries.push.impl.notifications.NotifiableEventResolver
import io.element.android.libraries.push.impl.notifications.NotificationResultProcessor
import io.element.android.libraries.push.impl.notifications.model.FallbackNotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.ResolvedPushEvent
import io.element.android.libraries.push.impl.push.PushRequestStatus
import io.element.android.libraries.push.impl.push.SyncOnNotifiableEvent
import io.element.android.libraries.workmanager.api.di.MetroWorkerFactory
import io.element.android.libraries.workmanager.api.di.WorkerKey
import io.element.android.services.toolbox.api.sdk.BuildVersionSdkIntProvider
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@AssistedInject
class FetchPendingNotificationsWorker(
    @Assisted private val params: WorkerParameters,
    @ApplicationContext private val context: Context,
    private val pushHistoryService: PushHistoryService,
    private val networkMonitor: NetworkMonitor,
    private val eventResolver: NotifiableEventResolver,
    private val syncOnNotifiableEvent: SyncOnNotifiableEvent,
    private val resultProcessor: NotificationResultProcessor,
    private val systemClock: SystemClock,
    private val fetchPushForegroundServiceManager: FetchPushForegroundServiceManager,
    private val buildVersionSdkIntProvider: BuildVersionSdkIntProvider,
) : CoroutineWorker(context, params) {
    private var foregroundServiceReleased = false

    override suspend fun doWork(): Result {
        Timber.d("FetchNotificationsWorker started")
        return try {
            doWorkInternal()
        } finally {
            // Make sure the foreground service is released on every exit path, including when the system cancels the worker.
            withContext(NonCancellable) {
                releaseForegroundService()
            }
        }
    }

    private suspend fun doWorkInternal(): Result {
        // RunCatching for test in debug mode
        val sessionId = runCatchingExceptions {
            inputData.getString(SyncPendingNotificationsRequestBuilder.SESSION_ID)?.let(::SessionId)
        }.getOrNull() ?: return Result.failure()

        if (!buildVersionSdkIntProvider.isAtLeast(Build.VERSION_CODES.S)) {
            // Before Android 12 the foreground service notification is displayed immediately, so release the service as soon as the work is
            // running: the wakelock was only there to make sure the scheduled work starts. See [releaseForegroundService] for newer versions.
            releaseForegroundService()
        }

        // Fetch pending requests in the last 24 hours
        val fetchSince = Instant.fromEpochMilliseconds(systemClock.epochMillis()).minus(1.days)
        val requests = pushHistoryService.getPendingPushRequests(sessionId, fetchSince).getOrNull() ?: return Result.failure()

        pushHistoryService.removeOldPushRequests(sessionId).onFailure {
            Timber.e(it, "Could not remove outdated push requests")
        }

        if (requests.isEmpty()) {
            Timber.d("No pending notifications to fetch, returning early")
            return Result.success()
        }

        checkNetworkConnection(requests)?.let { failure -> return failure }

        Timber.d("Fetching ${requests.size} push requests")

        Timber.d("Processing notification requests for session $sessionId")
        val results = eventResolver.resolveEvents(sessionId, requests)
            .fold(
                onSuccess = { results ->
                    // Update the resolved results in the queue
                    resultProcessor.emit(results)

                    results
                },
                onFailure = { throwable ->
                    // This is a failure at the fetch notification setup, not a failure for a single fetch notification operation
                    return handleSetupError(sessionId, requests, throwable) // Telement: no performance transactions (TL-DAT-015)
                }
            )

        val updatedRequests = mutableListOf<PushRequest>()
        for (request in requests) {
            val result = results[request] ?: continue
            val status = result.fold(
                onSuccess = { event ->
                    if (event is ResolvedPushEvent.Event && event.notifiableEvent is FallbackNotifiableEvent) {
                        // It couldn't be decrypted. The key may have come when the same push comes again (TL-NTF-016)
                        PushRequestStatus.FAILED
                    } else {
                        PushRequestStatus.SUCCESS
                    }
                },
                onFailure = { exception ->
                    if (exception is ClientException && exception.isNetworkError()) {
                        // Reset to pending so we can retry it later
                        PushRequestStatus.PENDING
                    } else {
                        PushRequestStatus.FAILED
                    }
                }
            )
            updatedRequests.add(request.copy(status = status.value))
        }

        Timber.d("Notifications processed successfully")

        pushHistoryService.insertOrUpdatePushRequests(updatedRequests)

        // The results have been handed over, so release the foreground service before the opportunistic sync, which deliberately takes a while
        // in the background. This keeps the service short-lived in the common case, so its notification is normally never displayed.
        releaseForegroundService()

        performOpportunisticSyncIfNeeded(mapOf(sessionId to requests))

        return if (updatedRequests.any { it.status == PushRequestStatus.PENDING.value }) retryUnlessNewPush(requests) else Result.success()
    }

    /**
     * Release the foreground service, and the wakelock it holds, that was started when the push was received. Only the first call has an effect.
     *
     * From Android 12 on, the service is kept while the events are resolved: this needs several network round trips (sliding sync, room key
     * retrieval, decryption) and, for ringing calls, waiting for the room state to be synced. While the service is running the process is in the
     * foreground service state, so the expedited job quota and Doze restrictions don't cut this work short. The system defers the notification
     * of a foreground service by 10 seconds on these versions, so it only becomes visible when the fetch is slow, which is exactly when the
     * extra time is needed.
     */
    private suspend fun releaseForegroundService() {
        if (foregroundServiceReleased) return
        foregroundServiceReleased = true
        fetchPushForegroundServiceManager.stop()
    }

    private suspend fun performOpportunisticSyncIfNeeded(
        groupedRequests: Map<SessionId, List<PushRequest>>,
    ) {
        for ((sessionId, notificationRequests) in groupedRequests) {
            runCatchingExceptions {
                syncOnNotifiableEvent(notificationRequests)
            }.onFailure {
                Timber.e(it, "Failed to sync on notifiable events for session $sessionId")
            }
        }
    }

    private suspend fun checkNetworkConnection(requests: List<PushRequest>): Result? {
        // Wait for network to be available, but not more than 10 seconds
        val hasNetwork = withTimeoutOrNull(10.seconds) {
            networkMonitor.connectivity.first { it == NetworkStatus.Connected }
        } != null

        // If there is a problem with the updated network values, report it and retry if needed
        val isNetworkBlocked = networkMonitor.isNetworkBlocked.first()
        if (reportConnectivityError(hasNetwork = hasNetwork, isNetworkBlocked = isNetworkBlocked)) {
            pushHistoryService.insertOrUpdatePushRequests(requests.map { request ->
                request.copy(retries = request.retries + 1)
            })
            return retryUnlessNewPush(requests)
        }

        return null
    }

    private fun reportConnectivityError(hasNetwork: Boolean, isNetworkBlocked: Boolean): Boolean {
        return if (!hasNetwork || isNetworkBlocked) {
            Timber.w("FetchNotificationsWorker will retry. Has network connectivity: $hasNetwork. Is network blocked: $isNetworkBlocked")
            true
        } else {
            false
        }
    }

    // False positive: this function calls the suspend function PushHistoryService.insertOrUpdatePushRequests.
    @Suppress("RedundantSuspendModifier")
    private suspend fun handleSetupError(
        sessionId: SessionId,
        requests: List<PushRequest>,
        throwable: Throwable,
    ): Result {
        // If there were failures on the setup step and they weren't recoverable, update the requests and fail
        if (throwable.cause is SessionRestorationException) {
            Timber.e(throwable, "Session $sessionId could not be restored, not retrying notification fetching")
            pushHistoryService.insertOrUpdatePushRequests(requests.map { request ->
                request.copy(status = PushRequestStatus.FAILED.value)
            })
            return Result.failure()
        }

        // If the failure is recoverable, retry
        Timber.d("Re-scheduling ${requests.size} failed notification requests for session $sessionId")

        pushHistoryService.insertOrUpdatePushRequests(requests.map { request ->
            request.copy(retries = request.retries + 1)
        })

        return retryUnlessNewPush(requests)
    }

    /**
     * Retries later, unless a push came during this run: the work queued for it fetches these requests too, and would otherwise wait out the
     * retry's delay behind this one.
     */
    private suspend fun retryUnlessNewPush(requests: List<PushRequest>): Result {
        // Before the check, as it can wait for the service of a push that is just coming in
        withContext(NonCancellable) { releaseForegroundService() }
        val sessionId = SessionId(requests.first().sessionId)
        // Not from any time, as a push older than a day is never fetched and would always count as new
        val oldestPushDate = Instant.fromEpochMilliseconds(requests.minOf { it.pushDate })
        val eventIds = requests.map { it.eventId }.toSet()
        val hasNewPush = pushHistoryService.getPendingPushRequests(sessionId, since = oldestPushDate)
            .getOrNull()
            .orEmpty()
            .any { it.eventId !in eventIds }
        return if (hasNewPush) Result.success() else Result.retry()
    }

    @ContributesIntoMap(AppScope::class, binding = binding<MetroWorkerFactory.WorkerInstanceFactory<*>>())
    @WorkerKey(FetchPendingNotificationsWorker::class)
    @AssistedFactory
    interface Factory : MetroWorkerFactory.WorkerInstanceFactory<FetchPendingNotificationsWorker>
}
