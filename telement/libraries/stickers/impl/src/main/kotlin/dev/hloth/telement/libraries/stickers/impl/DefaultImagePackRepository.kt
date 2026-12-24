/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.stickers.impl

import dev.hloth.telement.libraries.accountdata.api.GlobalAccountData
import dev.hloth.telement.libraries.accountdata.api.WebSettings
import dev.hloth.telement.libraries.accountdata.api.booleanWebSetting
import dev.hloth.telement.libraries.stickers.api.EnabledPack
import dev.hloth.telement.libraries.stickers.api.ImagePack
import dev.hloth.telement.libraries.stickers.api.ImagePackId
import dev.hloth.telement.libraries.stickers.api.ImagePackRepository
import dev.hloth.telement.libraries.stickers.api.ImagePackSource
import dev.hloth.telement.libraries.wire.EnabledPacks
import dev.hloth.telement.libraries.wire.ImagePackContent
import dev.hloth.telement.libraries.wire.ImagePackReference
import dev.hloth.telement.libraries.wire.WireKeys
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.MatrixPatterns
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import java.text.Collator

/**
 * How much JSON of a room's packs is read, in characters: about 70 full packs. Anybody who may change the room's state can add packs, and
 * they would use up the phone's memory. The user's own packs and those they turned on aren't limited.
 */
private const val MAX_ROOM_PACKS_SIZE = 4 * 1024 * 1024

/** Whether the user has moved the legacy personal pack into a pack of their own, on any device. */
private val legacyPackMoved = booleanWebSetting(key = "Stickers.legacyPackMoved", default = false)

@OptIn(ExperimentalCoroutinesApi::class)
@ContributesBinding(SessionScope::class)
class DefaultImagePackRepository(
    matrixClient: MatrixClient,
    private val packRooms: PackRooms,
    accountData: GlobalAccountData,
    webSettings: WebSettings,
    dispatchers: CoroutineDispatchers,
) : ImagePackRepository {
    private val dispatcher = dispatchers.computation

    /** The enabled packs with their position, as the account data has them. */
    private val enabledPackOrders: Flow<Map<ImagePackId, String?>> = combine(
        accountData.observe(WireKeys.IMAGE_PACK_ROOMS),
        accountData.observe(WireKeys.IMAGE_PACK_ROOMS_UNSTABLE),
    ) { stable, unstable -> EnabledPacks.read(stable, unstable) }
        .distinctUntilChanged()
        .map { entries ->
            entries
                .filter { MatrixPatterns.isRoomId(it.pack.roomId) }
                .associate { ImagePackId(RoomId(it.pack.roomId), it.pack.stateKey) to it.order }
        }

    /** The image pack rooms the user created and is in. Others that a room of version 12 names as creators, after the first, don't count. */
    private val ownRoomIds: Flow<List<RoomId>> = matrixClient.roomListService.imagePackRooms
        .map { rooms ->
            rooms
                .map { it.info }
                .filter { it.currentUserMembership == CurrentUserMembership.JOINED && it.creators.firstOrNull() == matrixClient.sessionId }
                .map { it.id }
        }
        .distinctUntilChanged()

    override val enabledPacks: Flow<List<EnabledPack>> = enabledPackOrders
        .flatMapLatest { orders ->
            combine(
                packRooms.observe(orders.keys.map { it.roomId }.toSet()),
                // The room list may take a moment, and the packs don't wait for it
                ownRoomIds.onStart { emit(emptyList()) },
            ) { rooms, ownRoomIds ->
                orders.keys
                    .mapNotNull { id ->
                        val room = rooms[id.roomId]
                        val pack = room?.pack(id.stateKey, ImagePackSource.Enabled, isOwn = id.roomId in ownRoomIds)
                        EnabledPack(id, pack).takeIf { room == null || pack != null }
                    }
                    .sortedWith(enabledPackComparator(orders))
            }
        }
        .distinctUntilChanged()
        .flowOn(dispatcher)

    override val ownPacks: Flow<List<ImagePack>> = ownRoomIds
        .map { roomIds -> roomIds.map { it to packRooms.creationTime(it) }.sortedBy { (_, time) -> time }.map { (roomId, _) -> roomId } }
        .flatMapLatest { roomIds ->
            combine(packRooms.observe(roomIds.toSet()), enabledPackOrders) { rooms, enabled ->
                roomIds.mapNotNull { rooms[it] }.flatMap { room ->
                    room.packs(isOwn = true) { id -> if (id in enabled) ImagePackSource.Enabled else ImagePackSource.Room }
                }
            }
        }
        .distinctUntilChanged()
        .flowOn(dispatcher)

    private val legacyPack: Flow<ImagePack?> = combine(
        accountData.observe(WireKeys.USER_IMAGE_PACK_LEGACY),
        webSettings.observe(legacyPackMoved),
    ) { content, isMoved -> content?.takeUnless { isMoved } }
        .distinctUntilChanged()
        .map { content -> content?.let(ImagePackContent::read)?.toLegacyPack() }

    override fun stickerPacks(roomId: RoomId): Flow<List<ImagePack>> {
        return combine(
            enabledPacks,
            roomWithSpaces(roomId),
            ownRoomIds.onStart { emit(emptyList()) },
            legacyPack,
        ) { enabledPacks, rooms, ownRoomIds, legacyPack ->
            val readablePacks = enabledPacks.mapNotNull { it.pack }
            val copiedPacks = readablePacks.filter { it.isOwn }.mapNotNull { it.content.copiedFrom }.toSet()
            val roomPacks = rooms.flatMap { room ->
                room.packs(isOwn = room.roomId in ownRoomIds) { if (room.roomId == roomId) ImagePackSource.Room else ImagePackSource.Space }
            }
            (readablePacks + roomPacks + listOfNotNull(legacyPack))
                .filter { it.content.stickers.isNotEmpty() && it.id?.toReference() !in copiedPacks }
                .distinctBy { it.id }
        }
            .distinctUntilChanged()
            .flowOn(dispatcher)
    }

    /** The room, then its spaces from the closest one up, without those the user isn't in. */
    private fun roomWithSpaces(roomId: RoomId): Flow<List<PackRoom>> {
        return packRooms.canonicalSpaces(roomId)
            .distinctUntilChanged()
            .flatMapLatest { spaces ->
                val roomIds = listOf(roomId) + spaces
                packRooms.observe(roomIds.toSet()).map { rooms -> roomIds.mapNotNull { rooms[it] } }
            }
    }
}

private fun ImagePackId.toReference() = ImagePackReference(roomId = roomId.value, stateKey = stateKey)

private fun PackRoom.packs(isOwn: Boolean, sourceOf: (ImagePackId) -> ImagePackSource): List<ImagePack> {
    return stateKeys(maxSize = if (isOwn) Int.MAX_VALUE else MAX_ROOM_PACKS_SIZE)
        .mapNotNull { stateKey -> pack(stateKey, sourceOf(ImagePackId(roomId, stateKey)), isOwn) }
        .sortedWith(compareBy<ImagePack, String>(Collator.getInstance()) { it.name.orEmpty() }.thenBy { it.id?.stateKey })
}

private fun PackRoom.pack(stateKey: String, source: ImagePackSource, isOwn: Boolean): ImagePack? {
    val content = pack(stateKey) ?: return null
    return ImagePack(
        id = ImagePackId(roomId, stateKey),
        source = source,
        isOwn = isOwn,
        name = content.displayName ?: name,
        iconUrl = content.avatarUrl ?: avatarUrl ?: content.stickers.firstOrNull()?.stillUrl,
        content = content,
    )
}

private fun ImagePackContent.toLegacyPack() = ImagePack(
    id = null,
    source = ImagePackSource.Legacy,
    isOwn = false,
    name = displayName,
    iconUrl = avatarUrl ?: stickers.firstOrNull()?.stillUrl,
    content = this,
)

/** Those with a position first, by its text (MSC4377), then the others by name, then those that can't be read. */
private fun enabledPackComparator(orders: Map<ImagePackId, String?>): Comparator<EnabledPack> {
    return compareBy<EnabledPack>({ orders[it.id] == null }, { orders[it.id].orEmpty() }, { it.pack == null })
        .thenBy(Collator.getInstance()) { it.pack?.name.orEmpty() }
        .thenBy { it.id.roomId.value }
        .thenBy { it.id.stateKey }
}
