/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.emoji.impl.telement

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.emoji.api.telement.emojiKey
import kotlinx.coroutines.test.runTest
import org.junit.Test

class PickerFormsTest {
    @Test
    fun `an emoji has the picker's form, whichever one was sent`() = runTest {
        val pickerForms = aPickerWithFewEmoji().getStore().pickerForms()

        assertThat(pickerForms[emojiKey(BARE_HEART)]).isEqualTo(HEART)
        assertThat(pickerForms[emojiKey(HEART)]).isEqualTo(HEART)
        assertThat(pickerForms[emojiKey(BARE_THUMBS_UP)]).isEqualTo(THUMBS_UP)
        assertThat(pickerForms[emojiKey(BEARDED_MAN.dropLast(1))]).isEqualTo(BEARDED_MAN)
    }

    @Test
    fun `a skin tone stays`() = runTest {
        val pickerForms = aPickerWithFewEmoji().getStore().pickerForms()

        assertThat(pickerForms[emojiKey(DARK_THUMBS_UP)]).isEqualTo(DARK_THUMBS_UP)
    }

    @Test
    fun `the picker has no form of another reaction`() = runTest {
        assertThat(aPickerWithFewEmoji().getStore().pickerForms()[emojiKey("mxc://example.org/emoji")]).isNull()
    }
}
