/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.pushproviders.firebase.telement.FirebasePushKeys

fun interface RotateFirebaseSession {
    suspend operator fun invoke(): Result<Unit>
}

/**
 * This class deletes the Firebase installation id and generates a new one.
 */
@ContributesBinding(AppScope::class)
class DefaultRotateFirebaseSession(
    private val registerFirebaseSession: RegisterFirebaseSession,
    private val unregisterFirebaseSession: UnregisterFirebaseSession,
    private val firebasePushKeys: FirebasePushKeys, // Telement: a registration has its own keys (TL-NTF-016)
    private val firebaseStore: FirebaseStore,
) : RotateFirebaseSession {
    override suspend operator fun invoke(): Result<Unit> {
        return runCatchingExceptions {
            // Stop the current session, which will also delete the existing installation id from Firebase
            unregisterFirebaseSession().getOrThrow()
            firebasePushKeys.delete()
            // When registering fails, the next registration of an account asks Google for a new one
            firebaseStore.storeInstallationId(null)
            // Register again to get a new installation id
            registerFirebaseSession().getOrThrow()
        }
    }
}
