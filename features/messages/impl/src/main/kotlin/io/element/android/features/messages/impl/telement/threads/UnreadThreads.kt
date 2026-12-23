/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telement.threads

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.zacsweers.metro.Inject
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.room.threads.ThreadListItem
import io.element.android.libraries.matrix.api.room.threads.ThreadListItemEvent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.PollContent
import io.element.android.libraries.matrix.api.timeline.item.event.StickerContent
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlin.time.Duration.Companion.seconds

/**
 * Which of the chat's loaded threads have messages the user hasn't read (TL-ROM-004). The SDK keeps its counts per thread to
 * itself, so this goes by the user's read receipts, and leaves a thread unmarked whenever they leave a doubt.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Inject
class UnreadThreads(
    private val room: JoinedRoom,
    private val sessionStore: SessionStore,
) {
    /** The unread threads, looked for only while the screen is in front. */
    @Composable
    fun collectAsState(isEnabled: Boolean = true): State<ImmutableSet<ThreadId>> {
        val isResumed = remember { MutableStateFlow(false) }
        LifecycleResumeEffect(isResumed) {
            isResumed.value = true
            onPauseOrDispose { isResumed.value = false }
        }
        return produceState<ImmutableSet<ThreadId>>(persistentSetOf(), isEnabled) {
            isResumed
                .flatMapLatest { if (it && isEnabled) observe() else emptyFlow() }
                .collect { value = it }
        }
    }

    /**
     * A thread is marked only once it is still unread [CHECK_INTERVAL] later: the receipt of a thread that was just read here,
     * or read elsewhere before the chat was opened, comes with the sync. Nothing tells when one comes, so the threads found
     * unread are checked again until they are read. This reads only what is stored on the device.
     */
    fun observe(): Flow<ImmutableSet<ThreadId>> = flow<ImmutableSet<ThreadId>> {
        val signedInAt = sessionStore.getSession(room.sessionId.value)?.loginTimestamp?.time ?: return@flow
        var marked = emptySet<ThreadId>()
        val threads = combine(
            room.threadsListService.subscribeToItemUpdates(),
            room.roomInfoFlow.map { it.userDefinedNotificationMode == RoomNotificationMode.MUTE }.distinctUntilChanged(),
        ) { items, isMuted -> if (isMuted) emptyList() else items }
        emitAll(
            threads.transformLatest { items ->
                var unread = items.filter { it.isUnread(signedInAt) }
                marked = marked intersect unread.ids()
                emit(marked.toImmutableSet())
                while (unread.isNotEmpty()) {
                    delay(CHECK_INTERVAL)
                    unread = unread.filter { it.isUnread(signedInAt) }
                    marked = unread.ids()
                    emit(marked.toImmutableSet())
                }
            }
        )
    }.distinctUntilChanged()

    /**
     * Whether the thread's latest message is from someone else, came after signing in here, and has no receipt on it or sent
     * after it. This device may not have the receipts of what was read before it signed in.
     */
    private suspend fun ThreadListItem.isUnread(signedInAt: Long): Boolean {
        val latest = latestEvent?.takeIf { !it.isOwn && it.isMessage() && it.timestamp > signedInAt } ?: return false
        val receipts = room.getOwnReadReceipts(threadId).getOrNull() ?: return false
        return receipts.none { receipt ->
            val receiptTimestamp = receipt.timestamp
            receipt.eventId == latest.eventId || receiptTimestamp == null || receiptTimestamp >= latest.timestamp
        }
    }

    /** Desktop counts no deleted, hidden or undecrypted events, and none that are calls, live locations or changes to the room. */
    private fun ThreadListItemEvent.isMessage() = content is MessageContent || content is StickerContent || content is PollContent

    private fun List<ThreadListItem>.ids() = map { it.threadId }.toSet()

    companion object {
        val CHECK_INTERVAL = 3.seconds
    }
}
