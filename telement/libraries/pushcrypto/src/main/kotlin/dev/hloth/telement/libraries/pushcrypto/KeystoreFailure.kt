/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.pushcrypto

import android.os.Build
import android.security.KeyStoreException

/**
 * Whether Android's Keystore may work again without a change. Else its key is there but can't be used any more, as after some system
 * updates, and only another one helps (TL-NTF-016). Before Android 13 the Keystore doesn't tell.
 */
fun Throwable.isTransientKeystoreFailure(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    return generateSequence(this) { it.cause }.any { it is KeyStoreException && it.isTransientFailure }
}
