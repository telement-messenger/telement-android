/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.auth.telement

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.impl.auth.OAuthConfigurationProvider
import io.element.android.libraries.matrix.test.auth.FakeOAuthRedirectUrlProvider
import io.element.android.libraries.matrix.test.core.aBuildMeta
import org.junit.Test
import java.net.URI

class TelementOAuthConfigurationTest {
    private val configuration = OAuthConfigurationProvider(
        buildMeta = aBuildMeta(),
        oAuthRedirectUrlProvider = FakeOAuthRedirectUrlProvider(),
    ).get()

    @Test
    fun `registers Telement's site as the client URI, without a path`() {
        assertThat(configuration.clientUri).isEqualTo("https://telement.hloth.dev")
    }

    @Test
    fun `uses a client URI whose host reversed is Telement's URL scheme`() {
        val host = URI(configuration.clientUri).host
        assertThat(host.split('.').reversed().joinToString(".")).isEqualTo("dev.hloth.telement")
    }

    @Test
    fun `hosts the logo on the client URI's host`() {
        assertThat(configuration.logoUri).isEqualTo("https://telement.hloth.dev/logo.png")
        assertThat(configuration.logoUri?.let { URI(it).host }).isEqualTo(URI(configuration.clientUri).host)
    }

    @Test
    fun `does not fall back to Element's terms or privacy links`() {
        assertThat(configuration.tosUri).isNull()
        assertThat(configuration.policyUri).isNull()
    }

    @Test
    fun `registers dynamically with every issuer`() {
        assertThat(configuration.staticRegistrations).isEmpty()
    }
}
