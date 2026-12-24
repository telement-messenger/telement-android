/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase

import dev.hloth.telement.libraries.pushcrypto.PushPayload
import dev.zacsweers.metro.Inject
import io.element.android.libraries.core.data.tryOrNull
import io.element.android.libraries.pushproviders.api.telement.ReceivedPush
import io.element.android.libraries.pushproviders.api.telement.toReceivedPush
import io.element.android.libraries.pushproviders.firebase.telement.FirebasePushKeys
import kotlin.io.encoding.Base64

private val base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)

@Inject
class FirebasePushParser(
    private val firebasePushKeys: FirebasePushKeys,
) {
    // Telement: its gateway encrypts all that a push says into one value, so Google learns only that there was one (TL-NTF-016)
    suspend fun parse(message: Map<String, String?>): ReceivedPush? {
        val encrypted = message["c"]?.let { tryOrNull { base64.decode(it) } } ?: return null
        return firebasePushKeys.get()
            ?.decrypt(encrypted)
            ?.let { PushPayload.parse(it) }
            ?.toReceivedPush()
    }
}
