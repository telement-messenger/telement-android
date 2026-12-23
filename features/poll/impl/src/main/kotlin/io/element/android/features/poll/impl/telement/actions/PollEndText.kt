/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.poll.impl.telement.actions

import android.icu.text.ListFormatter
import android.os.Build
import dev.hloth.telement.libraries.uistrings.TelementStrings
import io.element.android.libraries.matrix.api.timeline.item.event.PollContent
import io.element.android.services.toolbox.api.strings.StringProvider

/**
 * The text of the event that ends a poll, for apps without polls (TL-ROM-021): its top answer, or all of them in a tie. It names
 * none for a [poll] whose votes may not all be loaded, null here, as it can't be corrected once sent.
 */
internal fun StringProvider.pollEndText(poll: PollContent?): String {
    if (poll == null) return getString(TelementStrings.telement_poll_end_message_votes_unknown)
    val topAnswers = poll.topAnswers()
    return if (topAnswers.isEmpty()) {
        getString(TelementStrings.telement_poll_end_message_no_votes)
    } else {
        getString(TelementStrings.telement_poll_end_message, topAnswers.joinAsList())
    }
}

private fun PollContent.topAnswers(): List<String> {
    val votesPerAnswer = answers.associateWith { votes[it.id].orEmpty().size }
    val mostVotes = votesPerAnswer.values.maxOrNull() ?: 0
    return if (mostVotes == 0) emptyList() else votesPerAnswer.filterValues { it == mostVotes }.keys.map { it.text }
}

private fun List<String>.joinAsList(): String {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ListFormatter.getInstance().format(this) else joinToString()
}
