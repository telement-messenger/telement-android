/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.stickers.impl

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.accountdata.api.booleanWebSetting
import dev.hloth.telement.libraries.accountdata.test.FakeGlobalAccountData
import dev.hloth.telement.libraries.accountdata.test.FakeWebSettings
import dev.hloth.telement.libraries.stickers.api.ImagePack
import dev.hloth.telement.libraries.stickers.api.ImagePackId
import dev.hloth.telement.libraries.stickers.api.ImagePackSource
import dev.hloth.telement.libraries.wire.ImagePackReference
import dev.hloth.telement.libraries.wire.WireKeys
import dev.hloth.telement.libraries.wire.parseJsonObject
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.BaseRoom
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.room.StateEventType
import io.element.android.libraries.matrix.api.telement.room.RawStateEvent
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.services.appnavstate.test.FakeAppForegroundStateService
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.util.Optional

private val aRoom = RoomId("!room:example.org")
private val anotherRoom = RoomId("!a:example.org")
private val ownPackRoom = RoomId("!mine:example.org")

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultImagePackRepositoryTest {
    private val infos = MutableStateFlow(emptyMap<RoomId, RoomInfo>())
    private val states = MutableStateFlow(emptyMap<Pair<RoomId, StateEventType>, Map<String, RawStateEvent>>())
    private val rooms = mutableMapOf<RoomId, FakeBaseRoom>()
    private val unstableEvents = mutableMapOf<RoomId, List<RawStateEvent>>()
    private val accountData = FakeGlobalAccountData()
    private val webSettings = FakeWebSettings()

    private val matrixClient = FakeMatrixClient(
        sessionId = A_USER_ID,
        roomListService = FakeRoomListService(
            imagePackRooms = infos.map { infos -> infos.values.filter { it.isImagePackRoom }.map { aRoomSummary(info = it) } },
        ),
        fetchRoomStateEventsLambda = { eventType, roomIds ->
            assertThat(eventType).isEqualTo("im.ponies.room_emotes")
            Result.success(unstableEvents.filterKeys(roomIds::contains))
        },
    ).apply {
        getRoomInfoFlowLambda = { roomId -> infos.map { Optional.ofNullable(it[roomId]) }.distinctUntilChanged() }
    }

    @Test
    fun `without any pack there is none`() = runTest {
        givenRoom(aRoom)

        assertThat(stickerPacks()).isEmpty()
        assertThat(enabledPacks()).isEmpty()
        assertThat(latest { it.ownPacks }).isEmpty()
    }

    @Test
    fun `offers what is on for every room, then the room's packs by name, each once`() = runTest {
        givenRoom(anotherRoom, packs = mapOf("cats" to aPack("Cats")))
        givenRoom(aRoom, packs = mapOf("zebras" to aPack("Zebras"), "apes" to aPack("Apes"), "cats" to aPack("Room cats")))
        givenEnabled("""{"$anotherRoom": {"cats": {}}, "$aRoom": {"zebras": {}}}""")

        val packs = stickerPacks()

        assertThat(packs.map { it.name to it.source }).containsExactly(
            "Cats" to ImagePackSource.Enabled,
            "Zebras" to ImagePackSource.Enabled,
            "Apes" to ImagePackSource.Room,
            "Room cats" to ImagePackSource.Room,
        ).inOrder()
        assertThat(packs.first().id).isEqualTo(ImagePackId(anotherRoom, "cats"))
        assertThat(packs.first().isOwn).isFalse()
    }

    @Test
    fun `puts the packs with a position first, by its text, then those without by name, then those it can't read`() = runTest {
        val packs = (0..11).associate { "p$it" to aPack("Pack ${11 - it}") }
        givenRoom(anotherRoom, packs = packs + mapOf("a" to aPack("Alpha"), "d" to aPack("Delta"), "tie" to aPack("A tie")))
        val orders = (0..11).joinToString { """"p$it": {"com.enovale.msc4377.order": "${it.toString().padStart(2, '0')}"}""" }
        givenEnabled(
            """{
                "!left:example.org": {"x": {}, "y": {"com.enovale.msc4377.order": "005"}},
                "!0unknown:example.org": {"z": {}},
                "$anotherRoom": {"d": {}, "a": {}, "tie": {"com.enovale.msc4377.order": "11"}, $orders}
            }""".trimIndent()
        )
        givenRoom(RoomId("!left:example.org"), packs = mapOf("x" to aPack("Old")), membership = CurrentUserMembership.LEFT)

        val stateKeys = enabledPacks().map { it.id.stateKey }

        assertThat(stateKeys).isEqualTo(
            listOf("p0", "y") + (1..10).map { "p$it" } + listOf("tie", "p11") + listOf("a", "d") + listOf("z", "x")
        )
    }

    @Test
    fun `reads both lists, and leaves out what isn't a room`() = runTest {
        givenRoom(anotherRoom, packs = mapOf("cats" to aPack("Cats"), "dogs" to aPack("Dogs")))
        givenEnabled("""{"$anotherRoom": {"cats": {}}, "not a room": {"cats": {}}}""")
        givenEnabled("""{"$anotherRoom": {"cats": {}, "dogs": {}}}""", type = WireKeys.IMAGE_PACK_ROOMS_UNSTABLE)

        assertThat(enabledPacks().map { it.pack?.name }).containsExactly("Cats", "Dogs").inOrder()
    }

    @Test
    fun `a pack in a room the user isn't in stays on, but can't be read until they join it again`() = runTest {
        givenRoom(anotherRoom, packs = mapOf("cats" to aPack("Cats")))
        givenEnabled("""{"$anotherRoom": {"cats": {}}}""")
        val packs = collect { it.stickerPacks(aRoom) }
        val enabledPacks = collect { it.enabledPacks }
        assertThat(packs().map { it.name }).containsExactly("Cats")

        givenRoom(anotherRoom, packs = mapOf("cats" to aPack("Cats")), membership = CurrentUserMembership.LEFT)
        assertThat(packs()).isEmpty()
        assertThat(enabledPacks().single().pack).isNull()

        givenRoom(anotherRoom, packs = mapOf("cats" to aPack("Cats")))
        assertThat(packs().map { it.name }).containsExactly("Cats")
    }

    @Test
    fun `a deleted pack isn't listed, though it is still on`() = runTest {
        givenRoom(anotherRoom, packs = mapOf("cats" to aPack("Cats"), "deleted" to "{}"))
        givenEnabled("""{"$anotherRoom": {"cats": {}, "deleted": {}, "missing": {}}}""")
        val enabledPacks = collect { it.enabledPacks }
        assertThat(enabledPacks().map { it.id.stateKey }).containsExactly("cats")

        givenRoom(anotherRoom, packs = mapOf("cats" to "{}", "missing" to aPack("Found")))
        assertThat(enabledPacks().map { it.id.stateKey }).containsExactly("missing")
    }

    @Test
    fun `leaves out packs without stickers`() = runTest {
        givenRoom(
            aRoom,
            packs = mapOf(
                "emotes" to """{"images": {"blob": {"url": "mxc://example.org/blob"}}, "pack": {"usage": ["emoticon"]}}""",
                "empty" to """{"images": {}, "pack": {"display_name": "Empty"}}""",
                "cats" to aPack("Cats"),
            ),
        )
        givenEnabled("""{"$aRoom": {"empty": {}}}""")

        assertThat(stickerPacks().map { it.name }).containsExactly("Cats")
        assertThat(enabledPacks().map { it.pack?.name }).containsExactly("Empty")
    }

    @Test
    fun `names and pictures a pack after its room when it has neither, and follows the room`() = runTest {
        val pack = """{"images": {"cat": {"url": "mxc://example.org/cat"}}}"""
        givenRoom(aRoom, name = "Pets", avatarUrl = null, packs = mapOf("" to pack))
        val packs = collect { it.stickerPacks(aRoom) }
        assertThat(packs().map { it.name to it.iconUrl }).containsExactly("Pets" to "mxc://example.org/cat")

        givenRoom(aRoom, name = "Pets 2", avatarUrl = "mxc://example.org/pets", packs = mapOf("" to pack))
        assertThat(packs().map { it.name to it.iconUrl }).containsExactly("Pets 2" to "mxc://example.org/pets")

        val packWithIcon = """{"images": {"cat": {"url": "mxc://example.org/cat"}}, "pack": {"avatar_url": "mxc://example.org/icon"}}"""
        givenRoom(aRoom, name = "Pets 2", avatarUrl = "mxc://example.org/pets", packs = mapOf("" to packWithIcon))
        assertThat(packs().map { it.iconUrl }).containsExactly("mxc://example.org/icon")
    }

    @Test
    fun `offers the packs of the canonical spaces up to three levels, after the room's`() = runTest {
        val spaces = (1..4).map { RoomId("!s$it:example.org") }
        spaces.forEachIndexed { index, space ->
            givenRoom(space, packs = mapOf("pack" to aPack("Pack of $space")), parents = spaces.drop(index + 1).take(1).associate { it.value to CANONICAL })
        }
        givenRoom(aRoom, packs = mapOf("own" to aPack("Room's")), parents = mapOf("!s1:example.org" to CANONICAL))

        val packs = stickerPacks()

        assertThat(packs.map { it.name })
            .containsExactly("Room's", "Pack of !s1:example.org", "Pack of !s2:example.org", "Pack of !s3:example.org")
            .inOrder()
        assertThat(packs.drop(1).map { it.source }.toSet()).containsExactly(ImagePackSource.Space)
    }

    @Test
    fun `stops at a cycle of spaces`() = runTest {
        givenRoom(RoomId("!s1:example.org"), packs = mapOf("pack" to aPack("Space's")), parents = mapOf(aRoom.value to CANONICAL))
        givenRoom(aRoom, parents = mapOf("!s1:example.org" to CANONICAL))

        assertThat(stickerPacks().map { it.name }).containsExactly("Space's")
    }

    @Test
    fun `follows only the first canonical space the user is in, also when that changes`() = runTest {
        for (space in listOf("!b:example.org", "!c:example.org", "!other:example.org", "!noVia:example.org")) {
            givenRoom(RoomId(space), packs = mapOf("pack" to aPack(space)))
        }
        givenRoom(RoomId("!aLeft:example.org"), packs = mapOf("pack" to aPack("Left")), membership = CurrentUserMembership.LEFT)
        givenRoom(
            aRoom,
            parents = mapOf(
                "!aLeft:example.org" to CANONICAL,
                "!noVia:example.org" to """{"canonical": true}""",
                "!other:example.org" to """{"via": ["example.org"]}""",
                "!c:example.org" to CANONICAL,
                "!b:example.org" to CANONICAL,
                "" to CANONICAL,
            ),
        )
        val packs = collect { it.stickerPacks(aRoom) }
        assertThat(packs().map { it.name }).containsExactly("!b:example.org")

        givenRoom(RoomId("!b:example.org"), packs = mapOf("pack" to aPack("B")), membership = CurrentUserMembership.LEFT)
        assertThat(packs().map { it.name }).containsExactly("!c:example.org")

        givenRoom(aRoom, parents = emptyMap())
        assertThat(packs()).isEmpty()
    }

    @Test
    fun `in a room the user isn't in there are only the packs that are on for every room`() = runTest {
        givenRoom(anotherRoom, packs = mapOf("cats" to aPack("Cats")))
        givenRoom(RoomId("!s1:example.org"), packs = mapOf("pack" to aPack("Space's")))
        givenRoom(
            aRoom,
            packs = mapOf("own" to aPack("Room's")),
            parents = mapOf("!s1:example.org" to CANONICAL),
            membership = CurrentUserMembership.INVITED,
        )
        givenEnabled("""{"$anotherRoom": {"cats": {}}}""")

        assertThat(stickerPacks().map { it.name }).containsExactly("Cats")
    }

    @Test
    fun `offers the user's copy in place of the pack it was made from`() = runTest {
        givenRoom(aRoom, packs = mapOf("trail" to aPack("Trail days"), "lake" to aPack("Lake")))
        val copy = aPack("Trail days", source = """{"room_id": "$aRoom", "state_key": "trail"}""")
        givenRoom(ownPackRoom, packs = mapOf("mine" to aPack("Moods"), "trail-copy" to copy), creators = listOf(A_USER_ID), isImagePackRoom = true)
        givenEnabled("""{"$ownPackRoom": {"mine": {}, "trail-copy": {}}}""")

        val packs = stickerPacks()

        assertThat(packs.map { it.name to it.id?.roomId }).containsExactly("Moods" to ownPackRoom, "Trail days" to ownPackRoom, "Lake" to aRoom).inOrder()
        assertThat(packs.map { it.isOwn }).containsExactly(true, true, false).inOrder()
        assertThat(packs[1].content.copiedFrom).isEqualTo(ImagePackReference(roomId = aRoom.value, stateKey = "trail"))
    }

    @Test
    fun `somebody else's copy hides nothing`() = runTest {
        givenRoom(aRoom, packs = mapOf("trail" to aPack("Trail days")))
        givenRoom(anotherRoom, packs = mapOf("copy" to aPack("Copy", source = """{"room_id": "$aRoom", "state_key": "trail"}""")))
        givenEnabled("""{"$anotherRoom": {"copy": {}}}""")

        assertThat(stickerPacks().map { it.name }).containsExactly("Copy", "Trail days").inOrder()
    }

    @Test
    fun `the user's own packs are those of the pack rooms they created, the oldest room first`() = runTest {
        givenRoom(
            ownPackRoom,
            packs = mapOf("b" to aPack("B"), "a" to aPack("A"), "deleted" to "{}"),
            creators = listOf(A_USER_ID),
            isImagePackRoom = true,
            creationTime = 2_000,
        )
        val olderRoom = RoomId("!older:example.org")
        givenRoom(olderRoom, packs = mapOf("z" to aPack("Z")), creators = listOf(A_USER_ID), isImagePackRoom = true, creationTime = 1_000)
        givenRoom(RoomId("!theirs:example.org"), packs = mapOf("x" to aPack("X")), creators = listOf(A_USER_ID_2), isImagePackRoom = true)
        givenRoom(
            RoomId("!left:example.org"),
            packs = mapOf("y" to aPack("Y")),
            creators = listOf(A_USER_ID),
            isImagePackRoom = true,
            membership = CurrentUserMembership.LEFT,
        )
        givenEnabled("""{"$ownPackRoom": {"a": {}}}""")

        val packs = latest { it.ownPacks }

        assertThat(packs.map { it.name to it.source }).containsExactly(
            "Z" to ImagePackSource.Room,
            "A" to ImagePackSource.Enabled,
            "B" to ImagePackSource.Room,
        ).inOrder()
        assertThat(packs.all { it.isOwn }).isTrue()
    }

    @Test
    fun `a pack room that somebody else created isn't the user's own, though it names them as a creator too`() = runTest {
        givenRoom(aRoom, packs = mapOf("trail" to aPack("Trail days")))
        givenRoom(
            anotherRoom,
            packs = mapOf("copy" to aPack("Copy", source = """{"room_id": "$aRoom", "state_key": "trail"}""")),
            creators = listOf(A_USER_ID_2, A_USER_ID),
            isImagePackRoom = true,
        )
        givenEnabled("""{"$anotherRoom": {"copy": {}}}""")

        assertThat(latest { it.ownPacks }).isEmpty()
        assertThat(stickerPacks().map { it.name to it.isOwn }).containsExactly("Copy" to false, "Trail days" to false).inOrder()
    }

    @Test
    fun `reads only so much of others' packs, but all of the user's own and of those that are on`() = runTest {
        val packs = (1..5).associate { "p$it" to aPack("Pack $it", source = """"${"x".repeat(1024 * 1024)}"""") }
        givenRoom(aRoom, packs = packs)
        givenRoom(ownPackRoom, packs = packs, creators = listOf(A_USER_ID), isImagePackRoom = true)
        assertThat(stickerPacks().map { it.name }).containsExactly("Pack 1", "Pack 2", "Pack 3").inOrder()
        assertThat(latest { it.ownPacks }).hasSize(5)

        givenEnabled("""{"$aRoom": {"p5": {}}}""")
        assertThat(stickerPacks().map { it.name }).containsExactly("Pack 5", "Pack 1", "Pack 2", "Pack 3").inOrder()
    }

    @Test
    fun `offers the legacy pack last, until the user has moved it`() = runTest {
        givenRoom(aRoom, packs = mapOf("cats" to aPack("Cats")))
        accountData.givenContent(WireKeys.USER_IMAGE_PACK_LEGACY, json("""{"images": {"party": {"url": "mxc://example.org/party"}}}"""))
        val packs = collect { it.stickerPacks(aRoom) }

        assertThat(packs().map { it.source }).containsExactly(ImagePackSource.Room, ImagePackSource.Legacy).inOrder()
        val legacyPack = packs().last()
        assertThat(legacyPack.id).isNull()
        assertThat(legacyPack.name).isNull()
        assertThat(legacyPack.iconUrl).isEqualTo("mxc://example.org/party")

        webSettings.set(booleanWebSetting(key = "Stickers.legacyPackMoved", default = false), true)
        assertThat(packs().map { it.name }).containsExactly("Cats")
    }

    @Test
    fun `reads the newer of a pack's two events, the stable one when both are as old`() = runTest {
        givenRoom(aRoom, packs = mapOf("a" to aPack("A"), "b" to aPack("B"), "c" to aPack("C"), "d" to aPack("D")), packTime = 1_000)
        unstableEvents[aRoom] = listOf(
            RawStateEvent(stateKey = "a", contentJson = aPack("A from Cinny"), timestamp = 2_000),
            RawStateEvent(stateKey = "b", contentJson = aPack("B from Cinny"), timestamp = 1_000),
            RawStateEvent(stateKey = "c", contentJson = aPack("C from Cinny"), timestamp = 999),
            RawStateEvent(stateKey = "d", contentJson = "{}", timestamp = 2_000),
            RawStateEvent(stateKey = "e", contentJson = aPack("E from Cinny"), timestamp = 1),
        )

        assertThat(stickerPacks().map { it.name }).containsExactly("A from Cinny", "B", "C", "E from Cinny").inOrder()
    }

    @Test
    fun `an enabled pack and one of a space can have only the unstable name`() = runTest {
        givenRoom(anotherRoom)
        givenRoom(RoomId("!s1:example.org"))
        givenRoom(aRoom, parents = mapOf("!s1:example.org" to CANONICAL))
        givenEnabled("""{"$anotherRoom": {"frogs": {}}}""", type = WireKeys.IMAGE_PACK_ROOMS_UNSTABLE)
        unstableEvents[anotherRoom] = listOf(RawStateEvent(stateKey = "frogs", contentJson = aPack("Frogs"), timestamp = 1_000))
        unstableEvents[RoomId("!s1:example.org")] = listOf(RawStateEvent(stateKey = "", contentJson = aPack("Space's"), timestamp = 1_000))

        assertThat(stickerPacks().map { it.name to it.source })
            .containsExactly("Frogs" to ImagePackSource.Enabled, "Space's" to ImagePackSource.Space)
            .inOrder()
    }

    @Test
    fun `closes the rooms when nobody listens any more`() = runTest {
        givenRoom(aRoom, packs = mapOf("cats" to aPack("Cats")))

        assertThat(stickerPacks()).hasSize(1)

        rooms.values.forEach { it.assertDestroyed() }
    }

    @Test
    fun `closes a room that comes only after the listener has left`() = runTest {
        givenRoom(aRoom)
        val isRoomFound = CompletableDeferred<Unit>()
        val slowClient = object : MatrixClient by matrixClient {
            override suspend fun getRoom(roomId: RoomId): BaseRoom? {
                isRoomFound.await()
                return matrixClient.getRoom(roomId)
            }
        }
        val job = launch { createRepository(slowClient).stickerPacks(aRoom).collect() }
        runCurrent()

        job.cancel()
        isRoomFound.complete(Unit)
        runCurrent()

        rooms.getValue(aRoom).assertDestroyed()
    }

    private fun TestScope.stickerPacks(): List<ImagePack> = latest { it.stickerPacks(aRoom) }

    private fun TestScope.enabledPacks() = latest { it.enabledPacks }

    private fun <T : Any> TestScope.latest(flow: (DefaultImagePackRepository) -> Flow<T>): T {
        var latest: T? = null
        val job = launch { flow(createRepository()).collect { latest = it } }
        fetchUnstablePacks()
        job.cancel()
        runCurrent()
        return checkNotNull(latest)
    }

    /** Listens until the end of the test, and gives the newest value each time. */
    private fun <T : Any> TestScope.collect(flow: (DefaultImagePackRepository) -> Flow<T>): () -> T {
        var latest: T? = null
        backgroundScope.launch { flow(createRepository()).collect { latest = it } }
        return {
            fetchUnstablePacks()
            checkNotNull(latest)
        }
    }

    /** It waits a moment for more listeners before it asks. */
    private fun TestScope.fetchUnstablePacks() {
        advanceTimeBy(1_000)
        runCurrent()
    }

    private fun TestScope.createRepository(client: MatrixClient = matrixClient) = DefaultImagePackRepository(
        matrixClient = client,
        packRooms = PackRooms(client, UnstablePacks(client, FakeAppForegroundStateService(), FakeSystemClock(), backgroundScope)),
        accountData = accountData,
        webSettings = webSettings,
        dispatchers = testCoroutineDispatchers(),
    )

    private fun givenEnabled(rooms: String, type: String = WireKeys.IMAGE_PACK_ROOMS) = accountData.givenContent(type, json("""{"rooms": $rooms}"""))

    /** A room with this state. A second call for the same room changes it. */
    private fun givenRoom(
        roomId: RoomId,
        name: String = "A room",
        avatarUrl: String? = null,
        packs: Map<String, String> = emptyMap(),
        parents: Map<String, String> = emptyMap(),
        membership: CurrentUserMembership = CurrentUserMembership.JOINED,
        creators: List<UserId> = emptyList(),
        isImagePackRoom: Boolean = false,
        creationTime: Long = 0,
        packTime: Long = 0,
    ) {
        states.value += mapOf(
            Pair(roomId, StateEventType.RoomImagePack) to packs.toEvents(packTime),
            Pair(roomId, StateEventType.SpaceParent) to parents.toEvents(),
            Pair(roomId, StateEventType.RoomCreate) to mapOf("" to "{}").toEvents(creationTime),
        )
        infos.value += roomId to aRoomInfo(
            id = roomId,
            name = name,
            avatarUrl = avatarUrl,
            currentUserMembership = membership,
            roomCreators = creators,
            isImagePackRoom = isImagePackRoom,
        )
        val room = rooms.getOrPut(roomId) {
            FakeBaseRoom(
                roomId = roomId,
                rawStateEventsResult = { type -> states.map { it[roomId to type].orEmpty().values.toList() }.distinctUntilChanged() },
            )
        }
        matrixClient.givenGetRoomResult(roomId, room)
    }

    private fun Map<String, String>.toEvents(timestamp: Long = 0): Map<String, RawStateEvent> {
        return mapValues { (stateKey, content) -> RawStateEvent(stateKey = stateKey, contentJson = content, timestamp = timestamp) }
    }

    /** A pack with a sticker. */
    private fun aPack(name: String, source: String = "null"): String {
        return """{
            "images": {"cat": {"url": "mxc://example.org/cat"}},
            "pack": {"display_name": "$name", "dev.hloth.telement.source": $source}
        }""".trimIndent()
    }

    private fun json(text: String) = checkNotNull(parseJsonObject(text))

    private companion object {
        const val CANONICAL = """{"canonical": true, "via": ["example.org"]}"""
    }
}
