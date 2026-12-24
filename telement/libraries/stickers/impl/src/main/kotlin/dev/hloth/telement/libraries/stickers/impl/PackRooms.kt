/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.stickers.impl

import dev.hloth.telement.libraries.wire.ImagePackContent
import dev.hloth.telement.libraries.wire.SpaceParent
import dev.hloth.telement.libraries.wire.parseJsonObject
import dev.zacsweers.metro.Inject
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.MatrixPatterns
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.room.StateEventType
import io.element.android.libraries.matrix.api.telement.room.RawStateEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.jvm.optionals.getOrNull

/** As the spec asks apps to limit how far up they look for packs. */
private const val MAX_SPACE_DEPTH = 3

/** A room can name any number of canonical spaces, and each one that is looked at costs a subscription. */
private const val MAX_CANONICAL_SPACES = 20

/** A room the user is in, with the state events of its packs. */
class PackRoom(
    val roomId: RoomId,
    val name: String?,
    val avatarUrl: String?,
    private val packEvents: List<RawStateEvent>,
) {
    /** Read only when they are asked for, as others can fill a room with packs. */
    private val packs = packEvents.associate { event -> event.stateKey to lazy { parseJsonObject(event.contentJson)?.let(ImagePackContent::read) } }

    /** Null for a pack that isn't there or was deleted. */
    fun pack(stateKey: String): ImagePackContent? = packs[stateKey]?.value

    /** The packs' state keys in their order, as long as the packs have no more than [maxSize] characters of JSON together. */
    fun stateKeys(maxSize: Int): List<String> {
        var size = 0
        return packEvents
            .sortedBy { it.stateKey }
            .takeWhile { event ->
                size += event.contentJson.length
                size <= maxSize
            }
            .map { it.stateKey }
    }

    /** With the packs' other events, under MSC2545's name. */
    fun withUnstablePacks(unstableEvents: List<RawStateEvent>) = PackRoom(
        roomId = roomId,
        name = name,
        avatarUrl = avatarUrl,
        packEvents = newestPackEvents(stable = packEvents, unstable = unstableEvents),
    )
}

/** Follows the rooms and spaces that hold sticker packs. */
@OptIn(ExperimentalCoroutinesApi::class)
@Inject
class PackRooms(
    private val matrixClient: MatrixClient,
    private val unstablePacks: UnstablePacks,
) {
    /** The rooms by their ID. A room the user isn't in is null, as its state can't be read. */
    fun observe(roomIds: Set<RoomId>): Flow<Map<RoomId, PackRoom?>> {
        if (roomIds.isEmpty()) return flowOf(emptyMap())
        return combine(roomIds.map { roomId -> observe(roomId).map { room -> roomId to room } }) { rooms -> rooms.toMap() }
            .flatMapLatest { rooms ->
                unstablePacks.observe(rooms.filterValues { it != null }.keys).map { unstableEvents ->
                    rooms.mapValues { (roomId, room) -> room?.withUnstablePacks(unstableEvents[roomId].orEmpty()) }
                }
            }
    }

    /** The canonical space of a room, that one's, and so on, as far as the user is in them. Each once. */
    fun canonicalSpaces(roomId: RoomId): Flow<List<RoomId>> = canonicalSpaces(roomId, seen = setOf(roomId))

    /** When the room was created, in milliseconds. 0 when that isn't known. */
    suspend fun creationTime(roomId: RoomId): Long {
        return stateEvents(roomId, StateEventType.RoomCreate).first().firstOrNull { it.stateKey.isEmpty() }?.timestamp ?: 0
    }

    private fun observe(roomId: RoomId): Flow<PackRoom?> {
        return joinedRoomInfo(roomId)
            .distinctUntilChangedBy { info -> info?.let { it.name to it.avatarUrl } }
            .flatMapLatest { info ->
                if (info == null) {
                    flowOf(null)
                } else {
                    stateEvents(roomId, StateEventType.RoomImagePack).map { events ->
                        PackRoom(roomId = roomId, name = info.name, avatarUrl = info.avatarUrl, packEvents = events)
                    }
                }
            }
    }

    private fun canonicalSpaces(roomId: RoomId, seen: Set<RoomId>): Flow<List<RoomId>> {
        return canonicalSpace(roomId).flatMapLatest { space ->
            when {
                space == null || space in seen -> flowOf(emptyList())
                seen.size == MAX_SPACE_DEPTH -> flowOf(listOf(space))
                else -> canonicalSpaces(space, seen + space).map { spaces -> listOf(space) + spaces }
            }
        }
    }

    /** Of several canonical spaces the lowest ID counts, among those the user is in. */
    private fun canonicalSpace(roomId: RoomId): Flow<RoomId?> {
        return isJoined(roomId)
            .flatMapLatest { isJoined -> if (isJoined) stateEvents(roomId, StateEventType.SpaceParent) else flowOf(emptyList()) }
            .map { events ->
                events
                    .filter { MatrixPatterns.isRoomId(it.stateKey) && SpaceParent.isCanonical(it.contentJson) }
                    .map { it.stateKey }
                    .sorted()
                    .take(MAX_CANONICAL_SPACES)
            }
            .distinctUntilChanged()
            .flatMapLatest { spaces -> firstJoined(spaces.map(::RoomId)) }
            .distinctUntilChanged()
    }

    private fun firstJoined(roomIds: List<RoomId>): Flow<RoomId?> {
        if (roomIds.isEmpty()) return flowOf(null)
        return combine(roomIds.map { roomId -> isJoined(roomId).map { isJoined -> roomId.takeIf { isJoined } } }) { joined ->
            joined.firstNotNullOfOrNull { it }
        }
    }

    private fun isJoined(roomId: RoomId): Flow<Boolean> = joinedRoomInfo(roomId).map { it != null }.distinctUntilChanged()

    private fun joinedRoomInfo(roomId: RoomId): Flow<RoomInfo?> {
        return matrixClient.getRoomInfoFlow(roomId).map { info ->
            info.getOrNull()?.takeIf { it.currentUserMembership == CurrentUserMembership.JOINED }
        }
    }

    private fun stateEvents(roomId: RoomId, type: StateEventType): Flow<List<RawStateEvent>> = flow {
        // A room that comes after the listener has left would be lost, and stay open
        val room = withContext(NonCancellable) { matrixClient.getRoom(roomId) }
        if (room == null) {
            emit(emptyList())
        } else {
            room.use { emitAll(it.rawStateEvents(type)) }
        }
    }
}

/**
 * Of a pack's two events the newer one, as an app that knows only one name changes only that. The [stable] one is taken when both are as
 * old, as Telement writes them. A newer deleted one deletes the pack.
 */
internal fun newestPackEvents(stable: List<RawStateEvent>, unstable: List<RawStateEvent>): List<RawStateEvent> {
    return (stable + unstable).groupBy { it.stateKey }.values.map { events -> events.maxBy { it.timestamp ?: 0 } }
}
