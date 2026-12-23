/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MessageContentReaderTest {
    @Test
    fun `an event in a thread names its root`() {
        val inThread = jsonObject($$"""{"body": "cat", "m.relates_to": {"rel_type": "m.thread", "event_id": "$root"}}""")
        assertThat(MessageContentReader.threadRoot(inThread)).isEqualTo("\$root")
        val edit = jsonObject($$"""{"body": "* cat", "m.relates_to": {"rel_type": "m.replace", "event_id": "$original"}}""")
        assertThat(MessageContentReader.threadRoot(edit)).isNull()
        assertThat(MessageContentReader.threadRoot(jsonObject("""{"m.relates_to": {"rel_type": "m.thread", "event_id": 1}}"""))).isNull()
        assertThat(MessageContentReader.threadRoot(jsonObject("""{"body": "cat"}"""))).isNull()
    }
}
