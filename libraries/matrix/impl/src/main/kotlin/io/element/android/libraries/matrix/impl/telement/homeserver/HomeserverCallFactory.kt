/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.homeserver

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.network.interceptors.UserAgentInterceptor
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.matrix.rustcomponents.sdk.HttpSettings
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

/** Makes the calls of [HomeserverApi], which carry the access token. */
fun interface HomeserverCallFactory {
    fun newCall(request: Request): Call
}

/**
 * Makes them with an HTTP client of its own. The app's shared one logs headers at the debug level, follows redirects, and goes
 * through a Wi-Fi network's proxy, which the Rust SDK doesn't.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultHomeserverCallFactory(
    private val userAgentInterceptor: UserAgentInterceptor,
    private val httpSettings: HttpSettings,
) : HomeserverCallFactory {
    internal val httpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(userAgentInterceptor)
            .followRedirects(false)
            .proxy(httpSettings.proxy.toProxy())
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            // An answer that comes byte by byte never reaches the read timeout
            .callTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    override fun newCall(request: Request): Call = httpClient.newCall(request)
}

/** The Rust SDK's proxy, which is the device's global one. The setting has it as `host:port`, or with a scheme. */
private fun String?.toProxy(): Proxy {
    if (this == null) return Proxy.NO_PROXY
    val url = (if ("://" in this) this else "http://$this").toHttpUrl()
    return Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved(url.host, url.port))
}
