/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush.telement

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.unifiedpush.android.connector.data.PublicKeySet
import org.unifiedpush.android.connector.keys.KeyManager
import java.security.ProviderException
import java.security.UnrecoverableKeyException

class SafeKeyManagerTest {
    @Test
    fun `a Keystore that fails means no keys and no message, and never a crash`() {
        for (exception in listOf(ProviderException("The Keystore is gone"), UnrecoverableKeyException("The key is gone"))) {
            val sut = SafeKeyManager(FakeKeyManager { throw exception })
            assertThat(sut.getPublicKeySet("anInstance")).isNull()
            assertThat(sut.decrypt("anInstance", ByteArray(1))).isNull()
            assertThat(sut.exists("anInstance")).isFalse()
            sut.generate("anInstance")
            sut.delete("anInstance")
        }
    }

    @Test
    fun `else it is the library's own`() {
        val keys = PublicKeySet("aPublicKey", "anAuthSecret")
        val sut = SafeKeyManager(FakeKeyManager { keys })
        assertThat(sut.getPublicKeySet("anInstance")).isSameInstanceAs(keys)
        assertThat(sut.decrypt("anInstance", byteArrayOf(1))).isEqualTo(byteArrayOf(1))
        assertThat(sut.exists("anInstance")).isTrue()
    }

    @Test
    fun `the keys go to the homeserver as they are`() {
        val keys = PublicKeySet("aPublicKey", "anAuthSecret").toPushKeySet()
        assertThat(keys.p256dh).isEqualTo("aPublicKey")
        assertThat(keys.auth).isEqualTo("anAuthSecret")
    }
}

private class FakeKeyManager(
    private val read: () -> PublicKeySet?,
) : KeyManager {
    override fun decrypt(instance: String, sealed: ByteArray): ByteArray? = sealed.takeIf { read() != null }

    override fun generate(instance: String) {
        read()
    }

    override fun getPublicKeySet(instance: String): PublicKeySet? = read()

    override fun exists(instance: String): Boolean = read() != null

    override fun delete(instance: String) {
        read()
    }
}
