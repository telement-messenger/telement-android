/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.viewer.telement

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.media.aMediaSource
import io.element.android.libraries.matrix.ui.media.contentvalidation.NoopContentValidationState
import io.element.android.libraries.mediaviewer.api.MediaViewerEntryPoint
import io.element.android.libraries.mediaviewer.api.aPdfMediaInfo
import io.element.android.libraries.mediaviewer.impl.details.MediaBottomSheetState
import io.element.android.libraries.mediaviewer.impl.model.MediaItem
import io.element.android.libraries.mediaviewer.impl.viewer.MediaViewerEvent
import io.element.android.libraries.mediaviewer.impl.viewer.aMediaViewerPageData
import io.element.android.libraries.mediaviewer.impl.viewer.createMediaViewerEntryPointParams
import io.element.android.libraries.mediaviewer.impl.viewer.createMediaViewerPresenter
import io.element.android.libraries.mediaviewer.test.FakeLocalMediaFactory
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.test
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class StickerFileViewerTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    private val localMediaFactory = FakeLocalMediaFactory(mockk<Uri>("localMediaUri"))

    @Test
    fun `a sticker shown as a file is the viewer's only page`() {
        val data = stickerFileDataSource(aStickerFileParams(), NoopContentValidationState()).getLastData().dataOrNull()
        assertThat(data?.imageAndVideoItems).isEmpty()
        val item = data?.fileItems?.single() as MediaItem.File
        assertThat(item.eventId).isEqualTo(AN_EVENT_ID)
    }

    @Test
    fun `a sticker shown as a file offers no forward`() = runTest {
        val presenter = createMediaViewerPresenter(
            localMediaFactory = localMediaFactory,
            inputs = createMediaViewerEntryPointParams().copy(isSticker = true),
        )
        presenter.test {
            val initialState = awaitItem()
            initialState.eventSink(MediaViewerEvent.OpenInfo(aMediaViewerPageData()))
            skipItems(1)
            val details = awaitItem().mediaBottomSheetState as MediaBottomSheetState.Details
            assertThat(details.canForward).isFalse()
        }
    }

    @Test
    fun `other files offer forward`() = runTest {
        val presenter = createMediaViewerPresenter(
            localMediaFactory = localMediaFactory,
            inputs = createMediaViewerEntryPointParams(),
        )
        presenter.test {
            val initialState = awaitItem()
            initialState.eventSink(MediaViewerEvent.OpenInfo(aMediaViewerPageData()))
            skipItems(1)
            val details = awaitItem().mediaBottomSheetState as MediaBottomSheetState.Details
            assertThat(details.canForward).isTrue()
        }
    }

    private fun aStickerFileParams() = MediaViewerEntryPoint.Params.RoomMedia(
        mode = MediaViewerEntryPoint.MediaViewerMode.TimelineFilesAndAudios(Timeline.Mode.Live),
        eventId = AN_EVENT_ID,
        mediaInfo = aPdfMediaInfo(),
        mediaSource = aMediaSource(),
        thumbnailSource = null,
        blurHash = null,
        isSticker = true,
    )
}
