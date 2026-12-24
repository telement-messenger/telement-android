/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush.telement

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PushKeyOfEndpointTest {
    @Test
    fun `an endpoint that the gateway takes stays as it is`() {
        listOf(
            "https://ntfy.sh/upAbC123?up=1",
            "https://push.example.org:8443/a%2Fb",
            "https://push.example.org:1024/up",
            "https://[2606:4700::1111]/up",
            "https://push.example.org/" + "a".repeat(975),
        ).forEach { assertThat(pushKeyOf(it)).isEqualTo(it) }
    }

    @Test
    fun `an endpoint has one form, with an ASCII host`() {
        assertThat(pushKeyOf("https://bücher.example/up")).isEqualTo("https://xn--bcher-kva.example/up")
        // Not strasse.example, which is another domain
        assertThat(pushKeyOf("https://straße.example/up")).isEqualTo("https://xn--strae-oqa.example/up")
        assertThat(pushKeyOf("https://PUSH.example.org:443/Up")).isEqualTo("https://push.example.org/Up")
    }

    @Test
    fun `an endpoint that the gateway would refuse is no push key`() {
        listOf(
            "",
            "anEndpoint",
            "http://push.example.org/up",
            "https://push.example.org:80/up",
            "https://push.example.org:444/up",
            "https://push.example.org:1023/up",
            "https://push.example.org:65536/up",
            "https://user@push.example.org/up",
            "https://user:password@push.example.org/up",
            "https://push.example.org/" + "a".repeat(976),
        ).forEach { assertThat(pushKeyOf(it)).isNull() }
    }
}
