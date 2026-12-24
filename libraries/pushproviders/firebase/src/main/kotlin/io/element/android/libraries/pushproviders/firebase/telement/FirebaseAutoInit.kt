/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase.telement

import com.google.firebase.messaging.FirebaseMessaging
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.extensions.runCatchingExceptions
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Whether Firebase registers this device with Google by itself, at the app's start and when the registration gets old (TL-NTF-016).
 * The manifest turns it off: before an account uses Firebase, and when all use UnifiedPush, Google isn't to learn of this device.
 */
fun interface FirebaseAutoInit {
    suspend fun set(isEnabled: Boolean)
}

@ContributesBinding(AppScope::class)
class DefaultFirebaseAutoInit(
    private val dispatchers: CoroutineDispatchers,
) : FirebaseAutoInit {
    /** Turning it on can wait for an answer from Google, which Firebase refuses to do on the main thread. */
    override suspend fun set(isEnabled: Boolean) {
        withContext(dispatchers.io) {
            runCatchingExceptions { FirebaseMessaging.getInstance().isAutoInitEnabled = isEnabled }
                .onFailure { Timber.w(it, "Failed to set whether Firebase registers by itself: $isEnabled") }
        }
    }
}
