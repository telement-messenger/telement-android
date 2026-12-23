/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import androidx.core.app.NotificationCompat.MessagingStyle
import androidx.core.app.Person
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_TIMESTAMP
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.A_USER_NAME_2
import io.element.android.libraries.push.impl.notifications.factories.DefaultNotificationCreator

fun aShownMessage(
    text: String,
    eventId: EventId? = AN_EVENT_ID,
    timestamp: Long = A_TIMESTAMP,
    isOwn: Boolean = false,
): MessagingStyle.Message {
    val sender = Person.Builder().setName(A_USER_NAME_2).setKey(A_USER_ID_2.value).build()
    return MessagingStyle.Message(text, timestamp, sender.takeIf { !isOwn }).also {
        it.extras.putString(DefaultNotificationCreator.MESSAGE_EVENT_ID, eventId?.value)
    }
}
