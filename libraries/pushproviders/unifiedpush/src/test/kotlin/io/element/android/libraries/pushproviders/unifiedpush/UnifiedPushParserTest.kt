/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.androidutils.json.DefaultJsonProvider
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.pushproviders.api.PushData
import io.element.android.libraries.pushproviders.api.telement.ReceivedPush
import io.element.android.libraries.pushproviders.test.telement.GatewayMessages
import io.element.android.tests.testutils.assertThrowsInDebug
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

    @Test
    fun `test edge cases UnifiedPush`() {
        val pushParser = createUnifiedPushParser()
        // Empty string
        assertThat(pushParser.parsePlain("")).isNull()
        // Empty Json
        assertThat(pushParser.parsePlain("{}")).isNull()
        // Bad Json
        assertThat(pushParser.parsePlain("ABC")).isNull()
    }

    @Test
    fun `test UnifiedPush format`() {
        val pushParser = createUnifiedPushParser()
        assertThat(pushParser.parsePlain(UNIFIED_PUSH_DATA)).isEqualTo(ReceivedPush.Event(validData))
    }

    // Telement: a push may have only the unread count (TL-NTF-016)
    @Test
    fun `test UnifiedPush format with only counts`() {
        val pushParser = createUnifiedPushParser()
        // What Synapse sends when the unread count changes
        val synapseData = """{"notification":{"id":"","type":null,"sender":"","counts":{"unread":0}}}"""
        assertThat(pushParser.parsePlain(synapseData)).isEqualTo(ReceivedPush.Counts(aClientSecret, unread = 0))
        val otherData = """{"notification":{"counts":{"unread":2},"prio":"low"}}"""
        assertThat(pushParser.parsePlain(otherData)).isEqualTo(ReceivedPush.Counts(aClientSecret, unread = 2))
        // The push gateway API leaves out a count of zero, and some homeservers the counts with it
        listOf("""{"notification":{"counts":{}}}""", """{"notification":{"devices":[]}}""").forEach {
            assertThat(pushParser.parsePlain(it)).isEqualTo(ReceivedPush.Counts(aClientSecret, unread = 0))
        }
    }

    @Test
    fun `test UnifiedPush format without a notification, or with only one ID, is invalid`() {
        val pushParser = createUnifiedPushParser()
        listOf(
            """{}""",
            """{"notification":{"event_id":"$AN_EVENT_ID","counts":{"unread":1}}}""",
            """{"notification":{"room_id":"$A_ROOM_ID","counts":{"unread":1}}}""",
        ).forEach { assertThat(pushParser.parsePlain(it)).isNull() }
    }

    @Test
    fun `test empty roomId`() {
        val pushParser = createUnifiedPushParser()
        assertThrowsInDebug {
            pushParser.parsePlain(UNIFIED_PUSH_DATA.replace(A_ROOM_ID.value, ""))
        }
    }

    @Test
    fun `test invalid roomId`() {
        val pushParser = createUnifiedPushParser()
        assertThrowsInDebug {
            pushParser.parsePlain(UNIFIED_PUSH_DATA.mutate(A_ROOM_ID.value, "aRoomId:domain"))
        }
    }

    @Test
    fun `test empty eventId`() {
        val pushParser = createUnifiedPushParser()
        assertThrowsInDebug {
            pushParser.parsePlain(UNIFIED_PUSH_DATA.mutate(AN_EVENT_ID.value, ""))
        }
    }

    @Test
    fun `test invalid eventId`() {
        val pushParser = createUnifiedPushParser()
        assertThrowsInDebug {
            pushParser.parsePlain(UNIFIED_PUSH_DATA.mutate(AN_EVENT_ID.value, "anEventId"))
        }
    }

    // Its gateway encrypts pushes, and the library decrypts them (TL-NTF-016)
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
            // The plain format isn't read from an encrypted push
            UNIFIED_PUSH_DATA,
        ).forEach { assertThat(pushParser.parse(PushMessage(it.toByteArray(), decrypted = true), aClientSecret)).isNull() }
    }

    private fun UnifiedPushParser.parsePlain(message: String) = parse(PushMessage(message.toByteArray(), decrypted = false), aClientSecret)

    private fun aDecryptedMessage(message: String) = PushMessage(
        content = checkNotNull(GatewayMessages.phone().decrypt(GatewayMessages.decode(message))),
        decrypted = true,
    )

    companion object {
        val UNIFIED_PUSH_DATA =
            """{"notification":{"event_id":"$AN_EVENT_ID","room_id":"$A_ROOM_ID","counts":{"unread":1},"prio":"high"}}"""
    }
}

private fun String.mutate(oldValue: String, newValue: String): String {
    return replace(oldValue, newValue)
}

fun createUnifiedPushParser() = UnifiedPushParser(
    json = DefaultJsonProvider(),
)
