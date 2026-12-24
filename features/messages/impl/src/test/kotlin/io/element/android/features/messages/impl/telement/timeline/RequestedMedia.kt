/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.timeline

import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import io.element.android.libraries.matrixmedia.api.MediaRequestData
import org.robolectric.RuntimeEnvironment

/** Stands in for the app's image loader: loads nothing and remembers what the views asked for. */
@OptIn(DelicateCoilApi::class)
internal class RequestedMedia {
    private val requestedUrls = mutableSetOf<String>()

    val urls: Set<String> get() = requestedUrls.toSet()

    init {
        val interceptor = Interceptor { chain ->
            (chain.request.data as? MediaRequestData)?.source?.let { requestedUrls += it.safeUrl }
            ErrorResult(image = null, request = chain.request, throwable = IllegalStateException("Nothing is loaded in tests"))
        }
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(RuntimeEnvironment.getApplication()).components { add(interceptor) }.build())
    }
}
