/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush

import dev.zacsweers.metro.Inject
import io.element.android.libraries.androidutils.json.JsonProvider
import io.element.android.libraries.core.data.tryOrNull
import io.element.android.libraries.pushproviders.api.telement.ReceivedPush

@Inject
class UnifiedPushParser(
    private val json: JsonProvider,
) {
    // Telement: a push may have only the unread count (TL-NTF-016)
    fun parse(message: ByteArray, clientSecret: String): ReceivedPush? {
        val data = tryOrNull { json().decodeFromString<PushDataUnifiedPush>(String(message)) } ?: return null
        return data.toCounts(clientSecret) ?: data.toPushData(clientSecret)?.let(ReceivedPush::Event)
    }
}
