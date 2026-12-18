/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.impl.core.SdkBackgroundTaskError
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustSession
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.libraries.sessionstorage.test.InMemorySessionStore
import io.element.android.libraries.sessionstorage.test.aSessionData
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import timber.log.Timber
import uniffi.matrix_sdk_common.BackgroundTaskFailureReason

class RustClientSessionDelegateTest {
    @Test
    fun `saveSessionInKeychain should update the store`() = runTest {
        val sessionStore = InMemorySessionStore(
            initialList = listOf(
                aSessionData(
                    accessToken = "anAccessToken",
                    refreshToken = "aRefreshToken",
                )
            )
        )
        val sut = aRustClientSessionDelegate(sessionStore)
        sut.saveSessionInKeychain(
            aRustSession(
                accessToken = "at",
                refreshToken = "rt",
            )
        )
        val result = sessionStore.getLatestSession()
        assertThat(result!!.accessToken).isEqualTo("at")
        assertThat(result.refreshToken).isEqualTo("rt")
    }

    // Telement: the error is only logged on the device, with no error reporting (TL-FND-016)
    @Test
    fun `onBackgroundTaskErrorReport logs the error if recoverable`() = runTest {
        val loggedErrors = mutableListOf<Throwable>()
        val tree = object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                if (t != null) loggedErrors.add(t)
            }
        }
        Timber.plant(tree)
        try {
            val sut = aRustClientSessionDelegate()
            sut.onBackgroundTaskErrorReport("Crasher", BackgroundTaskFailureReason.EarlyTermination)
            sut.onBackgroundTaskErrorReport("Crasher", BackgroundTaskFailureReason.Error("BOOM"))
        } finally {
            Timber.uproot(tree)
        }

        assertThat(loggedErrors).hasSize(2)
        assertThat(loggedErrors[0].message).isEqualTo("SDK background task 'Crasher' failure: \nEarly termination")
        assertThat(loggedErrors[1].message).isEqualTo("SDK background task 'Crasher' failure: \nError: BOOM")
    }

    @Test(expected = SdkBackgroundTaskError::class)
    fun `onBackgroundTaskErrorReport throws the error if it's a panic`() = runTest {
        val sut = aRustClientSessionDelegate()
        sut.onBackgroundTaskErrorReport("Crasher", BackgroundTaskFailureReason.Panic("BOOM", "Stacktrace"))
    }
}

fun TestScope.aRustClientSessionDelegate(
    sessionStore: SessionStore = InMemorySessionStore(),
) = RustClientSessionDelegate(
    sessionStore = sessionStore,
    appCoroutineScope = this,
)
