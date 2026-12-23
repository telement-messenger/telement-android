/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.poll.impl.telement.create

import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.byValue
import androidx.compose.foundation.text.input.maxLengthTrim

/** Cuts the text at [maxLength] without leaving half of an emoji, which the SDK can't send (TL-ROM-021). */
internal fun InputTransformation.trimToLength(maxLength: Int): InputTransformation {
    return maxLengthTrim(maxLength).byValue { _, proposed -> proposed.withoutLoneSurrogates() }
}

private fun CharSequence.withoutLoneSurrogates(): CharSequence = filterIndexed { index, char ->
    when {
        char.isHighSurrogate() -> getOrNull(index + 1)?.isLowSurrogate() == true
        char.isLowSurrogate() -> getOrNull(index - 1)?.isHighSurrogate() == true
        else -> true
    }
}
