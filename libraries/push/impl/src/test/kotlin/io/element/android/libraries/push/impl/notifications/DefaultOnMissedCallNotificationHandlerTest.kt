/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications

import io.element.android.libraries.matrix.api.timeline.item.event.EventType
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_USER_NAME
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.matrix.test.notification.FakeNotificationService
import io.element.android.libraries.matrix.test.notification.aNotificationData
import io.element.android.libraries.push.impl.notifications.fake.FakeNotificationDataFactory
import io.element.android.libraries.push.impl.notifications.fixtures.aNotifiableMessageEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableMessageEvent
import io.element.android.libraries.push.impl.telement.DeviceSilence
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStoreFactory
import io.element.android.tests.testutils.lambda.any
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

// Telement: needs Android's classes, for the messages the drawer manager takes out of notifications (TL-NTF-001)
class DefaultOnMissedCallNotificationHandlerTest : RobolectricTest() {
    @Test
    fun `addMissedCallNotification - should add missed call notification`() = runTest {
        val missedCall = aNotifiableMessageEvent(type = EventType.RTC_NOTIFICATION, noisy = true)
        testMissedCall(missedCall, isSilenced = false, expectedEvent = missedCall)
    }

    @Test
    fun `addMissedCallNotification - should add it without a sound on a silenced device`() = runTest {
        val missedCall = aNotifiableMessageEvent(type = EventType.RTC_NOTIFICATION, noisy = true)
        testMissedCall(missedCall, isSilenced = true, expectedEvent = missedCall.copy(noisy = false))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun TestScope.testMissedCall(missedCall: NotifiableMessageEvent, isSilenced: Boolean, expectedEvent: NotifiableMessageEvent) {
        val dataFactory = FakeNotificationDataFactory(
            messageEventToNotificationsResult = lambdaRecorder { _, _, _ -> emptyList() }
        )
        // Create a fake matrix client provider that returns a fake matrix client with a fake notification service that returns a valid notification data
        val matrixClientProvider = FakeMatrixClientProvider(getClient = {
            val notificationService = FakeNotificationService().apply {
                givenGetNotificationsResult(
                    Result.success(mapOf(AN_EVENT_ID to Result.success(aNotificationData(senderDisplayName = A_USER_NAME, senderIsNameAmbiguous = false))))
                )
            }
            Result.success(FakeMatrixClient(notificationService = notificationService))
        })
        val defaultOnMissedCallNotificationHandler = DefaultOnMissedCallNotificationHandler(
            matrixClientProvider = matrixClientProvider,
            defaultNotificationDrawerManager = createDefaultNotificationDrawerManager(
                notificationRenderer = createNotificationRenderer(
                    notificationDataFactory = dataFactory,
                ),
            ),
            callNotificationEventResolver = FakeCallNotificationEventResolver(resolveEventLambda = { _, _, _ -> Result.success(missedCall) }),
            deviceSilence = aDeviceSilence(isSilenced),
        )

        defaultOnMissedCallNotificationHandler.addMissedCallNotification(
            sessionId = A_SESSION_ID,
            roomId = A_ROOM_ID,
            eventId = AN_EVENT_ID,
        )

        runCurrent()

        dataFactory.messageEventToNotificationsResult.assertions().isCalledOnce().with(value(listOf(expectedEvent)), any(), any())
    }

    private fun aDeviceSilence(isSilenced: Boolean) = DeviceSilence(
        userPushStoreFactory = FakeUserPushStoreFactory(),
        matrixClientProvider = FakeMatrixClientProvider(
            getClient = {
                val settings = Result.success("""{"is_silenced": $isSilenced}""")
                Result.success(FakeMatrixClient(getAccountDataLambda = { settings }, fetchAccountDataLambda = { settings }))
            }
        ),
    )
}
