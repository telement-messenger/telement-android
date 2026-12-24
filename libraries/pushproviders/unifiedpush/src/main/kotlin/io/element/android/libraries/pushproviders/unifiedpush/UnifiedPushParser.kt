/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush

import dev.hloth.telement.libraries.pushcrypto.PushPayload
import dev.zacsweers.metro.Inject
import io.element.android.libraries.androidutils.json.JsonProvider
import io.element.android.libraries.core.data.tryOrNull
import io.element.android.libraries.pushproviders.api.telement.ReceivedPush
import io.element.android.libraries.pushproviders.api.telement.toReceivedPush
import org.unifiedpush.android.connector.data.PushMessage

@Inject
class UnifiedPushParser(
    private val json: JsonProvider,
) {
    // Telement: its gateway encrypts pushes. The one of an older version sends plain ones until the app is opened (TL-NTF-016)
    fun parse(message: PushMessage, clientSecret: String): ReceivedPush? {
        if (message.decrypted) {
            // The keys are this account's, so a push for another one is a mistake
            return PushPayload.parse(message.content)?.takeIf { it.clientSecret == clientSecret }?.toReceivedPush()
        }
        val data = tryOrNull { json().decodeFromString<PushDataUnifiedPush>(String(message.content)) } ?: return null
        return data.toCounts(clientSecret) ?: data.toPushData(clientSecret)?.let(ReceivedPush::Event)
    }
}
