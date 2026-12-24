/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.pushcrypto

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.pushproviders.test.telement.GatewayMessages
import org.junit.Test

class PushPayloadTest {
    @Test
    fun `reads an event`() {
        val payload = parse(GatewayMessages.EVENT)
        assertThat(payload.clientSecret).isEqualTo(GatewayMessages.CLIENT_SECRET)
        assertThat(payload.roomId).isEqualTo("!aRoomId:domain")
        assertThat(payload.eventId).isEqualTo("\$anEventId")
        assertThat(payload.unread).isEqualTo(3)
    }

    @Test
    fun `an event without a number of unread chats says nothing about them`() {
        val payload = parse(GatewayMessages.EVENT_WITHOUT_UNREAD)
        assertThat(payload.eventId).isEqualTo("\$anEventId")
        assertThat(payload.unread).isNull()
    }

    @Test
    fun `reads a push that has only the number of unread chats`() {
        val payload = parse(GatewayMessages.COUNTS)
        assertThat(payload.clientSecret).isEqualTo(GatewayMessages.CLIENT_SECRET)
        assertThat(payload.roomId).isNull()
        assertThat(payload.eventId).isNull()
        assertThat(payload.unread).isEqualTo(0)
    }

    @Test
    fun `reads the longest push`() {
        val payload = parse(GatewayMessages.LONGEST)
        assertThat(payload.clientSecret).isEqualTo("s".repeat(64))
        assertThat(payload.roomId).isEqualTo("!" + "a".repeat(254))
        assertThat(payload.eventId).isEqualTo("\$" + "a".repeat(254))
        assertThat(payload.unread).isEqualTo(Int.MAX_VALUE)
    }

    @Test
    fun `shows no client secret as a text`() {
        assertThat("${parse(GatewayMessages.EVENT)}").isEqualTo("PushPayload")
    }

    @Test
    fun `a later gateway may say more`() {
        val payload = PushPayload.parse("""{"cs":"a","unread":1,"prio":"high","new":{"a":[1]}}""".toByteArray())
        assertThat(payload?.clientSecret).isEqualTo("a")
        assertThat(payload?.unread).isEqualTo(1)
    }

    @Test
    fun `anything else is no payload`() {
        listOf(
            "",
            "watermelon",
            "[]",
            "{}",
            """{"room_id":"!a:b","event_id":"c"}""",
            """{"cs":null,"unread":1}""",
            """{"cs":"a","unread":"many"}""",
            """{"cs":"a","unread":99999999999}""",
            """{"cs":"a","unread":1""",
        ).forEach { assertThat(PushPayload.parse(it.toByteArray())).isNull() }
        assertThat(PushPayload.parse(ByteArray(1024))).isNull()
    }

    private fun parse(message: String): PushPayload {
        val plaintext = checkNotNull(GatewayMessages.phone().decrypt(GatewayMessages.decode(message)))
        return checkNotNull(PushPayload.parse(plaintext))
    }
}
