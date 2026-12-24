/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushstore.impl.telement

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.pushstore.impl.clientsecret.DefaultPushClientSecretFactory
import org.junit.Test

class ClientSecretFormatTest {
    @Test
    fun `Telement's push gateway takes a client secret, or it would have the homeserver delete the pusher (TL-NTF-016)`() {
        assertThat(DefaultPushClientSecretFactory().create()).matches("[A-Za-z0-9_-]{1,64}")
    }
}
