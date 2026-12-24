/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase.telement

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.pushproviders.firebase.DefaultRotateFirebaseSession
import io.element.android.libraries.pushproviders.firebase.InMemoryFirebaseStore
import io.element.android.libraries.pushproviders.firebase.RegisterFirebaseSession
import io.element.android.libraries.pushproviders.firebase.UnregisterFirebaseSession
import kotlinx.coroutines.test.runTest
import org.junit.Test

class RotatedKeysTest {
    @Test
    fun `a new installation ID gets new keys, before Google tells it`() = runTest {
        val firebasePushKeys = FakeFirebasePushKeys()
        val rotate = DefaultRotateFirebaseSession(
            registerFirebaseSession = RegisterFirebaseSession {
                assertThat(firebasePushKeys.get()).isNull()
                Result.success(Unit)
            },
            unregisterFirebaseSession = UnregisterFirebaseSession { Result.success(Unit) },
            firebasePushKeys = firebasePushKeys,
            firebaseStore = InMemoryFirebaseStore(),
        )
        assertThat(rotate().isSuccess).isTrue()
    }

    @Test
    fun `a deleted installation ID isn't used again when there is no new one`() = runTest {
        val firebaseStore = InMemoryFirebaseStore("aDeletedInstallationId")
        val rotate = DefaultRotateFirebaseSession(
            registerFirebaseSession = RegisterFirebaseSession { Result.failure(AN_EXCEPTION) },
            unregisterFirebaseSession = UnregisterFirebaseSession { Result.success(Unit) },
            firebasePushKeys = FakeFirebasePushKeys(),
            firebaseStore = firebaseStore,
        )
        assertThat(rotate().isFailure).isTrue()
        assertThat(firebaseStore.getInstallationId()).isNull()
    }

    @Test
    fun `the keys stay with an installation ID that can't be deleted`() = runTest {
        val firebasePushKeys = FakeFirebasePushKeys()
        val firebaseStore = InMemoryFirebaseStore("anInstallationId")
        val rotate = DefaultRotateFirebaseSession(
            registerFirebaseSession = RegisterFirebaseSession { Result.success(Unit) },
            unregisterFirebaseSession = UnregisterFirebaseSession { Result.failure(AN_EXCEPTION) },
            firebasePushKeys = firebasePushKeys,
            firebaseStore = firebaseStore,
        )
        assertThat(rotate().isFailure).isTrue()
        assertThat(firebasePushKeys.get()).isNotNull()
        assertThat(firebaseStore.getInstallationId()).isEqualTo("anInstallationId")
    }
}
