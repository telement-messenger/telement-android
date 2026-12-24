/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.notificationsettings.telement

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoice
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoiceStore
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.media.MediaPreviewService
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Inject
class RoomMediaPreviewPresenter(
    private val room: JoinedRoom,
    private val roomMediaChoiceStore: RoomMediaChoiceStore,
    private val mediaPreviewService: MediaPreviewService,
    private val snackbarDispatcher: SnackbarDispatcher,
    @SessionCoroutineScope
    private val sessionCoroutineScope: CoroutineScope,
) : Presenter<RoomMediaPreviewState> {
    @Composable
    override fun present(): RoomMediaPreviewState {
        val choice by remember { roomMediaChoiceStore.observe(room.roomId) }.collectAsState(RoomMediaChoice.Unknown)
        val accountConfig by mediaPreviewService.mediaPreviewConfigFlow.collectAsState()

        fun handleEvent(event: RoomMediaPreviewEvent) {
            when (event) {
                // In the session's scope, so that a failure is told also when the screen was left meanwhile
                is RoomMediaPreviewEvent.SetChoice -> sessionCoroutineScope.launch {
                    roomMediaChoiceStore.set(room.roomId, event.value).onFailure {
                        snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_something_went_wrong_message))
                    }
                }
            }
        }

        return RoomMediaPreviewState(
            choice = choice,
            accountValue = accountConfig.mediaPreviewValue,
            eventSink = ::handleEvent,
        )
    }
}
