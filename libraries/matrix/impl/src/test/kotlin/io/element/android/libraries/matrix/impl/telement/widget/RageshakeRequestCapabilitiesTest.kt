/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.widget

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.matrix.rustcomponents.sdk.WidgetCapabilities
import org.matrix.rustcomponents.sdk.WidgetEventFilter

class RageshakeRequestCapabilitiesTest {
    private val rageshakeRequest = WidgetEventFilter.MessageLikeWithType(RAGESHAKE_REQUEST_EVENT_TYPE)
    private val encryptionKeys = WidgetEventFilter.MessageLikeWithType("io.element.call.encryption_keys")
    private val callMember = WidgetEventFilter.StateWithType("org.matrix.msc3401.call.member")
    private val toDeviceKeys = WidgetEventFilter.ToDevice("io.element.call.encryption_keys")

    @Test
    fun `refuses to exchange bug report requests without asking the user`() {
        val capabilities = aWidgetCapabilities(
            read = listOf(callMember, rageshakeRequest, encryptionKeys, toDeviceKeys),
            send = listOf(rageshakeRequest, encryptionKeys, toDeviceKeys),
        )

        val result = capabilities.withoutRageshakeRequests()

        assertThat(result).isEqualTo(
            aWidgetCapabilities(
                read = listOf(callMember, encryptionKeys, toDeviceKeys),
                send = listOf(encryptionKeys, toDeviceKeys),
            )
        )
    }

    @Test
    fun `leaves capabilities without bug report requests as they are`() {
        val capabilities = aWidgetCapabilities(
            read = listOf(callMember, encryptionKeys),
            send = listOf(encryptionKeys),
        )

        assertThat(capabilities.withoutRageshakeRequests()).isEqualTo(capabilities)
    }

    private fun aWidgetCapabilities(
        read: List<WidgetEventFilter>,
        send: List<WidgetEventFilter>,
    ) = WidgetCapabilities(
        read = read,
        send = send,
        requiresClient = true,
        updateDelayedEvent = true,
        sendDelayedEvent = true,
        downloadFiles = false,
        rtcTransports = true,
        rtcLivekitGetToken = true,
        rtcLivekitDelegateDelayedLeave = false,
        sendStickyEvent = true,
        receiveStickyEvent = false,
    )
}
