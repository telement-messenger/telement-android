/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import android.content.Context
import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.eventnames.EventShortName
import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoice
import dev.hloth.telement.libraries.mediavisibility.test.FakeRoomMediaChoiceStore
import io.element.android.libraries.featureflag.test.FakeFeatureFlagService
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.media.ImageInfo
import io.element.android.libraries.matrix.api.media.MediaPreviewConfig
import io.element.android.libraries.matrix.api.media.MediaPreviewValue
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.notification.NotificationContent
import io.element.android.libraries.matrix.api.notification.NotificationData
import io.element.android.libraries.matrix.api.room.join.JoinRule
import io.element.android.libraries.matrix.api.timeline.item.event.ImageMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageType
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID_3
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.matrix.test.media.FakeMediaPreviewService
import io.element.android.libraries.matrix.test.notification.FakeNotificationService
import io.element.android.libraries.matrix.test.notification.aNotificationData
import io.element.android.libraries.matrix.test.permalink.FakePermalinkParser
import io.element.android.libraries.push.impl.notifications.DefaultNotifiableEventResolver
import io.element.android.libraries.push.impl.notifications.FakeCallNotificationEventResolver
import io.element.android.libraries.push.impl.notifications.FallbackNotificationFactory
import io.element.android.libraries.push.impl.notifications.NotificationMediaRepo
import io.element.android.libraries.push.impl.notifications.fixtures.aPushRequest
import io.element.android.libraries.push.impl.notifications.model.NotifiableMessageEvent
import io.element.android.libraries.push.impl.notifications.model.ResolvedPushEvent
import io.element.android.services.toolbox.impl.strings.AndroidStringProvider
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import java.io.File

private const val A_PICTURE = "mxc://example.org/picture"

/** Which pictures notifications download, by the choices of the account and the room (TL-MED-009). */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationPictureTest : RobolectricTest() {
    private val downloaded = mutableListOf<String>()
    private var store = FakeRoomMediaChoiceStore()

    // Nothing follows the account's choice in a process that a push started
    private var storedConfig: Result<MediaPreviewConfig> = Result.success(MediaPreviewConfig.DEFAULT)
    private val unreadConfig = MediaPreviewConfig(mediaPreviewValue = MediaPreviewValue.Off, hideInviteAvatar = true)

    @Test
    fun `a picture is downloaded when the account shows media and the room follows it`() = runTest {
        assertThat(resolve(aPicture()).body).isEqualTo("picture.jpg")
        assertThat(downloaded).containsExactly(A_PICTURE)
    }

    @Test
    fun `none is when the account hides media, or its choice can't be read`() = runTest {
        givenAccountValue(MediaPreviewValue.Off)
        assertThat(resolve(aPicture()).body).isEqualTo("picture.jpg")
        givenAccountValue(MediaPreviewValue.Private)
        resolve(aPicture(), joinRule = JoinRule.Public)
        storedConfig = Result.failure(IllegalStateException("Unreadable"))
        resolve(aPicture())
        assertThat(downloaded).isEmpty()
    }

    @Test
    fun `the room's choice counts over the account's`() = runTest {
        store.givenChoice(A_ROOM_ID, RoomMediaChoice.Own(MediaPreviewValue.Off))
        resolve(aPicture())
        assertThat(downloaded).isEmpty()

        givenAccountValue(MediaPreviewValue.Off)
        store.givenChoice(A_ROOM_ID, RoomMediaChoice.Own(MediaPreviewValue.On))
        resolve(aPicture())
        assertThat(downloaded).containsExactly(A_PICTURE)
    }

    @Test
    fun `a message without a picture asks the homeserver nothing`() = runTest {
        assertThat(resolve(TextMessageType("Hello", null)).body).isEqualTo("Hello")
        assertThat(store.refreshedRooms).isEmpty()
    }

    @Test
    fun `the homeserver is asked once for each room with a picture`() = runTest {
        val notifications = listOf(
            aNotification(EventId("\$1"), A_ROOM_ID, aPicture()),
            aNotification(EventId("\$2"), A_ROOM_ID, aPicture()),
            aNotification(EventId("\$3"), A_ROOM_ID_2, aPicture()),
            aNotification(EventId("\$4"), A_ROOM_ID_3, TextMessageType("Hello", null)),
        )

        assertThat(resolve(notifications)).hasSize(4)

        assertThat(store.refreshedRooms).containsExactly(A_ROOM_ID, A_ROOM_ID_2)
        assertThat(downloaded).hasSize(3)
    }

    @Test
    fun `a homeserver that doesn't answer holds back all notifications for 5 seconds, not each of them`() = runTest {
        store = FakeRoomMediaChoiceStore(defaultChoice = RoomMediaChoice.Unknown, onRefresh = { awaitCancellation() })
        val notifications = listOf(A_ROOM_ID, A_ROOM_ID_2).flatMap { roomId ->
            List(3) { aNotification(EventId("\$$it$roomId"), roomId, aPicture()) }
        }

        assertThat(resolve(notifications)).hasSize(6)

        assertThat(currentTime).isEqualTo(5_000L)
        assertThat(downloaded).isEmpty()
    }

    private fun givenAccountValue(value: MediaPreviewValue) {
        storedConfig = Result.success(MediaPreviewConfig(mediaPreviewValue = value, hideInviteAvatar = false))
    }

    private fun aPicture() = ImageMessageType(
        filename = "picture.jpg",
        caption = null,
        formattedCaption = null,
        source = MediaSource(A_PICTURE),
        info = ImageInfo(height = null, width = null, mimetype = "image/jpeg", size = null, thumbnailInfo = null, thumbnailSource = null, blurhash = null),
    )

    private fun aNotification(eventId: EventId, roomId: RoomId, messageType: MessageType, joinRule: JoinRule = JoinRule.Invite) = aNotificationData(
        content = NotificationContent.MessageLike.RoomMessage(senderId = A_USER_ID_2, messageType = messageType),
        roomJoinRule = joinRule,
    ).copy(eventId = eventId, roomId = roomId)

    private suspend fun resolve(messageType: MessageType, joinRule: JoinRule = JoinRule.Invite): NotifiableMessageEvent {
        return resolve(listOf(aNotification(AN_EVENT_ID, A_ROOM_ID, messageType, joinRule))).single()
    }

    private suspend fun resolve(notifications: List<NotificationData>): List<NotifiableMessageEvent> {
        val notificationService = FakeNotificationService().apply {
            givenGetNotificationsResult(Result.success(notifications.associate { it.eventId to Result.success(it) }))
        }
        val client = FakeMatrixClient(
            notificationService = notificationService,
            mediaPreviewService = FakeMediaPreviewService(
                mediaPreviewConfigFlow = MutableStateFlow(unreadConfig),
                getStoredMediaPreviewConfigResult = { storedConfig },
            ),
        )
        val requests = notifications.map { aPushRequest(A_SESSION_ID, it.roomId, it.eventId, "firebase") }
        val events = createResolver(client).resolveEvents(A_SESSION_ID, requests).getOrThrow()
        return requests.map { (events.getValue(it).getOrThrow() as ResolvedPushEvent.Event).notifiableEvent as NotifiableMessageEvent }
    }

    private fun createResolver(client: FakeMatrixClient): DefaultNotifiableEventResolver {
        val context = RuntimeEnvironment.getApplication() as Context
        val stringProvider = AndroidStringProvider(context.resources)
        return DefaultNotifiableEventResolver(
            stringProvider = stringProvider,
            matrixClientProvider = FakeMatrixClientProvider(getClient = { Result.success(client) }),
            notificationMediaRepoFactory = {
                object : NotificationMediaRepo {
                    override suspend fun getMediaFile(mediaSource: MediaSource, mimeType: String?, filename: String?): Result<File> {
                        downloaded += mediaSource.safeUrl
                        return Result.failure(IllegalStateException("Only counted"))
                    }
                }
            },
            context = context,
            callNotificationEventResolver = FakeCallNotificationEventResolver(),
            fallbackNotificationFactory = FallbackNotificationFactory(clock = FakeSystemClock()),
            featureFlagService = FakeFeatureFlagService(),
            notificationText = NotificationText(
                stringProvider = stringProvider,
                permalinkParser = FakePermalinkParser(),
                eventShortName = EventShortName(stringProvider),
            ),
            roomMediaChoiceStoreFactory = store,
        )
    }
}
