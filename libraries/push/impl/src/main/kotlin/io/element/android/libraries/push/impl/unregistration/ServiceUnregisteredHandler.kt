/*
 * Copyright (c) 2025 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.unregistration

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.appconfig.NotificationConfig
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.push.impl.notifications.NotificationDisplayer
import io.element.android.libraries.push.impl.notifications.factories.NotificationAccountParams
import io.element.android.libraries.push.impl.notifications.factories.NotificationCreator
import io.element.android.libraries.sessionstorage.api.SessionStore

interface ServiceUnregisteredHandler {
    suspend fun handle(userId: UserId)
}

@ContributesBinding(AppScope::class)
class DefaultServiceUnregisteredHandler(
    private val notificationCreator: NotificationCreator,
    private val notificationDisplayer: NotificationDisplayer,
    private val sessionStore: SessionStore,
) : ServiceUnregisteredHandler {
    override suspend fun handle(userId: UserId) {
        val color = NotificationConfig.NOTIFICATION_ACCENT_COLOR // Telement: no brand color from a homeserver (TL-FND-002)
        val hasMultipleAccounts = sessionStore.numberOfSessions() > 1
        val notification = notificationCreator.createUnregistrationNotification(
            NotificationAccountParams(
                user = MatrixUser(userId),
                color = color,
                showSessionId = hasMultipleAccounts,
            )
        )
        notificationDisplayer.displayUnregistrationNotification(notification)
    }
}
