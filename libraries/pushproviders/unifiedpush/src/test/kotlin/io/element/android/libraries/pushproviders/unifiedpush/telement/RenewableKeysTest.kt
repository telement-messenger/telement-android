/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush.telement

import android.security.KeyStoreException
import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import org.unifiedpush.android.connector.data.PublicKeySet
import org.unifiedpush.android.connector.keys.KeyManager
import java.security.InvalidKeyException

private const val AN_INSTANCE = "anInstance"

class RenewableKeysTest : RobolectricTest() {
    private val library = LibraryKeys()
    private var deletions = 0

    @Test
    fun `keys that can't be read are replaced`() {
        library.generate(AN_INSTANCE)
        val oldKeys = createKeys().get(AN_INSTANCE)
        library.failure = InvalidKeyException()
        assertThat(createKeys().get(AN_INSTANCE)).isNull()

        val newKeys = createKeys().renew(AN_INSTANCE)

        assertThat(newKeys).isNotNull()
        assertThat(newKeys).isNotEqualTo(oldKeys)
        assertThat(createKeys().get(AN_INSTANCE)).isEqualTo(newKeys)
        // The other accounts' keys are encrypted with it
        assertThat(deletions).isEqualTo(0)
    }

    @Test
    fun `keys that can't be read for a moment stay, as pushes encrypted to them are on their way`() {
        library.generate(AN_INSTANCE)
        val keys = createKeys().get(AN_INSTANCE)
        library.failure = InvalidKeyException(
            mockk<KeyStoreException> {
                every { isTransientFailure } returns true
                every { cause } returns null
            }
        )
        assertThat(createKeys().renew(AN_INSTANCE)).isNull()

        library.failure = null
        assertThat(createKeys().get(AN_INSTANCE)).isEqualTo(keys)
        assertThat(createKeys().renew(AN_INSTANCE)).isEqualTo(keys)
        assertThat(library.generated).isEqualTo(1)
    }

    @Test
    fun `a Keystore key that can't be used any more is replaced too`() {
        library.canEncrypt = false
        val keys = createKeys(isKeystoreKeyBroken = true)

        val newKeys = keys.renew(AN_INSTANCE)

        assertThat(deletions).isEqualTo(1)
        assertThat(newKeys).isNotNull()
        assertThat(keys.get(AN_INSTANCE)).isEqualTo(newKeys)
    }

    @Test
    fun `there are none when keys can't be made for another reason, as without a registration`() {
        library.canEncrypt = false
        assertThat(createKeys(isKeystoreKeyBroken = false).renew(AN_INSTANCE)).isNull()
        assertThat(library.generated).isEqualTo(1)
    }

    private fun createKeys(isKeystoreKeyBroken: Boolean = false) = RenewableKeys(
        libraryKeys = library,
        deleteKeystoreKey = {
            if (isKeystoreKeyBroken) {
                deletions++
                library.canEncrypt = true
            }
            isKeystoreKeyBroken
        },
    )
}

private class LibraryKeys : KeyManager {
    private val keys = mutableMapOf<String, PublicKeySet>()
    var generated = 0

    /** Why the keys of now can't be read. New ones can. */
    var failure: Exception? = null
    var canEncrypt = true

    override fun decrypt(instance: String, sealed: ByteArray): ByteArray? = null

    override fun generate(instance: String) {
        generated++
        if (!canEncrypt) throw InvalidKeyException()
        keys[instance] = PublicKeySet("publicKey$generated", "authSecret$generated")
        failure = null
    }

    override fun getPublicKeySet(instance: String): PublicKeySet? {
        failure?.let { throw it }
        return keys[instance]
    }

    override fun exists(instance: String): Boolean = instance in keys

    override fun delete(instance: String) {
        keys.remove(instance)
    }
}
