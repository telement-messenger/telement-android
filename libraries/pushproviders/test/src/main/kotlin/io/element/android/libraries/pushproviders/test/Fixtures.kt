/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.test

import dev.hloth.telement.libraries.pushcrypto.PushKeySet
import io.element.android.libraries.pushproviders.api.Config

fun aSessionPushConfig(
    url: String = "aUrl",
    pushKey: String = "aPushKey",
) = Config(
    url = url,
    pushKey = pushKey,
)

// Telement: the keys that pushes are encrypted to (TL-NTF-016)
fun aPushKeySet(
    p256dh: String = "aPublicKey",
    auth: String = "anAuthSecret",
) = PushKeySet(
    p256dh = p256dh,
    auth = auth,
)
