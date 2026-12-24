/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.pushcrypto.WebPushKeys
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.pushproviders.api.PushData
import io.element.android.libraries.pushproviders.api.telement.ReceivedPush
import io.element.android.libraries.pushproviders.firebase.telement.FakeFirebasePushKeys
import io.element.android.libraries.pushproviders.test.telement.GatewayMessages
import kotlinx.coroutines.test.runTest
import org.junit.Test

class FirebasePushParserTest {
    // Telement: its gateway encrypts all that a push says (TL-NTF-016)
    @Test
    fun `test event`() = runTest {
        val pushData = PushData(eventId = AN_EVENT_ID, roomId = A_ROOM_ID, unread = 3, clientSecret = GatewayMessages.CLIENT_SECRET)
        assertThat(parse("c" to GatewayMessages.EVENT)).isEqualTo(ReceivedPush.Event(pushData))
        assertThat(parse("c" to GatewayMessages.EVENT_WITHOUT_UNREAD)).isEqualTo(ReceivedPush.Event(pushData.copy(unread = null)))
        assertThat(parse("c" to GatewayMessages.EVENT + "==", "extra" to "5")).isEqualTo(ReceivedPush.Event(pushData))
    }

    @Test
    fun `test only counts`() = runTest {
        assertThat(parse("c" to GatewayMessages.COUNTS)).isEqualTo(ReceivedPush.Counts(GatewayMessages.CLIENT_SECRET, unread = 0))
    }

    @Test
    fun `test invalid messages`() = runTest {
        assertThat(parse()).isNull()
        assertThat(parse("c" to null)).isNull()
        assertThat(parse("c" to "")).isNull()
        assertThat(parse("c" to "not base64url!")).isNull()
        assertThat(parse("c" to GatewayMessages.EVENT.dropLast(4))).isNull()
        // It says something else
        assertThat(parse("c" to GatewayMessages.RFC_8291)).isNull()
        // What Element's gateway sent
        assertThat(parse("event_id" to AN_EVENT_ID.value, "room_id" to A_ROOM_ID.value, "cs" to GatewayMessages.CLIENT_SECRET)).isNull()
    }

    @Test
    fun `test other keys, and none`() = runTest {
        assertThat(parse("c" to GatewayMessages.EVENT, keys = WebPushKeys.generate())).isNull()
        assertThat(parse("c" to GatewayMessages.EVENT, keys = null)).isNull()
    }

    private suspend fun parse(vararg message: Pair<String, String?>, keys: WebPushKeys? = GatewayMessages.phone()): ReceivedPush? {
        return FirebasePushParser(FakeFirebasePushKeys(keys)).parse(mapOf(*message))
    }
}
