/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.libraries.push.impl.push

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.features.networkmonitor.test.FakeNetworkMonitor
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.meta.BuildMeta
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SECRET
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.matrix.test.core.aBuildMeta
import io.element.android.libraries.push.impl.db.PushRequest
import io.element.android.libraries.push.impl.history.FakePushHistoryService
import io.element.android.libraries.push.impl.history.PushHistoryService
import io.element.android.libraries.push.impl.notifications.FakeNotificationResultProcessor
import io.element.android.libraries.push.impl.telement.ClearReadNotificationsScheduler
import io.element.android.libraries.push.impl.telement.InMemoryNotificationDrawer
import io.element.android.libraries.push.impl.telement.ReadNotifications
import io.element.android.libraries.push.impl.telement.aShownMessage
import io.element.android.libraries.push.impl.telement.createShownMessages
import io.element.android.libraries.push.impl.test.DefaultTestPush
import io.element.android.libraries.push.impl.troubleshoot.DiagnosticPushHandler
import io.element.android.libraries.push.impl.workmanager.FakeSyncPendingNotificationsRequestBuilder
import io.element.android.libraries.push.impl.workmanager.SyncPendingNotificationsRequestBuilder
import io.element.android.libraries.pushproviders.api.PushData
import io.element.android.libraries.pushproviders.api.telement.ReceivedPush
import io.element.android.libraries.pushstore.api.clientsecret.PushClientSecret
import io.element.android.libraries.pushstore.test.userpushstore.clientsecret.FakePushClientSecret
import io.element.android.libraries.workmanager.api.WorkManagerRequestBuilder
import io.element.android.libraries.workmanager.test.FakeWorkManagerScheduler
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.lambda.lambdaError
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

private const val A_PUSHER_INFO = "info"

class DefaultPushHandlerTest : RobolectricTest() {
    @Test
    fun `check handleInvalid behavior`() = runTest {
        val incrementPushCounterResult = lambdaRecorder<Unit> {}
        val onPushReceivedResult = lambdaRecorder<String, EventId?, RoomId?, SessionId?, Boolean, Boolean, String?, Unit> { _, _, _, _, _, _, _ -> }
        val pushHistoryService = FakePushHistoryService(
            onPushReceivedResult = onPushReceivedResult,
        )
        val defaultPushHandler = createDefaultPushHandler(
            incrementPushCounterResult = incrementPushCounterResult,
            pushHistoryService = pushHistoryService,
        )
        defaultPushHandler.handleInvalid(A_PUSHER_INFO, "data")
        incrementPushCounterResult.assertions()
            .isCalledOnce()
        onPushReceivedResult.assertions()
            .isCalledOnce()
            .with(value(A_PUSHER_INFO), value(null), value(null), value(null), value(false), value(false), value("Invalid or ignored push data:\ndata"))
    }

    @Test
    fun `when classical PushData is received, the work is scheduled`() = runTest {
        val incrementPushCounterResult = lambdaRecorder<Unit> {}
        val aPushData = PushData(
            eventId = AN_EVENT_ID,
            roomId = A_ROOM_ID,
            unread = 0,
            clientSecret = A_SECRET,
        )

        val enqueuePushRequestResult = lambdaRecorder<PushRequest, Result<Unit>> { Result.success(Unit) }
        val pushHistoryService = FakePushHistoryService(
            enqueuePushRequest = enqueuePushRequestResult,
        )
        val submitWorkLambda = lambdaRecorder<WorkManagerRequestBuilder, Unit> {}
        val workManagerScheduler = FakeWorkManagerScheduler(submitLambda = submitWorkLambda)

        val defaultPushHandler = createDefaultPushHandler(
            pushClientSecret = FakePushClientSecret(
                getUserIdFromSecretResult = { A_USER_ID }
            ),
            incrementPushCounterResult = incrementPushCounterResult,
            workManagerScheduler = workManagerScheduler,
            pushHistoryService = pushHistoryService,
        )
        defaultPushHandler.handle(aPushData, A_PUSHER_INFO)

        advanceTimeBy(300.milliseconds)

        submitWorkLambda.assertions()
            .isCalledOnce()

        incrementPushCounterResult.assertions()
            .isCalledOnce()
    }

    @Test
    fun `a push that comes again after its event was fetched is ignored`() = runTest {
        val onPushReceivedResult = lambdaRecorder<String, EventId?, RoomId?, SessionId?, Boolean, Boolean, String?, Unit> { _, _, _, _, _, _, _ -> }
        // The default work manager and the default store of requests fail the test when they are asked to fetch the event again
        val defaultPushHandler = createDefaultPushHandler(
            pushClientSecret = FakePushClientSecret(getUserIdFromSecretResult = { A_USER_ID }),
            incrementPushCounterResult = {},
            pushHistoryService = FakePushHistoryService(
                onPushReceivedResult = onPushReceivedResult,
                isFetched = { sessionId, eventId -> sessionId == A_USER_ID && eventId == AN_EVENT_ID },
            ),
        )
        val pushData = PushData(eventId = AN_EVENT_ID, roomId = A_ROOM_ID, unread = 1, clientSecret = A_SECRET)

        assertThat(defaultPushHandler.handle(pushData, A_PUSHER_INFO)).isFalse()

        onPushReceivedResult.assertions().isCalledOnce().with(
            value(A_PUSHER_INFO),
            value(AN_EVENT_ID),
            value(A_ROOM_ID),
            value(A_USER_ID),
            value(true),
            value(false),
            value("Success - The same push came before"),
        )
    }

    @Test
    fun `when PushData is received, but client secret is not known, nothing happen`() = runTest {
            val incrementPushCounterResult = lambdaRecorder<Unit> {}
            val aPushData = PushData(
                eventId = AN_EVENT_ID,
                roomId = A_ROOM_ID,
                unread = 0,
                clientSecret = A_SECRET,
            )
            val onPushReceivedResult = lambdaRecorder<String, EventId?, RoomId?, SessionId?, Boolean, Boolean, String?, Unit> { _, _, _, _, _, _, _ -> }
            val pushHistoryService = FakePushHistoryService(
                onPushReceivedResult = onPushReceivedResult,
            )
            val submitWorkLambda = lambdaRecorder<WorkManagerRequestBuilder, Unit> {}
            val workManagerScheduler = FakeWorkManagerScheduler(submitLambda = submitWorkLambda)
            val defaultPushHandler = createDefaultPushHandler(
                pushClientSecret = FakePushClientSecret(
                    getUserIdFromSecretResult = { null }
                ),
                incrementPushCounterResult = incrementPushCounterResult,
                pushHistoryService = pushHistoryService,
                workManagerScheduler = workManagerScheduler,
            )
            defaultPushHandler.handle(aPushData, A_PUSHER_INFO)

            // Give it enough time to increment the push counter
            runCurrent()

            submitWorkLambda.assertions()
                .isNeverCalled()
            incrementPushCounterResult.assertions()
                .isCalledOnce()
            onPushReceivedResult.assertions()
                .isCalledOnce()
        }

    @Test
    fun `when diagnostic PushData is received, the diagnostic push handler is informed`() = runTest {
        val aPushData = PushData(
            eventId = DefaultTestPush.TEST_EVENT_ID,
            roomId = A_ROOM_ID,
            unread = 0,
            clientSecret = A_SECRET,
        )
        val diagnosticPushHandler = DiagnosticPushHandler()
        val onPushReceivedResult = lambdaRecorder<String, EventId?, RoomId?, SessionId?, Boolean, Boolean, String?, Unit> { _, _, _, _, _, _, _ -> }
        val pushHistoryService = FakePushHistoryService(
            onPushReceivedResult = onPushReceivedResult,
        )
        val defaultPushHandler = createDefaultPushHandler(
            diagnosticPushHandler = diagnosticPushHandler,
            incrementPushCounterResult = { },
            pushHistoryService = pushHistoryService,
        )
        diagnosticPushHandler.state.test {
            defaultPushHandler.handle(aPushData, A_PUSHER_INFO)
            awaitItem()
        }
        onPushReceivedResult.assertions()
            .isCalledOnce()
    }

    @Test
    fun `a push gets its own work while another one runs`() = runTest {
        val submitWorkLambda = lambdaRecorder<WorkManagerRequestBuilder, Unit> {}
        val defaultPushHandler = createDefaultPushHandler(
            pushClientSecret = FakePushClientSecret(getUserIdFromSecretResult = { A_USER_ID }),
            incrementPushCounterResult = {},
            workManagerScheduler = FakeWorkManagerScheduler(submitLambda = submitWorkLambda, hasPendingWorkLambda = { _, _ -> true }),
            pushHistoryService = FakePushHistoryService(enqueuePushRequest = { Result.success(Unit) }),
        )
        defaultPushHandler.handle(PushData(eventId = AN_EVENT_ID, roomId = A_ROOM_ID, unread = 0, clientSecret = A_SECRET), A_PUSHER_INFO)
        submitWorkLambda.assertions().isCalledOnce()
    }

    // Telement: a push may have only the unread count (TL-NTF-016)
    @Test
    fun `when only counts are received, the notifications read elsewhere are cleared in the background`() = runTest {
        val submitWorkLambda = lambdaRecorder<WorkManagerRequestBuilder, Unit> {}
        val incrementPushCounterResult = lambdaRecorder<Unit> {}
        createDefaultPushHandler(
            pushClientSecret = FakePushClientSecret(getUserIdFromSecretResult = { A_USER_ID }),
            incrementPushCounterResult = incrementPushCounterResult,
            workManagerScheduler = FakeWorkManagerScheduler(submitLambda = submitWorkLambda),
            drawer = InMemoryNotificationDrawer(A_USER_ID).apply { showMessages(aShownMessage("Read")) },
        ).handleCounts(ReceivedPush.Counts(clientSecret = A_SECRET, unread = 0), A_PUSHER_INFO)
        submitWorkLambda.assertions().isCalledOnce()
        incrementPushCounterResult.assertions().isCalledOnce()
    }

    @Test
    fun `when only counts are received without a notification on the screen, nothing happens`() = runTest {
        createDefaultPushHandler(
            pushClientSecret = FakePushClientSecret(getUserIdFromSecretResult = { A_USER_ID }),
            incrementPushCounterResult = {},
        ).handleCounts(ReceivedPush.Counts(clientSecret = A_SECRET, unread = 0), A_PUSHER_INFO)
    }

    @Test
    fun `when pushes were dropped, missed messages are looked for in the background`() = runTest {
        val submitWorkLambda = lambdaRecorder<WorkManagerRequestBuilder, Unit> {}
        createDefaultPushHandler(
            pushClientSecret = FakePushClientSecret(getUserIdFromSecretResult = { A_USER_ID }),
            incrementPushCounterResult = {},
            workManagerScheduler = FakeWorkManagerScheduler(submitLambda = submitWorkLambda),
        ).handleCounts(ReceivedPush.Counts(clientSecret = A_SECRET, unread = null), A_PUSHER_INFO)
        submitWorkLambda.assertions().isCalledOnce()
    }

    @Test
    fun `when only counts are received, but client secret is not known, nothing happens`() = runTest {
        createDefaultPushHandler(
            pushClientSecret = FakePushClientSecret(getUserIdFromSecretResult = { null }),
            incrementPushCounterResult = {},
            drawer = InMemoryNotificationDrawer(A_USER_ID).apply { showMessages(aShownMessage("Read")) },
        ).handleCounts(ReceivedPush.Counts(clientSecret = A_SECRET, unread = 0), A_PUSHER_INFO)
    }

    private fun TestScope.createDefaultPushHandler(
        incrementPushCounterResult: () -> Unit = { lambdaError() },
        pushClientSecret: PushClientSecret = FakePushClientSecret(),
        buildMeta: BuildMeta = aBuildMeta(),
        diagnosticPushHandler: DiagnosticPushHandler = DiagnosticPushHandler(),
        pushHistoryService: PushHistoryService = FakePushHistoryService(),
        workManagerScheduler: FakeWorkManagerScheduler = FakeWorkManagerScheduler(),
        systemClock: FakeSystemClock = FakeSystemClock(),
        resultProcessor: FakeNotificationResultProcessor = FakeNotificationResultProcessor(
            emit = { Result.success(Unit) },
            start = {},
            stop = {},
        ),
        dispatchers: CoroutineDispatchers = testCoroutineDispatchers(),
        drawer: InMemoryNotificationDrawer = InMemoryNotificationDrawer(A_USER_ID),
    ): DefaultPushHandler {
        return DefaultPushHandler(
            incrementPushDataStore = object : IncrementPushDataStore {
                override suspend fun incrementPushCounter() {
                    incrementPushCounterResult()
                }
            },
            pushClientSecret = pushClientSecret,
            buildMeta = buildMeta,
            diagnosticPushHandler = diagnosticPushHandler,
            pushHistoryService = pushHistoryService,
            // We don't use a fake here so we can perform tests that are a bit more end to end
            systemClock = systemClock,
            workManagerScheduler = workManagerScheduler,
            resultProcessor = resultProcessor,
            syncPendingNotificationsRequestFactory = SyncPendingNotificationsRequestBuilder.Factory {
                FakeSyncPendingNotificationsRequestBuilder()
            },
            clearReadNotificationsScheduler = ClearReadNotificationsScheduler(
                readNotifications = ReadNotifications(
                    matrixClientProvider = FakeMatrixClientProvider(),
                    activeNotificationsProvider = drawer.activeNotificationsProvider,
                    shownMessages = createShownMessages(drawer.activeNotificationsProvider, drawer),
                ),
                networkMonitor = FakeNetworkMonitor(),
                workManagerScheduler = workManagerScheduler,
                systemClock = systemClock,
            ),
            dispatchers = dispatchers,
        )
    }
}
