/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase.telement

import android.content.SharedPreferences
import androidx.core.content.edit
import dev.hloth.telement.libraries.pushcrypto.WebPushKeys
import dev.hloth.telement.libraries.pushcrypto.isTransientKeystoreFailure
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.data.tryOrNull
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.cryptography.api.EncryptionDecryptionService
import io.element.android.libraries.cryptography.api.EncryptionResult
import io.element.android.libraries.cryptography.api.SecretKeyRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

private const val RECORD = "FIREBASE_PUSH_KEYS"
private const val KEYSTORE_ALIAS = "telement.firebase.push.keys"

/**
 * The keys that pushes through Firebase are encrypted to (TL-NTF-016). There is one set for all accounts, as they share the
 * installation ID that Google sends to.
 */
interface FirebasePushKeys {
    /** The keys. Null when there are none, or this device can't read them (any more). */
    suspend fun get(): WebPushKeys?

    /**
     * The keys, or new ones when there are none or they can't be read any more. Fails when they may only be unreadable for the moment, as
     * new ones would make the pushes that are on their way unreadable for good. The homeservers don't know new ones, so every account's
     * pusher has to be registered again.
     */
    suspend fun getOrCreate(): Result<WebPushKeys>

    suspend fun delete()
}

/** Keeps them encrypted with a key of Android's Keystore, which never leaves the device's secure hardware. */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultFirebasePushKeys(
    private val sharedPreferences: SharedPreferences,
    private val secretKeyRepository: SecretKeyRepository,
    private val encryptionDecryptionService: EncryptionDecryptionService,
) : FirebasePushKeys {
    private val lock = Mutex()

    override suspend fun get(): WebPushKeys? = lock.withLock {
        tryOrNull(onException = { Timber.w(it, "Can't read the push keys") }) { read() }
    }

    override suspend fun getOrCreate(): Result<WebPushKeys> = lock.withLock {
        runCatchingExceptions { readUnlessLost() ?: WebPushKeys.generate().also { write(it) } }
    }

    override suspend fun delete() = lock.withLock {
        sharedPreferences.edit { remove(RECORD) }
        secretKeyRepository.deleteKey(KEYSTORE_ALIAS)
    }

    private suspend fun readUnlessLost(): WebPushKeys? = runCatchingExceptions { read() }.getOrElse { failure ->
        if (failure.isTransientKeystoreFailure()) throw failure
        Timber.w(failure, "The push keys are lost")
        null
    }

    private suspend fun read(): WebPushKeys? {
        val record = sharedPreferences.getString(RECORD, null) ?: return null
        return WebPushKeys.decode(encryptionDecryptionService.decrypt(getSecretKey(), EncryptionResult.fromBase64(record)))
    }

    private suspend fun write(keys: WebPushKeys) {
        val record = runCatchingExceptions { encrypt(keys) }.getOrElse { failure ->
            if (failure.isTransientKeystoreFailure()) throw failure
            // It would fail for good, and nothing can read what it has encrypted
            Timber.w(failure, "Replacing the Keystore key of the push keys")
            secretKeyRepository.deleteKey(KEYSTORE_ALIAS)
            encrypt(keys)
        }
        // Waits, so that no homeserver gets keys that are lost when the app ends now
        sharedPreferences.edit(commit = true) { putString(RECORD, record) }
    }

    private suspend fun encrypt(keys: WebPushKeys): String = encryptionDecryptionService.encrypt(getSecretKey(), keys.encode()).toBase64()

    private suspend fun getSecretKey() = secretKeyRepository.getOrCreateKey(KEYSTORE_ALIAS, requiresUserAuthentication = false)
}
