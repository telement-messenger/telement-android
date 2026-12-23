/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.fixtures.fakes

import io.element.android.tests.testutils.lambda.lambdaError
import org.matrix.rustcomponents.sdk.AssetType
import org.matrix.rustcomponents.sdk.AudioInfo
import org.matrix.rustcomponents.sdk.EventTimelineItem
import org.matrix.rustcomponents.sdk.FileInfo
import org.matrix.rustcomponents.sdk.ImageInfo
import org.matrix.rustcomponents.sdk.LocationContent
import org.matrix.rustcomponents.sdk.NoHandle
import org.matrix.rustcomponents.sdk.PaginationStatusListener
import org.matrix.rustcomponents.sdk.ReceiptType
import org.matrix.rustcomponents.sdk.SendAttachmentJoinHandle
import org.matrix.rustcomponents.sdk.TaskHandle
import org.matrix.rustcomponents.sdk.Timeline
import org.matrix.rustcomponents.sdk.TimelineDiff
import org.matrix.rustcomponents.sdk.TimelineListener
import org.matrix.rustcomponents.sdk.UploadParameters
import org.matrix.rustcomponents.sdk.UploadSource
import org.matrix.rustcomponents.sdk.VideoInfo
import uniffi.matrix_sdk.PaginationStatus

class FakeFfiTimeline : Timeline(NoHandle) {
    private var listener: TimelineListener? = null
    override suspend fun addListener(listener: TimelineListener): TaskHandle {
        this.listener = listener
        return FakeFfiTaskHandle()
    }

    fun emitDiff(diff: List<TimelineDiff>) {
        listener!!.onUpdate(diff)
    }

    private var paginationStatusListener: PaginationStatusListener? = null
    override suspend fun subscribeToBackPaginationStatus(listener: PaginationStatusListener): TaskHandle {
        this.paginationStatusListener = listener
        return FakeFfiTaskHandle()
    }

    fun emitPaginationStatus(status: PaginationStatus) {
        paginationStatusListener!!.onUpdate(status)
    }

    var paginateBackwardsResult: suspend () -> Boolean = { true }
    override suspend fun paginateBackwards(numEvents: UShort): Boolean {
        return paginateBackwardsResult()
    }

    var paginateForwardsResult: suspend () -> Boolean = { true }
    override suspend fun paginateForwards(numEvents: UShort): Boolean {
        return paginateForwardsResult()
    }

    override suspend fun fetchMembers() = Unit

    // Telement: a receipt of its own for the messages outside threads (TL-LST-014), and what is sent (TL-TML-034, TL-ROM-014)
    var markAsReadResult: (ReceiptType) -> Unit = { lambdaError() }
    override suspend fun markAsRead(receiptType: ReceiptType) = markAsReadResult(receiptType)

    var eventTimelineItemResult: (String) -> EventTimelineItem = { lambdaError() }
    override suspend fun getEventTimelineItemByEventId(eventId: String): EventTimelineItem = eventTimelineItemResult(eventId)

    var sendLocationResult: (LocationContent) -> Unit = { lambdaError() }
    override suspend fun sendLocation(
        body: String,
        geoUri: String,
        description: String?,
        zoomLevel: UByte?,
        assetType: AssetType?,
        repliedToEventId: String?,
    ) = sendLocationResult(LocationContent(body, geoUri, description, zoomLevel, assetType ?: AssetType.SENDER))

    var sendAttachmentResult: (UploadParameters) -> SendAttachmentJoinHandle = { lambdaError() }
    override fun sendImage(params: UploadParameters, thumbnailSource: UploadSource?, imageInfo: ImageInfo) = sendAttachmentResult(params)
    override fun sendVideo(params: UploadParameters, thumbnailSource: UploadSource?, videoInfo: VideoInfo) = sendAttachmentResult(params)
    override fun sendAudio(params: UploadParameters, audioInfo: AudioInfo) = sendAttachmentResult(params)
    override fun sendFile(params: UploadParameters, fileInfo: FileInfo) = sendAttachmentResult(params)
    override fun sendVoiceMessage(params: UploadParameters, audioInfo: AudioInfo, waveform: List<Float>) = sendAttachmentResult(params)

    var isClosed = false
        private set

    override fun destroy() {
        isClosed = true
    }
}
