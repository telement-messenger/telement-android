/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.workmanager

import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.impl.utils.taskexecutor.WorkManagerTaskExecutor
import androidx.work.workDataOf
import com.google.common.truth.Truth.assertThat
import com.google.common.util.concurrent.ListenableFuture
import io.element.android.features.networkmonitor.api.NetworkStatus
import io.element.android.features.networkmonitor.test.FakeNetworkMonitor
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.exception.ClientException
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.push.impl.db.PushRequest
import io.element.android.libraries.push.impl.history.FakePushHistoryService
import io.element.android.libraries.push.impl.notifications.FakeNotifiableEventResolver
import io.element.android.libraries.push.impl.notifications.FakeNotificationResultProcessor
import io.element.android.libraries.push.impl.notifications.fixtures.aFallbackNotifiableEvent
import io.element.android.libraries.push.impl.notifications.fixtures.aNotifiableMessageEvent
import io.element.android.libraries.push.impl.notifications.fixtures.aPushRequest
import io.element.android.libraries.push.impl.notifications.model.ResolvedPushEvent
import io.element.android.libraries.push.impl.push.PushRequestStatus
import io.element.android.libraries.push.impl.push.SyncOnNotifiableEvent
import io.element.android.libraries.push.test.push.FakeFetchPushForegroundServiceManager
import io.element.android.libraries.workmanager.api.WorkManagerRequestBuilder
import io.element.android.libraries.workmanager.api.di.MetroWorkerFactory
import io.element.android.services.toolbox.test.sdk.FakeBuildVersionSdkIntProvider
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class FetchPendingNotificationWorkerTest : RobolectricTest() {
    // Telement: a push that comes again is ignored only when the user has seen what it is for (TL-NTF-016)
    @Test
    fun `test - an event that couldn't be decrypted doesn't count as fetched`() = runTest {
        val statuses = listOf(
            aFallbackNotifiableEvent() to PushRequestStatus.FAILED,
            aNotifiableMessageEvent() to PushRequestStatus.SUCCESS,
        )
        for ((event, status) in statuses) {
            val replaced = mutableListOf<PushRequest>()
            val worker = createWorker(
                input = "@alice:matrix.org",
                eventResolver = FakeNotifiableEventResolver { _, requests ->
                    Result.success(requests.associateWith { Result.success(ResolvedPushEvent.Event(event)) })
                },
                pushHistoryService = FakePushHistoryService(
                    getPendingPushRequests = { _, _ -> Result.success(listOf(aPushRequest())) },
                    replacePushRequests = {
                        replaced += it
                        Result.success(Unit)
                    },
                    removeOldPushRequests = { Result.success(Unit) },
                ),
                resultProcessor = FakeNotificationResultProcessor(emit = {}),
                pushHandlingWakeLock = FakeFetchPushForegroundServiceManager(unlock = { true }),
            )

            assertThat(worker.doWork()).isEqualTo(ListenableWorker.Result.success())

            assertThat(replaced.single().status).isEqualTo(status.value)
        }
    }

    @Test
    fun `test - success`() = runTest {
        val callOrder = mutableListOf<String>()
        var synced = false
        val syncOnNotifiableEventLambda = SyncOnNotifiableEvent {
            synced = true
            callOrder += "sync"
        }
        val emitResultLambda = lambdaRecorder<Map<PushRequest, Result<ResolvedPushEvent>>, Unit> { callOrder += "emit" }
        val processor = FakeNotificationResultProcessor(emit = emitResultLambda)
        val stopForegroundServiceLambda = lambdaRecorder<Boolean> {
            callOrder += "stop"
            true
        }

        val getPendingResultsLambda = lambdaRecorder<SessionId, Instant?, Result<List<PushRequest>>> { _, _ -> Result.success(listOf(aPushRequest())) }
        val replacePushRequestsLambda = lambdaRecorder<List<PushRequest>, Result<Unit>> { Result.success(Unit) }
        val removeOldPushRequestsLambda = lambdaRecorder<SessionId, Result<Unit>> { Result.success(Unit) }
        val pushHistoryService = FakePushHistoryService(
            getPendingPushRequests = getPendingResultsLambda,
            replacePushRequests = replacePushRequestsLambda,
            removeOldPushRequests = removeOldPushRequestsLambda,
        )

        val worker = createWorker(
            input = "@alice:matrix.org",
            pushHistoryService = pushHistoryService,
            resultProcessor = processor,
            syncOnNotifiableEvent = syncOnNotifiableEventLambda,
            pushHandlingWakeLock = FakeFetchPushForegroundServiceManager(unlock = stopForegroundServiceLambda),
        )

        val result = worker.doWork()

        // The expected data is fetched and replaced from the service
        getPendingResultsLambda.assertions().isCalledOnce()
        replacePushRequestsLambda.assertions().isCalledOnce()
        removeOldPushRequestsLambda.assertions().isCalledOnce()

        // The process finished successfully
        assertThat(result).isEqualTo(ListenableWorker.Result.success())

        // A result was emitted
        emitResultLambda.assertions().isCalledOnce()

        // An opportunistic sync was triggered
        assertThat(synced).isTrue()

        // The foreground service is released once, after the results were handed over and before the opportunistic sync
        stopForegroundServiceLambda.assertions().isCalledOnce()
        assertThat(callOrder).containsExactly("emit", "stop", "sync").inOrder()
    }

    @Test
    fun `test - before Android 12 the foreground service is released as soon as the work runs`() = runTest {
        val callOrder = mutableListOf<String>()
        val syncOnNotifiableEventLambda = SyncOnNotifiableEvent { callOrder += "sync" }
        val emitResultLambda = lambdaRecorder<Map<PushRequest, Result<ResolvedPushEvent>>, Unit> { callOrder += "emit" }
        val processor = FakeNotificationResultProcessor(emit = emitResultLambda)
        val stopForegroundServiceLambda = lambdaRecorder<Boolean> {
            callOrder += "stop"
            true
        }
        val pushHistoryService = FakePushHistoryService(
            getPendingPushRequests = { _, _ -> Result.success(listOf(aPushRequest())) },
            replacePushRequests = { Result.success(Unit) },
            removeOldPushRequests = { Result.success(Unit) },
        )

        val worker = createWorker(
            input = "@alice:matrix.org",
            pushHistoryService = pushHistoryService,
            resultProcessor = processor,
            syncOnNotifiableEvent = syncOnNotifiableEventLambda,
            pushHandlingWakeLock = FakeFetchPushForegroundServiceManager(unlock = stopForegroundServiceLambda),
            buildVersionSdkIntProvider = FakeBuildVersionSdkIntProvider(30),
        )

        val result = worker.doWork()

        assertThat(result).isEqualTo(ListenableWorker.Result.success())

        // The foreground service is released once, before the events are resolved, since its notification would be displayed immediately
        stopForegroundServiceLambda.assertions().isCalledOnce()
        assertThat(callOrder).containsExactly("stop", "emit", "sync").inOrder()
    }

    @Test
    fun `test - invalid input fails the work`() = runTest {
        val stopForegroundServiceLambda = lambdaRecorder<Boolean> { true }
        val worker = createWorker(
            input = "!alice:matrix.org",
            pushHandlingWakeLock = FakeFetchPushForegroundServiceManager(unlock = stopForegroundServiceLambda),
        )

        val result = worker.doWork()

        // The process failed
        assertThat(result).isEqualTo(ListenableWorker.Result.failure())

        // The foreground service is still stopped
        stopForegroundServiceLambda.assertions().isCalledOnce()
    }

    @Test
    fun `test - no network connectivity fails the work`() = runTest {
        val networkMonitor = FakeNetworkMonitor(initialStatus = NetworkStatus.Disconnected)
        val emitResultLambda = lambdaRecorder<Map<PushRequest, Result<ResolvedPushEvent>>, Unit> {}
        val processor = FakeNotificationResultProcessor(emit = emitResultLambda)
        val pushHistoryService = FakePushHistoryService(
            getPendingPushRequests = { _, _ -> Result.success(listOf(aPushRequest())) },
            replacePushRequests = { Result.success(Unit) },
            removeOldPushRequests = { Result.success(Unit) },
        )
        val stopForegroundServiceLambda = lambdaRecorder<Boolean> { true }
        val worker = createWorker(
            input = "@alice:matrix.org",
            networkMonitor = networkMonitor,
            resultProcessor = processor,
            pushHistoryService = pushHistoryService,
            pushHandlingWakeLock = FakeFetchPushForegroundServiceManager(unlock = stopForegroundServiceLambda),
        )

        val result = worker.doWork()

        advanceTimeBy(10.seconds)

        // The process failed due to a timeout in getting the network connectivity, a retry is scheduled
        assertThat(result).isEqualTo(ListenableWorker.Result.retry())

        // The foreground service is still stopped
        stopForegroundServiceLambda.assertions().isCalledOnce()
    }

    @Test
    fun `test - failing to setup retries the work`() = runTest {
        val submitWorkerLambda = lambdaRecorder<WorkManagerRequestBuilder, Unit> {}
        val emitResultLambda = lambdaRecorder<Map<PushRequest, Result<ResolvedPushEvent>>, Unit> {}
        val processor = FakeNotificationResultProcessor(emit = emitResultLambda)
        val pushHistoryService = FakePushHistoryService(
            getPendingPushRequests = { _, _ -> Result.success(listOf(aPushRequest())) },
            replacePushRequests = { Result.success(Unit) },
            removeOldPushRequests = { Result.success(Unit) },
        )

        val resolver = FakeNotifiableEventResolver(
            resolveEventsResult = { _, _ -> Result.failure(Exception("Failed to resolve events")) }
        )

        val worker = createWorker(
            input = "@alice:matrix.org",
            eventResolver = resolver,
            resultProcessor = processor,
            pushHistoryService = pushHistoryService,
        )

        val result = worker.doWork()

        assertThat(result).isEqualTo(ListenableWorker.Result.retry())
        // Never called since we don't need to re-submit
        submitWorkerLambda.assertions().isNeverCalled()
    }

    @Test
    fun `test - failing to resolve events with recoverable error retries the work`() {
        val pushRequest = aPushRequest()
        runTest {
            val submitWorkerLambda = lambdaRecorder<WorkManagerRequestBuilder, Unit> {}
            val emitResultLambda = lambdaRecorder<Map<PushRequest, Result<ResolvedPushEvent>>, Unit> {}
            val processor = FakeNotificationResultProcessor(emit = emitResultLambda)
            val pushHistoryService = FakePushHistoryService(
                getPendingPushRequests = { _, _ -> Result.success(listOf(pushRequest)) },
                replacePushRequests = { Result.success(Unit) },
                removeOldPushRequests = { Result.success(Unit) },
            )

            val resolver = FakeNotifiableEventResolver(
                resolveEventsResult = { _, _ ->
                    Result.success(mapOf(pushRequest to Result.failure(ClientException.Generic("error sending request for url", null))))
                }
            )

            val worker = createWorker(
                input = "@alice:matrix.org",
                eventResolver = resolver,
                resultProcessor = processor,
                pushHistoryService = pushHistoryService,
            )

            val result = worker.doWork()

            assertThat(result).isEqualTo(ListenableWorker.Result.retry())

            // Never called since we don't need to re-submit
            submitWorkerLambda.assertions().isNeverCalled()

            // We do save the updated events to the push DB
            emitResultLambda.assertions().isCalledOnce()
        }
    }

    @Test
    fun `test - failing to resolve events with unrecoverable error saves the new state and ends as success`() {
        val pushRequest = aPushRequest()
        runTest {
            val submitWorkerLambda = lambdaRecorder<WorkManagerRequestBuilder, Unit> {}
            val emitResultLambda = lambdaRecorder<Map<PushRequest, Result<ResolvedPushEvent>>, Unit> {}
            val processor = FakeNotificationResultProcessor(emit = emitResultLambda)
            val pushHistoryService = FakePushHistoryService(
                getPendingPushRequests = { _, _ -> Result.success(listOf(pushRequest)) },
                replacePushRequests = { Result.success(Unit) },
                removeOldPushRequests = { Result.success(Unit) },
            )

            val resolver = FakeNotifiableEventResolver(
                resolveEventsResult = { _, _ ->
                    Result.success(mapOf(pushRequest to Result.failure(IllegalStateException("Unrecoverable"))))
                }
            )

            val worker = createWorker(
                input = "@alice:matrix.org",
                eventResolver = resolver,
                resultProcessor = processor,
                pushHistoryService = pushHistoryService,
            )

            val result = worker.doWork()

            assertThat(result).isEqualTo(ListenableWorker.Result.success())

            // Never called since we don't need to re-submit
            submitWorkerLambda.assertions().isNeverCalled()

            // We do save the updated events to the push DB
            emitResultLambda.assertions().isCalledOnce()
        }
    }

    // Telement: a push that comes during a run that fails doesn't wait for its retry (TL-NTF-016)
    @Test
    fun `test - without a network, a push that came meanwhile takes over the retry`() = testNewPushDuringFailedRun(
        networkMonitor = FakeNetworkMonitor(initialStatus = NetworkStatus.Disconnected),
    )

    @Test
    fun `test - failing to setup, a push that came meanwhile takes over the retry`() = testNewPushDuringFailedRun(
        resolveEvents = { Result.failure(Exception("Failed to resolve events")) },
    )

    @Test
    fun `test - failing to resolve events with recoverable error, a push that came meanwhile takes over the retry`() = testNewPushDuringFailedRun(
        resolveEvents = { request -> Result.success(mapOf(request to Result.failure(ClientException.Generic("error sending request for url", null)))) },
    )

    private fun testNewPushDuringFailedRun(
        networkMonitor: FakeNetworkMonitor = FakeNetworkMonitor(),
        resolveEvents: (PushRequest) -> Result<Map<PushRequest, Result<ResolvedPushEvent>>> = { Result.success(emptyMap()) },
    ) = runTest {
        val first = aPushRequest()
        val second = aPushRequest(eventId = AN_EVENT_ID_2)
        val sinceDates = mutableListOf<Instant?>()
        val callOrder = mutableListOf<String>()
        val worker = createWorker(
            input = A_SESSION_ID.value,
            networkMonitor = networkMonitor,
            eventResolver = FakeNotifiableEventResolver(resolveEventsResult = { _, _ -> resolveEvents(first) }),
            resultProcessor = FakeNotificationResultProcessor(emit = {}),
            pushHistoryService = FakePushHistoryService(
                getPendingPushRequests = { _, since ->
                    callOrder += "pending"
                    sinceDates.add(since)
                    Result.success(if (sinceDates.size == 1) listOf(first) else listOf(first, second))
                },
                replacePushRequests = { Result.success(Unit) },
                removeOldPushRequests = { Result.success(Unit) },
            ),
            pushHandlingWakeLock = FakeFetchPushForegroundServiceManager(unlock = {
                callOrder += "stop"
                true
            }),
        )
        assertThat(worker.doWork()).isEqualTo(ListenableWorker.Result.success())
        assertThat(sinceDates.last()).isEqualTo(Instant.fromEpochMilliseconds(first.pushDate))
        // Releasing the service can wait for the one of a push that comes in, so the check for new pushes is last
        assertThat(callOrder).containsExactly("pending", "stop", "pending").inOrder()
    }

    private fun TestScope.createWorker(
        input: String,
        networkMonitor: FakeNetworkMonitor = FakeNetworkMonitor(),
        eventResolver: FakeNotifiableEventResolver = FakeNotifiableEventResolver(resolveEventsResult = { _, _ -> Result.success(emptyMap()) }),
        syncOnNotifiableEvent: SyncOnNotifiableEvent = SyncOnNotifiableEvent {},
        pushHistoryService: FakePushHistoryService = FakePushHistoryService(),
        resultProcessor: FakeNotificationResultProcessor = FakeNotificationResultProcessor(),
        systemClock: FakeSystemClock = FakeSystemClock(),
        pushHandlingWakeLock: FakeFetchPushForegroundServiceManager = FakeFetchPushForegroundServiceManager(),
        buildVersionSdkIntProvider: FakeBuildVersionSdkIntProvider = FakeBuildVersionSdkIntProvider(33),
    ) = FetchPendingNotificationsWorker(
        params = createWorkerParams(workDataOf("session_id" to input)),
        context = InstrumentationRegistry.getInstrumentation().context,
        networkMonitor = networkMonitor,
        eventResolver = eventResolver,
        syncOnNotifiableEvent = syncOnNotifiableEvent,
        pushHistoryService = pushHistoryService,
        resultProcessor = resultProcessor,
        systemClock = systemClock,
        fetchPushForegroundServiceManager = pushHandlingWakeLock,
        buildVersionSdkIntProvider = buildVersionSdkIntProvider,
    )

    private fun TestScope.createWorkerParams(
        inputData: Data = Data.EMPTY,
    ): WorkerParameters = WorkerParameters(
        UUID.randomUUID(),
        inputData,
        emptySet(),
        WorkerParameters.RuntimeExtras(),
        0,
        0,
        Executors.newSingleThreadExecutor(),
        backgroundScope.coroutineContext,
        WorkManagerTaskExecutor(Executors.newSingleThreadExecutor()),
        MetroWorkerFactory(emptyMap()),
        { context, id, data -> FakeListenableFuture() },
        { context, id, foregroundInfo -> FakeListenableFuture() },
    )
}

class FakeListenableFuture<T> : ListenableFuture<T> {
    override fun addListener(listener: Runnable, executor: Executor) = Unit
    override fun cancel(mayInterruptIfRunning: Boolean): Boolean = true
    override fun get(): T? = null
    override fun get(timeout: Long, unit: TimeUnit?): T? = null
    override fun isCancelled(): Boolean = false
    override fun isDone(): Boolean = false
}
