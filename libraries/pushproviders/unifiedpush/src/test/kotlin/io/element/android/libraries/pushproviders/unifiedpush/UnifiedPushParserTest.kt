/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.pushproviders.api.PushData
import io.element.android.libraries.pushproviders.api.telement.ReceivedPush
import io.element.android.libraries.pushproviders.test.telement.GatewayMessages
import org.junit.Test
import org.unifiedpush.android.connector.data.PushMessage

class UnifiedPushParserTest {
    private val aClientSecret = "a-client-secret"
    private val validData = PushData(
        eventId = AN_EVENT_ID,
        roomId = A_ROOM_ID,
        unread = 1,
        clientSecret = aClientSecret
    )

    // Telement: its gateway encrypts pushes, and the library decrypts them (TL-NTF-016)
    @Test
    fun `test decrypted format`() {
        val pushParser = createUnifiedPushParser()
        val clientSecret = GatewayMessages.CLIENT_SECRET
        val pushData = validData.copy(unread = 3, clientSecret = clientSecret)
        assertThat(pushParser.parse(aDecryptedMessage(GatewayMessages.EVENT), clientSecret)).isEqualTo(ReceivedPush.Event(pushData))
        assertThat(pushParser.parse(aDecryptedMessage(GatewayMessages.EVENT_WITHOUT_UNREAD), clientSecret))
            .isEqualTo(ReceivedPush.Event(pushData.copy(unread = null)))
        assertThat(pushParser.parse(aDecryptedMessage(GatewayMessages.COUNTS), clientSecret)).isEqualTo(ReceivedPush.Counts(clientSecret, unread = 0))
    }

    @Test
    fun `test decrypted message for another session, or that says something else`() {
        val pushParser = createUnifiedPushParser()
        assertThat(pushParser.parse(aDecryptedMessage(GatewayMessages.EVENT), aClientSecret)).isNull()
        assertThat(pushParser.parse(aDecryptedMessage(GatewayMessages.RFC_8291), GatewayMessages.CLIENT_SECRET)).isNull()
        listOf(
            """{"cs":"$aClientSecret"}""",
            """{"cs":"$aClientSecret","event_id":"$AN_EVENT_ID","unread":1}""",
            """{"cs":"$aClientSecret","room_id":"$A_ROOM_ID","unread":1}""",
            """{"cs":"$aClientSecret","event_id":"anEventId","room_id":"$A_ROOM_ID"}""",
            """{"cs":"$aClientSecret","event_id":"$AN_EVENT_ID","room_id":""}""",
            // What Synapse sends to a gateway
            """{"notification":{"event_id":"$AN_EVENT_ID","room_id":"$A_ROOM_ID","counts":{"unread":1},"prio":"high"}}""",
            "",
            "ABC",
        ).forEach { assertThat(pushParser.parse(PushMessage(it.toByteArray(), decrypted = true), aClientSecret)).isNull() }
    }

    @Test
    fun `test message that isn't encrypted`() {
        val message = aDecryptedMessage(GatewayMessages.EVENT)
        assertThat(createUnifiedPushParser().parse(PushMessage(message.content, decrypted = false), GatewayMessages.CLIENT_SECRET)).isNull()
    }

    private fun aDecryptedMessage(message: String) = PushMessage(
        content = checkNotNull(GatewayMessages.phone().decrypt(GatewayMessages.decode(message))),
        decrypted = true,
    )
}

fun createUnifiedPushParser() = UnifiedPushParser()
