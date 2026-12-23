/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.api

import io.element.android.libraries.pushproviders.api.telement.ReceivedPush

/**
 * Entry point for the pushes coming from any provider, which resolves them into notifications.
 */
interface PushHandler {
    /**
     * Handle a push received from the provider.
     *
     * @param pushData the data of the push, containing the client secret and the push content.
     * @param providerInfo an identifier of the provider that sent the push, for logging and debugging purposes.
     * @return `true` if the push was handled successfully and is now enqueued for processing, false otherwise.
     */
    suspend fun handle(
        pushData: PushData,
        providerInfo: String,
    ): Boolean

    /**
     * Handle a push that says only how many chats are unread: the notifications of what the user read on another device close.
     *
     * @param counts what the push says.
     * @param providerInfo an identifier of the provider that sent the push, for logging and debugging purposes.
     */
    suspend fun handleCounts(counts: ReceivedPush.Counts, providerInfo: String) // Telement: TL-NTF-016

    /**
     * Handle an invalid push received from the provider, which is recorded in the push history so it can be diagnosed.
     *
     * @param providerInfo an identifier of the provider that sent the push, for logging and debugging purposes.
     * @param data the raw payload that could not be understood.
     */
    suspend fun handleInvalid(
        providerInfo: String,
        data: String,
    )
}
