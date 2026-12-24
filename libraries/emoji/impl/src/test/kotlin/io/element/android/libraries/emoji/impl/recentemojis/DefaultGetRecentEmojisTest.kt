/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.emoji.impl.recentemojis

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.accountdata.test.FakeGlobalAccountData
import dev.hloth.telement.libraries.wire.WireKeys
import io.element.android.libraries.emoji.impl.telement.FIRE
import io.element.android.libraries.emoji.impl.telement.HEART
import io.element.android.libraries.emoji.impl.telement.RecentEmojiStore
import io.element.android.libraries.emoji.impl.telement.aPickerWithFewEmoji
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultGetRecentEmojisTest {
    // Telement: the history is the one of Element Web (TL-DAT-017)
    @Test
    fun `invoke - the most used first, and only those of the picker`() = runTest {
        val accountData = FakeGlobalAccountData(
            WireKeys.RECENT_EMOJI to """{"recent_emoji":[{"emoji":"$FIRE","total":1},{"emoji":"$HEART","total":2},{"emoji":"Custom reaction","total":3}]}""",
        )
        val getRecentEmojis = DefaultGetRecentEmojis(
            recentEmojiStore = RecentEmojiStore(accountData, aPickerWithFewEmoji()),
            dispatchers = testCoroutineDispatchers(),
        )

        assertThat(getRecentEmojis()).isEqualTo(Result.success(persistentListOf(HEART, FIRE)))
    }
}
