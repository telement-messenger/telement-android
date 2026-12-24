/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.wire.LocalNotificationSettings
import io.element.android.features.call.api.CallData
import io.element.android.features.call.test.FakeElementCallEntryPoint
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.exception.NotificationResolverException
import io.element.android.libraries.matrix.api.timeline.item.event.EventType
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_DEVICE_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.push.impl.db.PushRequest
import io.element.android.libraries.push.impl.history.FakePushHistoryService
import io.element.android.libraries.push.impl.notifications.channels.FakeNotificationChannels
import io.element.android.libraries.push.impl.notifications.fixtures.aFallbackNotifiableEvent
import io.element.android.libraries.push.impl.notifications.fixtures.aNotifiableCallEvent
import io.element.android.libraries.push.impl.notifications.fixtures.aNotifiableMessageEvent
import io.element.android.libraries.push.impl.notifications.fixtures.aPushRequest
import io.element.android.libraries.push.impl.notifications.model.NotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.ResolvedPushEvent
import io.element.android.libraries.push.impl.push.FakeMutableBatteryOptimizationStore
import io.element.android.libraries.push.impl.push.FakeOnNotifiableEventReceived
import io.element.android.libraries.push.impl.push.FakeOnRedactedEventReceived
import io.element.android.libraries.push.impl.telement.DeviceSilence
import io.element.android.libraries.pushstore.api.telement.NotificationSwitch
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStore
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStoreFactory
import io.element.android.services.toolbox.test.systemclock.A_FAKE_TIMESTAMP
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.lambda.any
import io.element.android.tests.testutils.lambda.lambdaError
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val SILENCED = """{"is_silenced": true}"""
private const val NOT_SILENCED = """{"is_silenced": false}"""
private val DEVICE_SETTINGS_TYPE = LocalNotificationSettings.accountDataType(A_DEVICE_ID.value)

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultNotificationResultProcessorTest {
    @Test
    fun `when not able to resolve the event, the banner to disable battery optimization will be displayed`() {
        `test notification resolver failure`(
            notificationResolveResult = { requests: List<PushRequest> ->
                Result.success(
                    requests.associateWith { Result.failure(NotificationResolverException.UnknownError("Unable to resolve event")) }
                )
            },
            shouldSetOptimizationBatteryBanner = true,
        )
    }

    private fun `test notification resolver failure`(
        notificationResolveResult: (List<PushRequest>) -> Result<Map<PushRequest, Result<ResolvedPushEvent>>>,
        shouldSetOptimizationBatteryBanner: Boolean,
    ) {
        runTest {
            val notifiableEventResult =
                lambdaRecorder<SessionId, List<PushRequest>, Result<Map<PushRequest, Result<ResolvedPushEvent>>>> { _, requests ->
                    notificationResolveResult(requests)
                }
            val onPushReceivedResult = lambdaRecorder<String, EventId?, RoomId?, SessionId?, Boolean, Boolean, String?, Unit> { _, _, _, _, _, _, _ -> }
            val pushHistoryService = FakePushHistoryService(
                onPushReceivedResult = onPushReceivedResult,
            )
            val showBatteryOptimizationBannerResult = lambdaRecorder<Unit> {}
            val processor = createDefaultNotificationResultProcessor(
                mutableBatteryOptimizationStore = FakeMutableBatteryOptimizationStore(
                    showBatteryOptimizationBannerResult = showBatteryOptimizationBannerResult,
                ),
                pushHistoryService = pushHistoryService,
            )

            runningProcessor(processor) {
                emit(mapOf(aPushRequest() to Result.failure(IllegalStateException("boom"))))
            }

            notifiableEventResult.assertions()
                .isNeverCalled()
            onPushReceivedResult.assertions()
                .isCalledOnce()
                .with(any(), value(AN_EVENT_ID), value(A_ROOM_ID), value(A_USER_ID), value(false), value(true), any())
            showBatteryOptimizationBannerResult.assertions().let {
                if (shouldSetOptimizationBatteryBanner) {
                    it.isCalledOnce()
                } else {
                    it.isNeverCalled()
                }
            }
        }
    }

    @Test
    fun `when ringing call PushData is received, the incoming call will be handled`() = runTest {
        val handleIncomingCallLambda = lambdaRecorder<
            CallData,
            EventId,
            UserId,
            String?,
            String?,
            String?,
            String,
            String?,
            Unit,
            > { _, _, _, _, _, _, _, _ -> }
        val elementCallEntryPoint = FakeElementCallEntryPoint(handleIncomingCallResult = handleIncomingCallLambda)
        val onNotifiableEventsReceived = lambdaRecorder<List<NotifiableEvent>, Unit> {}
        val onPushReceivedResult = lambdaRecorder<String, EventId?, RoomId?, SessionId?, Boolean, Boolean, String?, Unit> { _, _, _, _, _, _, _ -> }
        val pushHistoryService = FakePushHistoryService(
            onPushReceivedResult = onPushReceivedResult,
        )
        val processor = createDefaultNotificationResultProcessor(
            elementCallEntryPoint = elementCallEntryPoint,
            onNotifiableEventsReceived = onNotifiableEventsReceived,
            pushHistoryService = pushHistoryService,
        )
        runningProcessor(processor) {
            emit(mapOf(aPushRequest() to Result.success(ResolvedPushEvent.Event(aNotifiableCallEvent()))))
        }

        advanceTimeBy(300.milliseconds)

        handleIncomingCallLambda.assertions().isCalledOnce()
        onNotifiableEventsReceived.assertions().isNeverCalled()
        onPushReceivedResult.assertions().isCalledOnce()
    }

    @Test
    fun `when notify call PushData is received, the incoming call will be treated as a normal notification`() = runTest {
        val onNotifiableEventsReceived = lambdaRecorder<List<NotifiableEvent>, Unit> {}
        val handleIncomingCallLambda = lambdaRecorder<
            CallData,
            EventId,
            UserId,
            String?,
            String?,
            String?,
            String,
            String?,
            Unit,
            > { _, _, _, _, _, _, _, _ -> }
        val elementCallEntryPoint = FakeElementCallEntryPoint(handleIncomingCallResult = handleIncomingCallLambda)
        val onPushReceivedResult = lambdaRecorder<String, EventId?, RoomId?, SessionId?, Boolean, Boolean, String?, Unit> { _, _, _, _, _, _, _ -> }
        val pushHistoryService = FakePushHistoryService(
            onPushReceivedResult = onPushReceivedResult,
        )
        val processor = createDefaultNotificationResultProcessor(
            elementCallEntryPoint = elementCallEntryPoint,
            onNotifiableEventsReceived = onNotifiableEventsReceived,
            pushHistoryService = pushHistoryService,
        )

        runningProcessor(processor) {
            processor.emit(mapOf(aPushRequest() to Result.success(ResolvedPushEvent.Event(aNotifiableMessageEvent(type = EventType.RTC_NOTIFICATION)))))
        }

        advanceTimeBy(300.milliseconds)

        handleIncomingCallLambda.assertions().isNeverCalled()
        onNotifiableEventsReceived.assertions().isCalledOnce()
        onPushReceivedResult.assertions().isCalledOnce()
    }

    @Test
    fun `when notify call PushData is received, the incoming call will be treated as a normal notification even if notification are disabled`() = runTest {
        val onNotifiableEventsReceived = lambdaRecorder<List<NotifiableEvent>, Unit> {}
        val handleIncomingCallLambda = lambdaRecorder<
            CallData,
            EventId,
            UserId,
            String?,
            String?,
            String?,
            String,
            String?,
            Unit,
            > { _, _, _, _, _, _, _, _ -> }
        val elementCallEntryPoint = FakeElementCallEntryPoint(handleIncomingCallResult = handleIncomingCallLambda)
        val onPushReceivedResult = lambdaRecorder<String, EventId?, RoomId?, SessionId?, Boolean, Boolean, String?, Unit> { _, _, _, _, _, _, _ -> }
        val pushHistoryService = FakePushHistoryService(
            onPushReceivedResult = onPushReceivedResult,
        )
        val processor = createDefaultNotificationResultProcessor(
            elementCallEntryPoint = elementCallEntryPoint,
            onNotifiableEventsReceived = onNotifiableEventsReceived,
            pushHistoryService = pushHistoryService,
        )

        runningProcessor(processor) {
            processor.emit(mapOf(aPushRequest() to Result.success(ResolvedPushEvent.Event(aNotifiableCallEvent()))))
        }

        advanceTimeBy(300.milliseconds)

        handleIncomingCallLambda.assertions().isCalledOnce()
        onNotifiableEventsReceived.assertions().isNeverCalled()
        onPushReceivedResult.assertions().isCalledOnce()
    }

    @Test
    fun `when a redaction is received, the onRedactedEventReceived is informed`() = runTest {
        val aRedaction = ResolvedPushEvent.Redaction(
            sessionId = A_SESSION_ID,
            roomId = A_ROOM_ID,
            redactedEventId = AN_EVENT_ID_2,
            reason = null
        )
        val onRedactedEventReceived = lambdaRecorder<List<ResolvedPushEvent.Redaction>, Unit> { }
        val onPushReceivedResult = lambdaRecorder<String, EventId?, RoomId?, SessionId?, Boolean, Boolean, String?, Unit> { _, _, _, _, _, _, _ -> }
        val pushHistoryService = FakePushHistoryService(
            onPushReceivedResult = onPushReceivedResult,
        )
        val processor = createDefaultNotificationResultProcessor(
            onRedactedEventReceived = onRedactedEventReceived,
            pushHistoryService = pushHistoryService,
        )

        runningProcessor(processor) {
            emit(mapOf(aPushRequest() to Result.success(aRedaction)))
        }

        advanceTimeBy(300.milliseconds)

        onRedactedEventReceived.assertions().isCalledOnce()
            .with(value(listOf(aRedaction)))
        onPushReceivedResult.assertions()
            .isCalledOnce()
    }

    @Test
    fun `when receiving a fallback event, we notify the push history service about it not being resolved`() = runTest {
        val aNotifiableFallbackEvent = aFallbackNotifiableEvent()
        val onNotifiableEventsReceived = lambdaRecorder<List<NotifiableEvent>, Unit> {}
        var receivedFallbackEvent = false
        val onPushReceivedResult =
            lambdaRecorder<String, EventId?, RoomId?, SessionId?, Boolean, Boolean, String?, Unit> { _, _, _, _, isResolved, _, comment ->
                receivedFallbackEvent = !isResolved && comment == "Unable to resolve event: ${aNotifiableFallbackEvent.cause}"
            }
        val pushHistoryService = FakePushHistoryService(
            onPushReceivedResult = onPushReceivedResult,
        )

        val processor = createDefaultNotificationResultProcessor(
            onNotifiableEventsReceived = onNotifiableEventsReceived,
            pushHistoryService = pushHistoryService,
        )

        runningProcessor(processor) {
            emit(mapOf(aPushRequest() to Result.success(ResolvedPushEvent.Event(aNotifiableFallbackEvent))))
        }

        advanceTimeBy(300.milliseconds)

        onNotifiableEventsReceived.assertions().isCalledOnce()

        assertThat(receivedFallbackEvent).isTrue()
    }

    @Test
    fun `when an event cannot be resolved, the generated fallback event is silent`() = runTest {
        val onNotifiableEventsReceived = lambdaRecorder<List<NotifiableEvent>, Unit> {}
        val onPushReceivedResult = lambdaRecorder<String, EventId?, RoomId?, SessionId?, Boolean, Boolean, String?, Unit> { _, _, _, _, _, _, _ -> }
        val processor = createDefaultNotificationResultProcessor(
            mutableBatteryOptimizationStore = FakeMutableBatteryOptimizationStore(
                showBatteryOptimizationBannerResult = lambdaRecorder<Unit> {},
            ),
            pushHistoryService = FakePushHistoryService(
                onPushReceivedResult = onPushReceivedResult,
            ),
            onNotifiableEventsReceived = onNotifiableEventsReceived,
        )

        runningProcessor(processor) {
            emit(mapOf(aPushRequest() to Result.failure(NotificationResolverException.UnknownError("Unable to resolve event"))))
        }

        advanceTimeBy(300.milliseconds)

        onNotifiableEventsReceived.assertions()
            .isCalledOnce()
            .with(
                value(
                    listOf(
                        aFallbackNotifiableEvent(
                            description = "",
                            canBeReplaced = true,
                            noisy = false,
                            cause = "Unable to resolve event",
                        )
                    )
                )
            )
    }

    @Test
    fun `emit starts the processing if needed and only returns once the results have been processed`() = runTest {
        val onNotifiableEventsReceived = lambdaRecorder<List<NotifiableEvent>, Unit> {}
        val processor = createDefaultNotificationResultProcessor(
            pushHistoryService = FakePushHistoryService(onPushReceivedResult = { _, _, _, _, _, _, _ -> }),
            onNotifiableEventsReceived = onNotifiableEventsReceived,
        )

        // No call to start(): the worker may run in a process where no push has been received yet
        processor.emit(mapOf(aPushRequest() to Result.success(ResolvedPushEvent.Event(aNotifiableMessageEvent()))))

        // No runCurrent(): the results must already have been processed when emit returns
        onNotifiableEventsReceived.assertions().isCalledOnce()

        processor.stop()
    }

    @Test
    fun `a failing batch does not prevent later batches from being processed`() = runTest {
        var pushHistoryCalls = 0
        val pushHistoryService = FakePushHistoryService(
            onPushReceivedResult = { _, _, _, _, _, _, _ ->
                pushHistoryCalls++
                if (pushHistoryCalls == 1) error("boom")
            },
        )
        val onNotifiableEventsReceived = lambdaRecorder<List<NotifiableEvent>, Unit> {}
        val processor = createDefaultNotificationResultProcessor(
            pushHistoryService = pushHistoryService,
            onNotifiableEventsReceived = onNotifiableEventsReceived,
        )

        runningProcessor(processor) {
            // Processing the first batch throws, but emit must still return and the collector must survive
            emit(mapOf(aPushRequest() to Result.success(ResolvedPushEvent.Event(aNotifiableMessageEvent()))))
            emit(mapOf(aPushRequest() to Result.success(ResolvedPushEvent.Event(aNotifiableMessageEvent()))))
        }

        // Only the second batch made it to the notification drawer
        onNotifiableEventsReceived.assertions().isCalledOnce()
    }

    // Telement: a device silenced here or by another session notifies of nothing but incoming calls, which don't ring (TL-NTF-001)
    @Test
    fun `on a silenced device, messages and fallbacks are skipped`() = runTest {
        for (isSilencedHere in listOf(true, false)) {
            val onNotifiableEventsReceived = lambdaRecorder<List<NotifiableEvent>, Unit> {}
            val processor = createDefaultNotificationResultProcessor(
                pushHistoryService = FakePushHistoryService(onPushReceivedResult = { _, _, _, _, _, _, _ -> }),
                onNotifiableEventsReceived = onNotifiableEventsReceived,
                userPushStore = aUserPushStore(areNotificationsEnabled = !isSilencedHere),
                deviceSettings = """{"is_silenced": true}""".takeIf { !isSilencedHere },
            )
            runningProcessor(processor) {
                emit(mapOf(aPushRequest() to Result.success(ResolvedPushEvent.Event(aNotifiableMessageEvent()))))
                emit(mapOf(aPushRequest() to Result.success(ResolvedPushEvent.Event(aFallbackNotifiableEvent()))))
            }
            onNotifiableEventsReceived.assertions().isNeverCalled()
        }
    }

    @Test
    fun `on a silenced device, an incoming call shows without ringing`() = runTest {
        assertThat(ringOfIncomingCall(areNotificationsEnabled = true, deviceSettings = """{"is_silenced": true}"""))
            .isEqualTo("silencedCallChannel" to false)
        assertThat(ringOfIncomingCall(areNotificationsEnabled = false, deviceSettings = null))
            .isEqualTo("silencedCallChannel" to false)
    }

    @Test
    fun `on a silenced device, a message shows without a sound when it stands for a call that rings now`() = runTest {
        val shown = mutableListOf<NotifiableEvent>()
        val processor = createDefaultNotificationResultProcessor(
            pushHistoryService = FakePushHistoryService(onPushReceivedResult = { _, _, _, _, _, _, _ -> }),
            onNotifiableEventsReceived = { shown.addAll(it) },
            deviceSettings = """{"is_silenced": true}""",
        )
        val call = aNotifiableMessageEvent(type = EventType.RTC_NOTIFICATION, noisy = true)
        runningProcessor(processor) {
            emit(mapOf(aPushRequest() to Result.success(ResolvedPushEvent.Event(call))))
            emit(mapOf(aPushRequest() to Result.success(ResolvedPushEvent.Event(call.copy(isLiveRing = true)))))
        }
        assertThat(shown).containsExactly(call.copy(isLiveRing = true, noisy = false))
    }

    @Test
    fun `on a device that isn't silenced, an incoming call rings`() = runTest {
        for (deviceSettings in listOf(null, """{"is_silenced": false}""", """{"is_silenced": "true"}""", "not JSON")) {
            assertThat(ringOfIncomingCall(areNotificationsEnabled = true, deviceSettings = deviceSettings)).isEqualTo("callChannel ring=true" to true)
        }
        // Turned off here once, and on again by another session
        assertThat(ringOfIncomingCall(areNotificationsEnabled = false, deviceSettings = """{"is_silenced": false}"""))
            .isEqualTo("callChannel ring=true" to true)
    }

    @Test
    fun `on a silenced device, a deleted message still leaves its notification`() = runTest {
        val onRedactedEventReceived = lambdaRecorder<List<ResolvedPushEvent.Redaction>, Unit> { }
        val processor = createDefaultNotificationResultProcessor(
            pushHistoryService = FakePushHistoryService(onPushReceivedResult = { _, _, _, _, _, _, _ -> }),
            onRedactedEventReceived = onRedactedEventReceived,
            userPushStore = aUserPushStore(areNotificationsEnabled = false),
        )
        runningProcessor(processor) {
            emit(mapOf(aPushRequest() to Result.success(ResolvedPushEvent.Redaction(A_SESSION_ID, A_ROOM_ID, AN_EVENT_ID_2, reason = null))))
        }
        onRedactedEventReceived.assertions().isCalledOnce()
    }

    @Test
    fun `when it can't be read whether the device is silenced, messages notify`() = runTest {
        val matrixClientProviders = listOf(
            FakeMatrixClientProvider(getClient = { Result.failure(IllegalStateException("No client")) }),
            FakeMatrixClientProvider(getClient = { Result.success(FakeMatrixClient(getAccountDataLambda = { Result.failure(IllegalStateException()) })) }),
        )
        for (matrixClientProvider in matrixClientProviders) {
            val onNotifiableEventsReceived = lambdaRecorder<List<NotifiableEvent>, Unit> {}
            val processor = createDefaultNotificationResultProcessor(
                pushHistoryService = FakePushHistoryService(onPushReceivedResult = { _, _, _, _, _, _, _ -> }),
                onNotifiableEventsReceived = onNotifiableEventsReceived,
                matrixClientProvider = matrixClientProvider,
            )
            runningProcessor(processor) {
                emit(mapOf(aPushRequest() to Result.success(ResolvedPushEvent.Event(aNotifiableMessageEvent()))))
            }
            onNotifiableEventsReceived.assertions().isCalledOnce()
        }
    }

    @Test
    fun `a silence that ended elsewhere while the app was closed doesn't swallow a message`() = runTest {
        val matrixClientProvider = aMatrixClientProvider(SILENCED) { Result.success(NOT_SILENCED) }

        assertThat(notifiesOfMessage(matrixClientProvider = matrixClientProvider)).isTrue()
    }

    @Test
    fun `a device stays silenced when the homeserver says so or nothing else`() = runTest {
        val answers = listOf<suspend () -> Result<String?>>(
            { Result.success(SILENCED) },
            { Result.success(null) },
            { Result.failure(IllegalStateException("Offline")) },
            { awaitCancellation() },
        )
        for (answer in answers) {
            assertThat(notifiesOfMessage(matrixClientProvider = aMatrixClientProvider(SILENCED, answer))).isFalse()
        }
    }

    @Test
    fun `a device that isn't silenced doesn't ask the homeserver`() = runTest {
        val matrixClientProvider = aMatrixClientProvider(NOT_SILENCED) { lambdaError() }

        assertThat(notifiesOfMessage(matrixClientProvider = matrixClientProvider)).isTrue()
    }

    @Test
    fun `after the user turned notifications on here, an older silence doesn't count`() = runTest {
        val userPushStore = FakeUserPushStore().apply {
            updateNotificationSwitch { NotificationSwitch(isOnHere = false).tapped(isOn = true, A_FAKE_TIMESTAMP) }
        }

        assertThat(notifiesOfMessage(userPushStore, aMatrixClientProvider(SILENCED))).isTrue()
    }

    @Test
    fun `after the homeserver got that, a newer silence counts`() = runTest {
        val on = NotificationSwitch(isOnHere = true, lastTap = NotificationSwitch.Tap(A_FAKE_TIMESTAMP, isTold = true))
        val answers = mapOf<Result<String?>, Boolean>(
            Result.success(SILENCED) to false,
            Result.success(NOT_SILENCED) to true,
            Result.failure<String?>(IllegalStateException("Offline")) to true,
        )
        for ((answer, notifies) in answers) {
            // The app was closed before the sync brought the tap
            val userPushStore = FakeUserPushStore().apply { updateNotificationSwitch { on } }
            assertThat(notifiesOfMessage(userPushStore, aMatrixClientProvider(SILENCED) { answer })).isEqualTo(notifies)
        }
    }

    @Test
    fun `a message ends a tap that has come back with the sync, so that the next silence counts`() = runTest {
        val userPushStore = FakeUserPushStore().apply {
            updateNotificationSwitch { NotificationSwitch(isOnHere = true, lastTap = NotificationSwitch.Tap(A_FAKE_TIMESTAMP, isTold = true)) }
        }

        assertThat(notifiesOfMessage(userPushStore, aMatrixClientProvider(NOT_SILENCED) { lambdaError() })).isTrue()
        assertThat(notifiesOfMessage(userPushStore, aMatrixClientProvider(SILENCED))).isFalse()
    }

    private suspend fun TestScope.notifiesOfMessage(
        userPushStore: FakeUserPushStore = FakeUserPushStore(),
        matrixClientProvider: FakeMatrixClientProvider,
    ): Boolean {
        val shown = mutableListOf<NotifiableEvent>()
        val processor = createDefaultNotificationResultProcessor(
            pushHistoryService = FakePushHistoryService(onPushReceivedResult = { _, _, _, _, _, _, _ -> }),
            onNotifiableEventsReceived = { shown += it },
            userPushStore = userPushStore,
            matrixClientProvider = matrixClientProvider,
        )
        runningProcessor(processor) {
            emit(mapOf(aPushRequest() to Result.success(ResolvedPushEvent.Event(aNotifiableMessageEvent()))))
            // Longer than it waits for the homeserver
            advanceTimeBy(5.seconds)
        }
        return shown.isNotEmpty()
    }

    /** The notification channel of an incoming call and whether it rings. */
    private suspend fun TestScope.ringOfIncomingCall(areNotificationsEnabled: Boolean, deviceSettings: String?): Pair<String, Boolean> {
        var channelId: String? = null
        val elementCallEntryPoint = FakeElementCallEntryPoint(
            handleIncomingCallResult = { _, _, _, _, _, _, notificationChannelId, _ -> channelId = notificationChannelId }
        )
        val processor = createDefaultNotificationResultProcessor(
            pushHistoryService = FakePushHistoryService(onPushReceivedResult = { _, _, _, _, _, _, _ -> }),
            elementCallEntryPoint = elementCallEntryPoint,
            notificationChannels = FakeNotificationChannels(
                channelForIncomingCall = { ring -> "callChannel ring=$ring" },
                channelForSilencedCall = { "silencedCallChannel" },
            ),
            userPushStore = aUserPushStore(areNotificationsEnabled),
            deviceSettings = deviceSettings,
        )
        runningProcessor(processor) {
            emit(mapOf(aPushRequest() to Result.success(ResolvedPushEvent.Event(aNotifiableCallEvent()))))
        }
        return checkNotNull(channelId) to elementCallEntryPoint.incomingCallRings.single()
    }

    private suspend fun aUserPushStore(areNotificationsEnabled: Boolean) = FakeUserPushStore().apply {
        updateNotificationSwitch { it.copy(isOnHere = areNotificationsEnabled) }
    }

    /** With the settings as they were synced, and as the homeserver has them now. */
    private fun aMatrixClientProvider(
        deviceSettings: String?,
        fetchDeviceSettings: suspend () -> Result<String?> = { Result.success(deviceSettings) },
    ) = FakeMatrixClientProvider(
        getClient = {
            Result.success(
                FakeMatrixClient(
                    getAccountDataLambda = { eventType ->
                        assertThat(eventType).isEqualTo(DEVICE_SETTINGS_TYPE)
                        Result.success(deviceSettings)
                    },
                    fetchAccountDataLambda = { eventType ->
                        assertThat(eventType).isEqualTo(DEVICE_SETTINGS_TYPE)
                        fetchDeviceSettings()
                    },
                )
            )
        }
    )

    private suspend fun TestScope.runningProcessor(processor: NotificationResultProcessor, block: suspend NotificationResultProcessor.() -> Unit) {
        processor.start()

        runCurrent()

        block(processor)

        runCurrent()

        processor.stop()
    }

    private fun TestScope.createDefaultNotificationResultProcessor(
        systemClock: FakeSystemClock = FakeSystemClock(),
        pushHistoryService: FakePushHistoryService = FakePushHistoryService(),
        mutableBatteryOptimizationStore: FakeMutableBatteryOptimizationStore = FakeMutableBatteryOptimizationStore(),
        fallbackNotificationFactory: FallbackNotificationFactory = FallbackNotificationFactory(systemClock),
        userPushStore: FakeUserPushStore = FakeUserPushStore(),
        deviceSettings: String? = null,
        matrixClientProvider: FakeMatrixClientProvider = aMatrixClientProvider(deviceSettings),
        onRedactedEventReceived: (List<ResolvedPushEvent.Redaction>) -> Unit = {},
        onNotifiableEventsReceived: (List<NotifiableEvent>) -> Unit = {},
        elementCallEntryPoint: FakeElementCallEntryPoint = FakeElementCallEntryPoint(),
        notificationChannels: FakeNotificationChannels = FakeNotificationChannels(),
        coroutineScope: CoroutineScope = backgroundScope,
    ) = DefaultNotificationResultProcessor(
        pushHistoryService = pushHistoryService,
        batteryOptimizationStore = mutableBatteryOptimizationStore,
        fallbackNotificationFactory = fallbackNotificationFactory,
        deviceSilence = DeviceSilence(
            userPushStoreFactory = FakeUserPushStoreFactory { userPushStore },
            matrixClientProvider = matrixClientProvider,
        ),
        onRedactedEventReceived = FakeOnRedactedEventReceived(onRedactedEventReceived),
        onNotifiableEventReceived = FakeOnNotifiableEventReceived(onNotifiableEventsReceived),
        elementCallEntryPoint = elementCallEntryPoint,
        notificationChannels = notificationChannels,
        coroutineScope = coroutineScope,
    )
}
