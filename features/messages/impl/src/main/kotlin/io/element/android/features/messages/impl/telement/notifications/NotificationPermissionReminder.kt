/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Inject
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.SendQueueUpdate
import io.element.android.libraries.permissions.api.PermissionStateProvider
import io.element.android.libraries.permissions.api.PermissionsEvent
import io.element.android.libraries.permissions.api.PermissionsPresenter
import io.element.android.libraries.permissions.api.PermissionsStore
import io.element.android.libraries.push.api.telement.SharedNotificationSwitch
import io.element.android.services.toolbox.api.sdk.BuildVersionSdkIntProvider
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.first

@SuppressLint("InlinedApi")
private const val PERMISSION = Manifest.permission.POST_NOTIFICATIONS

/**
 * Asks once more for the permission to notify when the user has put it off after signing in and then sends a message to others, as they
 * may want to hear of the answer (TL-NTF-001). It asks only once per device, whichever account the message is from, and never when the
 * user turned notifications off in the app, or took the permission back in Android's settings after they had opened a chat with it.
 *
 * Before Android 13 there is no such permission. After two refusals Android refuses by itself, without a dialog.
 */
@Inject
class NotificationPermissionReminder(
    private val room: JoinedRoom,
    private val permissionStateProvider: PermissionStateProvider,
    private val permissionsStore: PermissionsStore,
    private val permissionsPresenterFactory: PermissionsPresenter.Factory,
    private val sharedNotificationSwitch: SharedNotificationSwitch,
    private val buildVersionSdkIntProvider: BuildVersionSdkIntProvider,
) {
    /** Waits for a message sent from the screen with the [timelineItems]. */
    @Composable
    fun Remind(timelineItems: ImmutableList<TimelineItem>) {
        if (!buildVersionSdkIntProvider.isAtLeast(Build.VERSION_CODES.TIRAMISU)) return
        val currentTimelineItems by rememberUpdatedState(timelineItems)
        var isAsking by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (!mayAsk()) return@LaunchedEffect
            room.subscribeToSendQueueUpdates().first { update ->
                update is SendQueueUpdate.SentEvent && currentTimelineItems.hasMessage(update) && room.info().activeMembersCount > 1
            }
            // Something may have changed since the chat was opened
            if (!mayAsk()) return@LaunchedEffect
            permissionsStore.setPermissionAskedAgain(PERMISSION)
            isAsking = true
        }
        if (isAsking) {
            AskForPermission()
        }
    }

    @Composable
    private fun AskForPermission() {
        val permissionsState = remember { permissionsPresenterFactory.create(PERMISSION) }.present()
        LaunchedEffect(Unit) {
            // The other request would show the app's own dialog, as the permission counts as denied once it was put off
            permissionsState.eventSink(PermissionsEvent.ForceRequestPermissions)
        }
    }

    private suspend fun mayAsk(): Boolean {
        if (permissionStateProvider.isPermissionGranted(PERMISSION)) {
            // That is an answer too, and counts when the permission is taken back later
            permissionsStore.setPermissionAskedAgain(PERMISSION)
            return false
        }
        return permissionsStore.isPermissionDenied(PERMISSION).first() &&
            !permissionsStore.isPermissionAskedAgain(PERMISSION).first() &&
            sharedNotificationSwitch.isOn.first()
    }

    /** A reaction or an edit is sent too, but is no message of its own. */
    private fun ImmutableList<TimelineItem>.hasMessage(sent: SendQueueUpdate.SentEvent): Boolean {
        return any { it is TimelineItem.Event && (it.transactionId == sent.transactionId || it.eventId == sent.eventId) }
    }
}
