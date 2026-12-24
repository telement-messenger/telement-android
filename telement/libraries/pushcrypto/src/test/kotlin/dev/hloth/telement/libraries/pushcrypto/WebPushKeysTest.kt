/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.pushcrypto

import com.google.common.truth.Truth.assertThat
import com.google.crypto.tink.apps.fixed_webpush.WebPushHybridEncrypt
import io.element.android.libraries.pushproviders.test.telement.GatewayMessages
import org.junit.Test
import java.nio.ByteBuffer

/** What telement-push writes, no matter what it says: 16 salt, 4 record size, 1 key length, 65 key, 1024 content and 16 tag. */
private const val MESSAGE_SIZE = 1126
private const val HEADER_SIZE = 86

class WebPushKeysTest {
    private val phone = GatewayMessages.phone()

    @Test
    fun `reads the example of RFC 8291`() {
        assertThat(phone.publicKeySet.p256dh).isEqualTo("BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4")
        assertThat(phone.publicKeySet.auth).isEqualTo("BTBZMqHH6r4Tts7J_aSIgg")
        assertThat(phone.read(GatewayMessages.RFC_8291)).isEqualTo("When I grow up, I want to be a watermelon")
    }

    @Test
    fun `reads what the gateway writes, without the padding`() {
        val cs = GatewayMessages.CLIENT_SECRET
        val event = "\$anEventId"
        assertThat(phone.read(GatewayMessages.EVENT))
            .isEqualTo("""{"cs":"$cs","room_id":"!aRoomId:domain","event_id":"$event","unread":3}""")
        assertThat(phone.read(GatewayMessages.EVENT_WITHOUT_UNREAD))
            .isEqualTo("""{"cs":"$cs","room_id":"!aRoomId:domain","event_id":"$event"}""")
        assertThat(phone.read(GatewayMessages.COUNTS)).isEqualTo("""{"cs":"$cs","unread":0}""")
        gatewayMessages.forEach { assertThat(it).hasLength(MESSAGE_SIZE) }
    }

    @Test
    fun `reads no message that was changed or cut`() {
        val message = gatewayMessages.first()
        message.indices.forEach { index ->
            val changed = message.copyOf().also { it[index] = (it[index] + 1).toByte() }
            assertThat(phone.decrypt(changed)).isNull()
        }
        listOf(0, 1, HEADER_SIZE, MESSAGE_SIZE - 1).forEach { size -> assertThat(phone.decrypt(message.copyOf(size))).isNull() }
        assertThat(phone.decrypt(message + byteArrayOf(0))).isNull()
        assertThat(phone.decrypt("""{"notification":{"counts":{"unread":1}}}""".toByteArray())).isNull()
    }

    @Test
    fun `reads a record as long as the message or longer, up to what a push server takes`() {
        val keys = WebPushKeys.generate()
        val rest = MESSAGE_SIZE - HEADER_SIZE

        listOf(rest, 4096).forEach { recordSize ->
            val message = keys.encrypt("content", recordSize)
            assertThat(message).hasLength(MESSAGE_SIZE)
            assertThat(keys.decrypt(message)?.decodeToString()).isEqualTo("content")
        }
        val message = keys.encrypt("content", recordSize = 4096)
        listOf(1024, rest - 1, 4097, -1).forEach { recordSize ->
            ByteBuffer.wrap(message).putInt(16, recordSize)
            assertThat(keys.decrypt(message)).isNull()
        }
    }

    @Test
    fun `reads nothing that is for other keys, not even those with the same private key`() {
        val message = gatewayMessages.first()
        assertThat(WebPushKeys.generate().decrypt(message)).isNull()

        val otherAuth = checkNotNull(WebPushKeys.decode(phone.encode().also { it[0] = (it[0] + 1).toByte() }))
        assertThat(otherAuth.publicKeySet.p256dh).isEqualTo(phone.publicKeySet.p256dh)
        assertThat(otherAuth.decrypt(message)).isNull()
    }

    @Test
    fun `each set is new, and has the form that the gateway takes`() {
        val sets = List(2) { WebPushKeys.generate().publicKeySet }
        assertThat(sets.map { it.p256dh }.toSet()).hasSize(2)
        assertThat(sets.map { it.auth }.toSet()).hasSize(2)
        sets.forEach { keys ->
            assertThat(keys.p256dh).matches("B[A-Za-z0-9_-]{86}")
            assertThat(keys.auth).matches("[A-Za-z0-9_-]{22}")
        }
    }

    @Test
    fun `survives being stored`() {
        val keys = WebPushKeys.generate()
        val stored = checkNotNull(WebPushKeys.decode(keys.encode()))
        assertThat(stored.publicKeySet).isEqualTo(keys.publicKeySet)
        assertThat(stored.decrypt(keys.encrypt("content", recordSize = 4096))?.decodeToString()).isEqualTo("content")

        listOf(ByteArray(0), keys.encode().copyOf(81), keys.encode().copyOf(100), ByteArray(148)).forEach {
            assertThat(WebPushKeys.decode(it)).isNull()
        }
    }

    @Test
    fun `shows no key as a text`() {
        assertThat("${phone.publicKeySet}").isEqualTo("PushKeySet")
        assertThat("$phone").doesNotContain(phone.publicKeySet.auth)
    }

    private val gatewayMessages
        get() = listOf(GatewayMessages.EVENT, GatewayMessages.EVENT_WITHOUT_UNREAD, GatewayMessages.COUNTS, GatewayMessages.LONGEST)
            .map(GatewayMessages::decode)

    private fun WebPushKeys.read(message: String): String? = decrypt(GatewayMessages.decode(message))?.decodeToString()

    private fun WebPushKeys.encrypt(content: String, recordSize: Int): ByteArray = WebPushHybridEncrypt.Builder()
        .withAuthSecret(GatewayMessages.decode(publicKeySet.auth))
        .withRecipientPublicKey(GatewayMessages.decode(publicKeySet.p256dh))
        .withRecordSize(recordSize)
        .withPaddingSize(1023 - content.length)
        .build()
        .encrypt(content.toByteArray(), null)
}
