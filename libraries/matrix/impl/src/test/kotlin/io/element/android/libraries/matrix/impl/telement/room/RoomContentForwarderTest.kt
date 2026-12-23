/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.room

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustEventTimelineItem
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiLazyTimelineItemProvider
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoom
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoomListService
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiTimeline
import io.element.android.libraries.matrix.impl.room.RoomContentForwarder
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_USER_ID
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rustcomponents.sdk.AssetType
import org.matrix.rustcomponents.sdk.LocationContent
import org.matrix.rustcomponents.sdk.MessageContent
import org.matrix.rustcomponents.sdk.MessageType
import org.matrix.rustcomponents.sdk.MsgLikeContent
import org.matrix.rustcomponents.sdk.MsgLikeKind
import org.matrix.rustcomponents.sdk.TimelineItemContent

class RoomContentForwarderTest {
    @Test
    fun `somebody's own location is forwarded as a pin that says nothing of them`() = runTest {
        val body = """User Location "I'm here" geo:1,2 at 2026-12-23T18:02:11.000Z"""
        val forwarded = forwardLocation(
            """
            {
                "msgtype": "m.location",
                "geo_uri": "geo:1,2",
                "org.matrix.msc3488.location": {"uri": "geo:1,2", "description": "I'm here"},
                "org.matrix.msc3488.asset": {"type": "m.self"}
            }
            """.trimIndent(),
            body = body,
        )
        assertThat(forwarded).isEqualTo(aPin(body = "Location was shared at geo:1,2", description = null))
    }

    @Test
    fun `a pin keeps its text and description, also under the stable names`() = runTest {
        val unstable = """{"org.matrix.msc3488.location": {"uri": "geo:1,2", "description": "Cafe"}, "org.matrix.msc3488.asset": {"type": "m.pin"}}"""
        val stable = """{"m.location": {"uri": "geo:1,2", "description": "Cafe"}, "m.asset": {"type": "m.pin"}}"""
        assertThat(forwardLocation(unstable, body = "Cafe geo:1,2")).isEqualTo(aPin(body = "Cafe geo:1,2", description = "Cafe"))
        assertThat(forwardLocation(stable, body = "Cafe geo:1,2")).isEqualTo(aPin(body = "Cafe geo:1,2", description = "Cafe"))
    }

    @Test
    fun `a location without its JSON is a pin without a description`() = runTest {
        assertThat(forwardLocation(contentJson = null, body = "Location")).isEqualTo(aPin(body = "Location was shared at geo:1,2", description = null))
    }

    private suspend fun forwardLocation(contentJson: String?, body: String): LocationContent {
        val event = aRustEventTimelineItem(
            content = TimelineItemContent.MsgLike(
                content = MsgLikeContent(
                    kind = MsgLikeKind.Message(
                        content = MessageContent(
                            msgType = MessageType.Location(LocationContent(body, "geo:1,2", "The SDK's", 15u, AssetType.SENDER)),
                            body = body,
                            isEdited = false,
                            mentions = null,
                        ),
                    ),
                    threadRoot = null,
                    inReplyTo = null,
                    threadSummary = null,
                ),
            ),
            lazyProvider = FakeFfiLazyTimelineItemProvider(latestJsonResult = { contentJson?.let { """{"content": $it}""" } }),
        )
        val sent = mutableListOf<LocationContent>()
        val targetTimeline = FakeFfiTimeline().apply { sendLocationResult = { sent += it } }
        val targetRoom = FakeFfiRoom(roomId = A_ROOM_ID_2, timelineLambda = { targetTimeline })
        val forwarder = RoomContentForwarder(FakeFfiRoomListService(roomResult = { targetRoom }), A_USER_ID)
        forwarder.forward(
            fromTimeline = FakeFfiTimeline().apply { eventTimelineItemResult = { event } },
            eventIds = listOf(AN_EVENT_ID),
            toRoomIds = listOf(A_ROOM_ID_2),
        )
        return sent.single()
    }

    private fun aPin(body: String, description: String?) = LocationContent(body, "geo:1,2", description, null, AssetType.PIN)
}
