/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.roomlist

import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter.Companion.all
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.impl.telement.room.ImagePackRoomTypes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import org.matrix.rustcomponents.sdk.RoomListLoadingState
import org.matrix.rustcomponents.sdk.RoomListService
import kotlin.coroutines.CoroutineContext
import org.matrix.rustcomponents.sdk.RoomList as InnerRoomList

internal class RoomListFactory(
    private val innerRoomListService: RoomListService,
    imagePackRoomTypes: ImagePackRoomTypes,
) {
    private val roomSummaryFactory: RoomSummaryFactory = RoomSummaryFactory(imagePackRoomTypes)

    /**
     * Creates a room list that can be used to load more rooms and filter them dynamically.
     */
    fun createRoomList(
        pageSize: Int,
        coroutineContext: CoroutineContext,
        coroutineScope: CoroutineScope,
        initialFilter: RoomListFilter = all(),
        innerProvider: suspend () -> InnerRoomList
    ): RustDynamicRoomList {
        val loadingStateFlow: MutableStateFlow<RoomList.LoadingState> = MutableStateFlow(RoomList.LoadingState.NotLoaded)
        val summariesFlow = MutableSharedFlow<List<RoomSummary>>(replay = 1, extraBufferCapacity = 1)
        // Telement: no performance transactions or error reporting (TL-DAT-015, TL-FND-016)
        val processor = RoomSummaryListProcessor(summariesFlow, innerRoomListService, coroutineContext, roomSummaryFactory)
        // Image pack rooms are left out only here, as the SDK's updates address the rooms of its own list by index (TL-LST-023)
        val chatSummariesFlow = summariesFlow
            .map { summaries -> summaries.filterNot { it.info.isImagePackRoom } }
            .shareIn(coroutineScope + coroutineContext, SharingStarted.Eagerly, replay = 1)
        val imagePackRoomsFlow = summariesFlow
            .map { summaries -> summaries.filter { it.info.isImagePackRoom } }
            .distinctUntilChanged()
        var innerRoomList: InnerRoomList? = null
        val dynamicRoomList = RustDynamicRoomList(
            summaries = chatSummariesFlow,
            imagePackRooms = imagePackRoomsFlow,
            loadingState = loadingStateFlow,
            processor = processor,
            pageSize = pageSize,
            initialFilter = initialFilter,
        )

        coroutineScope.launch(coroutineContext) {
            innerRoomList = innerProvider()
            innerRoomList.let { innerRoomList ->
                innerRoomList.entriesFlow(
                    pageSize = pageSize,
                    initialFilterKind = RoomListFilterMapper.toRustFilter(initialFilter),
                    onControllerCreated = { controller ->
                        dynamicRoomList.onControllerCreated(controller, initialFilter)
                    },
                    onControllerDestroyed = { controller ->
                        dynamicRoomList.onControllerDestroyed(controller)
                    },
                ).onEach { update ->
                    processor.postUpdate(update)
                }.launchIn(this)

                innerRoomList.loadingStateFlow()
                    .combine(imagePackRoomsFlow.onStart { emit(emptyList()) }) { state, imagePackRooms ->
                        state.toLoadingState(imagePackRoomCount = imagePackRooms.size)
                    }
                    .onEach {
                        loadingStateFlow.value = it
                    }
                    .launchIn(this)
            }
        }.invokeOnCompletion {
            innerRoomList?.destroy()
        }
        return dynamicRoomList
    }
}

private fun RoomListLoadingState.toLoadingState(imagePackRoomCount: Int): RoomList.LoadingState {
    return when (this) {
        is RoomListLoadingState.Loaded -> RoomList.LoadingState.Loaded(
            numberOfRooms = ((maximumNumberOfRooms?.toInt() ?: 0) - imagePackRoomCount).coerceAtLeast(0)
        )
        RoomListLoadingState.NotLoaded -> RoomList.LoadingState.NotLoaded
    }
}
