/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase.telement

import android.content.Context
import android.content.SharedPreferences
import android.security.KeyStoreException
import androidx.core.content.edit
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.pushcrypto.PushKeySet
import io.element.android.libraries.cryptography.api.SecretKeyRepository
import io.element.android.libraries.cryptography.impl.AESEncryptionDecryptionService
import io.element.android.libraries.cryptography.test.SimpleSecretKeyRepository
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.security.InvalidKeyException
import javax.crypto.SecretKey

class DefaultFirebasePushKeysTest : RobolectricTest() {
    private val sharedPreferences: SharedPreferences =
        InstrumentationRegistry.getInstrumentation().context.getSharedPreferences("push", Context.MODE_PRIVATE)
    private val secretKeyRepository = SimpleSecretKeyRepository()

    @Test
    fun `makes keys only when asked to, and once`() = runTest {
        val pushKeys = createPushKeys()
        assertThat(pushKeys.get()).isNull()

        val sets = List(3) { async { pushKeys.getOrCreate().getOrThrow().publicKeySet } }.awaitAll()

        assertThat(sets.toSet()).hasSize(1)
        assertThat(pushKeys.get()?.publicKeySet).isEqualTo(sets.first())
        assertThat(createPushKeys().getOrCreate().getOrThrow().publicKeySet).isEqualTo(sets.first())
    }

    @Test
    fun `nothing is stored in the clear`() = runTest {
        val keys = createPushKeys().getOrCreate().getOrThrow().publicKeySet

        val stored = sharedPreferences.all.values.joinToString()
        assertThat(stored).isNotEmpty()
        assertThat(stored).doesNotContain(keys.auth)
        assertThat(stored).doesNotContain(keys.p256dh)
    }

    @Test
    fun `keys that can't be read count as missing until new ones are made`() = runTest {
        val keys = createPushKeys().getOrCreate().getOrThrow().publicKeySet
        // As after a transfer to a new phone, which takes the preferences but nothing of the Keystore
        val newPhone = SimpleSecretKeyRepository()

        assertThat(createPushKeys(newPhone).get()).isNull()
        val newKeys = createPushKeys(newPhone).getOrCreate().getOrThrow().publicKeySet

        assertThat(newKeys).isNotEqualTo(keys)
        assertThat(createPushKeys(newPhone).get()?.publicKeySet).isEqualTo(newKeys)
    }

    @Test
    fun `a record that isn't one counts as missing`() = runTest {
        for (record in listOf("", "a", "AAAA", "AAAADAAAAAAAAAAAAAAAAAAA")) {
            sharedPreferences.edit { putString("FIREBASE_PUSH_KEYS", record) }
            assertThat(createPushKeys().get()).isNull()
        }
    }

    @Test
    fun `a Keystore that doesn't answer loses no keys`() = runTest {
        val keys: PushKeySet = createPushKeys().getOrCreate().getOrThrow().publicKeySet
        val brokenKeystore = object : SecretKeyRepository {
            override fun hasKey(alias: String): Flow<Boolean> = flowOf(false)
            override suspend fun getOrCreateKey(alias: String, requiresUserAuthentication: Boolean): SecretKey = throw AN_EXCEPTION
            override suspend fun deleteKey(alias: String) = Unit
        }

        assertThat(createPushKeys(brokenKeystore).get()).isNull()
        assertThat(createPushKeys(brokenKeystore).getOrCreate().exceptionOrNull()).isEqualTo(AN_EXCEPTION)

        assertThat(createPushKeys().get()?.publicKeySet).isEqualTo(keys)
    }

    @Test
    fun `a Keystore that fails for a moment while the keys are read loses none, though it could write new ones`() = runTest {
        val keys = createPushKeys().getOrCreate().getOrThrow().publicKeySet
        val busy = InvalidKeyException(
            mockk<KeyStoreException> {
                every { isTransientFailure } returns true
                every { cause } returns null
            }
        )
        val busyKeystore = object : SecretKeyRepository by secretKeyRepository {
            var failures = 1

            override suspend fun getOrCreateKey(alias: String, requiresUserAuthentication: Boolean): SecretKey {
                return if (failures-- > 0) throw busy else secretKeyRepository.getOrCreateKey(alias, requiresUserAuthentication)
            }
        }
        val pushKeys = createPushKeys(busyKeystore)

        assertThat(pushKeys.getOrCreate().exceptionOrNull()).isEqualTo(busy)

        assertThat(pushKeys.getOrCreate().getOrThrow().publicKeySet).isEqualTo(keys)
    }

    @Test
    fun `a Keystore key that is there but can't be used is replaced`() = runTest {
        createPushKeys().getOrCreate().getOrThrow()
        val brokenKey = object : SecretKeyRepository by secretKeyRepository {
            var isBroken = true

            override suspend fun getOrCreateKey(alias: String, requiresUserAuthentication: Boolean): SecretKey {
                return if (isBroken) throw InvalidKeyException() else secretKeyRepository.getOrCreateKey(alias, requiresUserAuthentication)
            }

            override suspend fun deleteKey(alias: String) {
                secretKeyRepository.deleteKey(alias)
                isBroken = false
            }
        }

        val keys = createPushKeys(brokenKey).getOrCreate().getOrThrow().publicKeySet

        assertThat(createPushKeys(brokenKey).get()?.publicKeySet).isEqualTo(keys)
    }

    @Test
    fun `deleted keys never come back`() = runTest {
        val pushKeys = createPushKeys()
        val keys = pushKeys.getOrCreate().getOrThrow().publicKeySet

        pushKeys.delete()

        assertThat(sharedPreferences.all).isEmpty()
        assertThat(pushKeys.get()).isNull()
        assertThat(pushKeys.getOrCreate().getOrThrow().publicKeySet).isNotEqualTo(keys)
    }

    private fun createPushKeys(secretKeyRepository: SecretKeyRepository = this.secretKeyRepository) = DefaultFirebasePushKeys(
        sharedPreferences = sharedPreferences,
        secretKeyRepository = secretKeyRepository,
        encryptionDecryptionService = AESEncryptionDecryptionService(),
    )
}
