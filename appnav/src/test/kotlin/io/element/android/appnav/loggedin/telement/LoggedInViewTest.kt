/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.appnav.loggedin.telement

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import dev.hloth.telement.libraries.uistrings.TelementStrings
import io.element.android.appnav.loggedin.LoggedInEvent
import io.element.android.appnav.loggedin.LoggedInView
import io.element.android.appnav.loggedin.aLoggedInState
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.matrix.api.exception.ClientException
import io.element.android.libraries.push.api.PusherRegistrationFailure
import io.element.android.libraries.pushproviders.api.telement.DistributorFailure
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.EnsureNeverCalled
import io.element.android.tests.testutils.EventsRecorder
import io.element.android.tests.testutils.clickOn
import io.element.android.tests.testutils.ensureCalledOnce
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test

class LoggedInViewTest : RobolectricTest() {
    @Test
    fun `a push app that can't be set up is named with the reason`() = runAndroidComposeUiTest {
        setLoggedInView(DistributorFailure("ntfy", DistributorFailure.Reason.NotInTime))
        onNodeWithText(activity!!.getString(TelementStrings.telement_push_service_not_in_time, "ntfy")).assertIsDisplayed()
    }

    @Test
    fun `the settings button opens the notification settings`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<LoggedInEvent>()
        ensureCalledOnce { callback ->
            setLoggedInView(
                failure = DistributorFailure("ntfy", DistributorFailure.Reason.NotInTime),
                eventSink = eventsRecorder,
                navigateToNotificationSettings = callback,
            )
            clickOn(CommonStrings.common_settings)
        }
        eventsRecorder.assertSingle(LoggedInEvent.CloseErrorDialog(false))
    }

    @Test
    fun `without a push app, the dialog says to install one`() = runAndroidComposeUiTest {
        setLoggedInView(PusherRegistrationFailure.NoDistributorsAvailable())
        onNodeWithText(activity!!.getString(TelementStrings.telement_push_service_none)).assertIsDisplayed()
    }

    @Test
    fun `a network error while registering again shows nothing`() = runAndroidComposeUiTest {
        setLoggedInView(
            PusherRegistrationFailure.RegistrationFailure(
                clientException = ClientException.Generic("error sending request for url", null),
                isRegisteringAgain = true,
            )
        )
        onNode(isDialog()).assertDoesNotExist()
    }
}

private fun AndroidComposeUiTest<ComponentActivity>.setLoggedInView(
    failure: Throwable,
    eventSink: (LoggedInEvent) -> Unit = EventsRecorder(expectEvents = false),
    navigateToNotificationSettings: () -> Unit = EnsureNeverCalled(),
) {
    setContent {
        LoggedInView(
            state = aLoggedInState(pusherRegistrationState = AsyncData.Failure(failure)).copy(eventSink = eventSink),
            navigateToNotificationSettings = navigateToNotificationSettings,
        )
    }
}
