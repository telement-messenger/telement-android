/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush.telement

import android.content.Context
import dev.hloth.telement.libraries.pushcrypto.PushKeySet
import dev.hloth.telement.libraries.pushcrypto.isTransientKeystoreFailure
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.data.tryOrNull
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.annotations.ApplicationContext
import org.unifiedpush.android.connector.data.PublicKeySet
import org.unifiedpush.android.connector.keys.DefaultKeyManager
import org.unifiedpush.android.connector.keys.KeyManager
import timber.log.Timber
import java.security.KeyStore
import javax.crypto.Cipher

/** The library's name for it. */
private const val KEYSTORE_ALIAS = "UnifiedPush"

/**
 * The keys that pushes through UnifiedPush are encrypted to (TL-NTF-016). Its library makes one set for each account when it
 * registers with a push app, and deletes it when the account is unregistered.
 */
interface UnifiedPushKeys {
    /** What the homeserver gets of the account's keys. Null when there are none, or this device can't read them (any more). */
    fun get(clientSecret: String): PushKeySet?

    /**
     * The keys if they can be read again, else new ones in their place, as the library would keep those that can't be. Null when that
     * fails too, or when they may only be unreadable for the moment: new ones would make the pushes that are on their way unreadable for good.
     */
    fun renew(clientSecret: String): PushKeySet?
}

@ContributesBinding(AppScope::class)
class DefaultUnifiedPushKeys(
    @ApplicationContext private val context: Context,
) : UnifiedPushKeys {
    private val keys by lazy { RenewableKeys(DefaultKeyManager(context), deleteKeystoreKey = ::deleteBrokenKeystoreKey) }

    override fun get(clientSecret: String): PushKeySet? = keys.get(clientSecret)

    override fun renew(clientSecret: String): PushKeySet? = keys.renew(clientSecret)
}

/** [deleteKeystoreKey] deletes the key that the private keys are encrypted with if it is broken, and says whether it was. */
internal class RenewableKeys(
    private val libraryKeys: KeyManager,
    private val deleteKeystoreKey: () -> Boolean,
) : UnifiedPushKeys {
    private val keyManager = SafeKeyManager(libraryKeys)

    override fun get(clientSecret: String): PushKeySet? = keyManager.getPublicKeySet(clientSecret)?.toPushKeySet()

    override fun renew(clientSecret: String): PushKeySet? {
        val keys = runCatchingExceptions { libraryKeys.getPublicKeySet(clientSecret) }
        val failure = keys.exceptionOrNull()
        if (failure?.isTransientKeystoreFailure() == true) {
            Timber.w(failure, "The push keys can't be read at the moment")
            return null
        }
        return keys.getOrNull()?.toPushKeySet()
            ?: generate(clientSecret)
            ?: if (deleteKeystoreKey()) generate(clientSecret) else null
    }

    private fun generate(clientSecret: String): PushKeySet? {
        keyManager.delete(clientSecret)
        keyManager.generate(clientSecret)
        return get(clientSecret)
    }
}

/**
 * The library keeps its Keystore key as long as there is one, also when it can't be used any more. All accounts' keys are encrypted
 * with it, so it goes only when nothing can be.
 */
private fun deleteBrokenKeystoreKey(): Boolean = tryOrNull(onException = { Timber.w(it, "Can't reach the Keystore") }) {
    val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val failure = runCatchingExceptions {
        val key = keyStore.getKey(KEYSTORE_ALIAS, null)
        Cipher.getInstance("AES/GCM/NoPadding").init(Cipher.ENCRYPT_MODE, key)
    }.exceptionOrNull()
    val isBroken = failure != null && !failure.isTransientKeystoreFailure() && keyStore.containsAlias(KEYSTORE_ALIAS)
    if (isBroken) {
        Timber.w(failure, "Replacing the Keystore key of the push keys")
        keyStore.deleteEntry(KEYSTORE_ALIAS)
    }
    isBroken
} == true

/**
 * The library's own keys, but a Keystore that fails means that there are none, or that a push can't be read. The library lets most
 * failures through, and they would end the app whenever a push app answers: at every start.
 */
class SafeKeyManager(
    private val keyManager: KeyManager,
) : KeyManager {
    override fun decrypt(instance: String, sealed: ByteArray): ByteArray? = attempt { decrypt(instance, sealed) }

    override fun generate(instance: String) {
        attempt { generate(instance) }
    }

    override fun getPublicKeySet(instance: String): PublicKeySet? = attempt { getPublicKeySet(instance) }

    override fun exists(instance: String): Boolean = attempt { exists(instance) } == true

    override fun delete(instance: String) {
        attempt { delete(instance) }
    }

    private fun <T> attempt(action: KeyManager.() -> T): T? {
        return tryOrNull(onException = { Timber.w(it, "The push keys can't be used") }) { keyManager.action() }
    }
}

internal fun PublicKeySet.toPushKeySet() = PushKeySet(p256dh = pubKey, auth = auth)
