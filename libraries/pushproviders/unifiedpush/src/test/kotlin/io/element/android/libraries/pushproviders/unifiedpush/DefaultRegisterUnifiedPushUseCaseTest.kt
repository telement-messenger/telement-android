/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush

import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.appconfig.PushConfig
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.A_SECRET
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.pushproviders.api.Distributor
import io.element.android.libraries.pushproviders.api.telement.DistributorFailure
import io.element.android.libraries.pushproviders.unifiedpush.registration.EndpointRegistrationHandler
import io.element.android.libraries.pushproviders.unifiedpush.registration.RegistrationResult
import io.element.android.libraries.pushproviders.unifiedpush.telement.EndpointRefused
import io.element.android.libraries.pushproviders.unifiedpush.telement.RegistrationRefused
import io.element.android.tests.testutils.fake.FakeAndroidKeyStore
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.unifiedpush.android.connector.FailedReason

class DefaultRegisterUnifiedPushUseCaseTest : RobolectricTest() {
    @Before
    fun setup() {
        FakeAndroidKeyStore.setup
    }

    @Test
    fun `test registration successful`() = runTest {
        val endpointRegistrationHandler = EndpointRegistrationHandler()
        val useCase = createDefaultRegisterUnifiedPushUseCase(
            endpointRegistrationHandler = endpointRegistrationHandler
        )
        val aDistributor = Distributor("aValue", "aName")
        launch {
            delay(100)
            endpointRegistrationHandler.registrationDone(RegistrationResult(A_SECRET, Result.success(Unit)))
        }
        val result = useCase.execute(aDistributor, A_SECRET, A_SESSION_ID)
        assertThat(result.isSuccess).isTrue()
    }

    @Test
    fun `test registration error`() = runTest {
        val endpointRegistrationHandler = EndpointRegistrationHandler()
        val useCase = createDefaultRegisterUnifiedPushUseCase(
            endpointRegistrationHandler = endpointRegistrationHandler
        )
        val aDistributor = Distributor("aValue", "aName")
        launch {
            delay(100)
            endpointRegistrationHandler.registrationDone(RegistrationResult(A_SECRET, Result.failure(AN_EXCEPTION)))
        }
        val result = useCase.execute(aDistributor, A_SECRET, A_SESSION_ID)
        assertThat(result.exceptionOrNull()).isEqualTo(AN_EXCEPTION)
    }

    // Telement: a failure names the push app and the reason (TL-NTF-016)
    @Test
    fun `test registration refused`() = runTest {
        val endpointRegistrationHandler = EndpointRegistrationHandler()
        val useCase = createDefaultRegisterUnifiedPushUseCase(
            endpointRegistrationHandler = endpointRegistrationHandler
        )
        val reasons = FailedReason.entries.map { reason ->
            launch {
                delay(100)
                endpointRegistrationHandler.registrationDone(RegistrationResult(A_SECRET, Result.failure(RegistrationRefused(reason))))
            }
            val failure = useCase.execute(Distributor("aValue", "aName"), A_SECRET, A_SESSION_ID).exceptionOrNull() as DistributorFailure
            assertThat(failure.distributorName).isEqualTo("aName")
            reason to failure.reason
        }
        assertThat(reasons).containsExactly(
            FailedReason.ACTION_REQUIRED to DistributorFailure.Reason.ActionRequired,
            FailedReason.NETWORK to DistributorFailure.Reason.NoNetwork,
            FailedReason.INTERNAL_ERROR to DistributorFailure.Reason.Failed,
            FailedReason.VAPID_REQUIRED to DistributorFailure.Reason.Failed,
        )
    }

    @Test
    fun `test registration with an endpoint that Telement's gateway doesn't take`() = runTest {
        val endpointRegistrationHandler = EndpointRegistrationHandler()
        val useCase = createDefaultRegisterUnifiedPushUseCase(endpointRegistrationHandler = endpointRegistrationHandler)
        launch {
            delay(100)
            endpointRegistrationHandler.registrationDone(RegistrationResult(A_SECRET, Result.failure(EndpointRefused())))
        }
        val failure = useCase.execute(Distributor("aValue", "aName"), A_SECRET, A_SESSION_ID).exceptionOrNull() as DistributorFailure
        assertThat(failure.distributorName).isEqualTo("aName")
        assertThat(failure.reason).isEqualTo(DistributorFailure.Reason.EndpointRefused)
    }

    @Test
    fun `test registration sends the gateway's public key to the push app`() = runTest {
        val vapidKeys = mutableListOf<String?>()
        val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().context) {
            override fun sendBroadcast(intent: Intent) {
                vapidKeys += intent.getStringExtra("vapid")
            }

            override fun sendBroadcast(intent: Intent, receiverPermission: String?, options: Bundle?) = sendBroadcast(intent)
        }
        DefaultRegisterUnifiedPushUseCase(context, EndpointRegistrationHandler()).execute(Distributor("aValue", "aName"), A_SECRET, A_SESSION_ID)
        assertThat(vapidKeys).containsExactly(PushConfig.VAPID_PUBLIC_KEY)
    }

    @Test
    fun `test registration that can't be sent`() = runTest {
        val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().context) {
            override fun sendBroadcast(intent: Intent): Unit = throw AN_EXCEPTION
            override fun sendBroadcast(intent: Intent, receiverPermission: String?, options: Bundle?): Unit = throw AN_EXCEPTION
        }
        val useCase = DefaultRegisterUnifiedPushUseCase(context, EndpointRegistrationHandler())
        val result = useCase.execute(Distributor("aValue", "aName"), A_SECRET, A_SESSION_ID)
        assertThat(result.exceptionOrNull()).isEqualTo(AN_EXCEPTION)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `test registration cancelled`() = runTest {
        val useCase = createDefaultRegisterUnifiedPushUseCase(
            endpointRegistrationHandler = EndpointRegistrationHandler()
        )
        var isDone = false
        val job = launch {
            useCase.execute(Distributor("aValue", "aName"), A_SECRET, A_SESSION_ID)
            isDone = true
        }
        runCurrent()
        job.cancelAndJoin()
        assertThat(isDone).isFalse()
    }

    @Test
    fun `test registration timeout`() = runTest {
        val endpointRegistrationHandler = EndpointRegistrationHandler()
        val useCase = createDefaultRegisterUnifiedPushUseCase(
            endpointRegistrationHandler = endpointRegistrationHandler
        )
        val aDistributor = Distributor("aValue", "aName")
        val failure = useCase.execute(aDistributor, A_SECRET, A_SESSION_ID).exceptionOrNull() as DistributorFailure
        assertThat(failure.distributorName).isEqualTo("aName")
        assertThat(failure.reason).isEqualTo(DistributorFailure.Reason.NotInTime)
    }

    private fun TestScope.createDefaultRegisterUnifiedPushUseCase(
        endpointRegistrationHandler: EndpointRegistrationHandler
    ): DefaultRegisterUnifiedPushUseCase {
        val context = InstrumentationRegistry.getInstrumentation().context
        return DefaultRegisterUnifiedPushUseCase(
            context = context,
            endpointRegistrationHandler = endpointRegistrationHandler,
        )
    }
}
