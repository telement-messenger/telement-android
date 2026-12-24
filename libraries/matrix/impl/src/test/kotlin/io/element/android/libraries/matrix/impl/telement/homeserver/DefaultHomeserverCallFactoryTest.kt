/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.homeserver

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.network.interceptors.UserAgentInterceptor
import io.element.android.libraries.network.useragent.SimpleUserAgentProvider
import org.junit.Test
import org.matrix.rustcomponents.sdk.HttpSettings
import java.net.InetSocketAddress
import java.net.Proxy

class DefaultHomeserverCallFactoryTest {
    private val userAgentInterceptor = UserAgentInterceptor(SimpleUserAgentProvider())

    @Test
    fun `nothing logs the token or takes it to another server, and every request ends`() {
        val httpClient = createHttpClient(proxy = null)

        assertThat(httpClient.interceptors).containsExactly(userAgentInterceptor)
        assertThat(httpClient.networkInterceptors).isEmpty()
        assertThat(httpClient.followRedirects).isFalse()
        assertThat(httpClient.cache).isNull()
        assertThat(httpClient.callTimeoutMillis).isGreaterThan(0)
    }

    @Test
    fun `the requests go the Rust SDK's way, through the device's global proxy alone`() {
        assertThat(createHttpClient(proxy = null).proxy).isEqualTo(Proxy.NO_PROXY)

        val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("proxy.example.org", 8080))
        assertThat(createHttpClient(proxy = "proxy.example.org:8080").proxy).isEqualTo(proxy)
        assertThat(createHttpClient(proxy = "http://proxy.example.org:8080").proxy).isEqualTo(proxy)
    }

    private fun createHttpClient(proxy: String?) = DefaultHomeserverCallFactory(
        userAgentInterceptor = userAgentInterceptor,
        httpSettings = HttpSettings(proxy = proxy),
    ).httpClient
}
