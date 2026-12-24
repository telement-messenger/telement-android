/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.notificationsettings.telement

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoice
import dev.hloth.telement.libraries.mediavisibility.test.FakeRoomMediaChoiceStore
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.matrix.api.media.MediaPreviewConfig
import io.element.android.libraries.matrix.api.media.MediaPreviewValue
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.media.FakeMediaPreviewService
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RoomMediaPreviewPresenterTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    private val accountConfig = MutableStateFlow(MediaPreviewConfig.DEFAULT)
    private val snackbarDispatcher = SnackbarDispatcher()

    @Test
    fun `present - the choice is unknown until the homeserver answers`() = runTest {
        val store = FakeRoomMediaChoiceStore(defaultChoice = RoomMediaChoice.Unknown)
        createPresenter(store).test {
            assertThat(awaitItem().choice).isEqualTo(RoomMediaChoice.Unknown)
            store.givenChoice(A_ROOM_ID, RoomMediaChoice.Own(MediaPreviewValue.Private))
            assertThat(awaitItem().choice).isEqualTo(RoomMediaChoice.Own(MediaPreviewValue.Private))
        }
    }

    @Test
    fun `present - the account's choice changes while the screen is open`() = runTest {
        createPresenter(FakeRoomMediaChoiceStore()).test {
            assertThat(consumeItemsUntilPredicate { it.choice == RoomMediaChoice.SameAsAccount }.last().accountValue).isEqualTo(MediaPreviewValue.On)
            accountConfig.value = MediaPreviewConfig(mediaPreviewValue = MediaPreviewValue.Off, hideInviteAvatar = false)
            assertThat(awaitItem().accountValue).isEqualTo(MediaPreviewValue.Off)
        }
    }

    @Test
    fun `present - a choice is selected at once and written`() = runTest {
        val written = mutableListOf<MediaPreviewValue?>()
        val store = FakeRoomMediaChoiceStore(
            onSet = { _, value ->
                written += value
                awaitCancellation()
            }
        )
        createPresenter(store).test {
            val state = consumeItemsUntilPredicate { it.choice == RoomMediaChoice.SameAsAccount }.last()
            state.eventSink(RoomMediaPreviewEvent.SetChoice(MediaPreviewValue.Off))
            assertThat(awaitItem().choice).isEqualTo(RoomMediaChoice.Own(MediaPreviewValue.Off))
            assertThat(written).containsExactly(MediaPreviewValue.Off)
        }
    }

    @Test
    fun `present - a choice that can't be written goes back, with a message also after the screen closed`() = runTest {
        val answer = CompletableDeferred<Result<Unit>>()
        val store = FakeRoomMediaChoiceStore(onSet = { _, _ -> answer.await() })
        store.givenChoice(A_ROOM_ID, RoomMediaChoice.Own(MediaPreviewValue.On))
        createPresenter(store).test {
            val state = consumeItemsUntilPredicate { it.choice == RoomMediaChoice.Own(MediaPreviewValue.On) }.last()
            state.eventSink(RoomMediaPreviewEvent.SetChoice(null))
            assertThat(awaitItem().choice).isEqualTo(RoomMediaChoice.SameAsAccount)
        }
        assertThat(snackbarDispatcher.snackbarMessage.first()).isNull()

        answer.complete(Result.failure(IllegalStateException("Offline")))
        runCurrent()

        assertThat(store.lastKnown(A_ROOM_ID)).isEqualTo(RoomMediaChoice.Own(MediaPreviewValue.On))
        assertThat(snackbarDispatcher.snackbarMessage.first()?.messageResId).isEqualTo(CommonStrings.common_something_went_wrong_message)
    }

    private fun TestScope.createPresenter(store: FakeRoomMediaChoiceStore) = RoomMediaPreviewPresenter(
        room = FakeJoinedRoom(),
        roomMediaChoiceStore = store,
        mediaPreviewService = FakeMediaPreviewService(mediaPreviewConfigFlow = accountConfig),
        snackbarDispatcher = snackbarDispatcher,
        sessionCoroutineScope = backgroundScope,
    )
}
