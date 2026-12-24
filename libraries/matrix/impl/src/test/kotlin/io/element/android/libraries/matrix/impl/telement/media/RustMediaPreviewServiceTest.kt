/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.media

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.wire.MediaPreviewContent
import dev.hloth.telement.libraries.wire.WireKeys
import io.element.android.libraries.matrix.api.media.MediaPreviewConfig
import io.element.android.libraries.matrix.api.media.MediaPreviewValue
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiClient
import io.element.android.libraries.matrix.impl.media.RustMediaPreviewService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rustcomponents.sdk.InviteAvatars
import org.matrix.rustcomponents.sdk.MediaPreviewConfigListener
import org.matrix.rustcomponents.sdk.MediaPreviews
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.matrix.rustcomponents.sdk.MediaPreviewConfig as RustMediaPreviewConfig

private const val STABLE = WireKeys.MEDIA_PREVIEW_CONFIG_STABLE
private const val UNSTABLE = WireKeys.MEDIA_PREVIEW_CONFIG_UNSTABLE

@OptIn(ExperimentalCoroutinesApi::class)
class RustMediaPreviewServiceTest {
    private val nothingShows = MediaPreviewConfig(MediaPreviewValue.Off, hideInviteAvatar = true)

    // What the homeserver has, and what the sync has brought of it
    private val homeserver = mutableMapOf<String, String>()
    private val store = mutableMapOf<String, String>()
    private val writes = mutableListOf<Pair<String, String>>()
    private var listener: MediaPreviewConfigListener? = null
    private var isStoreReadable = true
    private var isReachable = true
    private var isReachableForSdk = true
    private var refusedType: String? = null

    @Test
    fun `nothing shows until the choice is read, then everything when there is none`() = runTest {
        createService().mediaPreviewConfigFlow.test {
            assertThat(awaitItem()).isEqualTo(nothingShows)
            assertThat(awaitItem()).isEqualTo(MediaPreviewConfig.DEFAULT)
        }
    }

    @Test
    fun `nothing shows as long as the choice can't be read`() = runTest {
        isStoreReadable = false
        createService().mediaPreviewConfigFlow.test {
            assertThat(awaitItem()).isEqualTo(nothingShows)
            advanceTimeBy(1.seconds)
            expectNoEvents()

            isStoreReadable = true
            sync(UNSTABLE, """{"media_previews": "private"}""")
            assertThat(awaitItem()).isEqualTo(MediaPreviewConfig(MediaPreviewValue.Private, hideInviteAvatar = false))
        }
    }

    @Test
    fun `a notification gets the choice the last sync left, though nothing follows it`() = runTest {
        store[UNSTABLE] = """{"media_previews": "off"}"""
        val service = createService()

        assertThat(service.getStoredMediaPreviewConfig().getOrThrow().mediaPreviewValue).isEqualTo(MediaPreviewValue.Off)
        store[UNSTABLE] = """{"media_previews": "private"}"""
        assertThat(service.getStoredMediaPreviewConfig().getOrThrow().mediaPreviewValue).isEqualTo(MediaPreviewValue.Private)
        isStoreReadable = false
        assertThat(service.getStoredMediaPreviewConfig().isFailure).isTrue()
    }

    @Test
    fun `without a choice, a notification gets the default only when there was a sync`() = runTest {
        assertThat(createService().getStoredMediaPreviewConfig().isFailure).isTrue()

        store[WireKeys.PUSH_RULES] = "{}"
        assertThat(createService().getStoredMediaPreviewConfig().getOrThrow()).isEqualTo(MediaPreviewConfig.DEFAULT)
    }

    @Test
    fun `the stable event counts, whichever changes last`() = runTest {
        store[STABLE] = """{"media_previews": "off", "invite_avatars": "on"}"""
        createService().mediaPreviewConfigFlow.test {
            assertThat(awaitItem()).isEqualTo(nothingShows)
            assertThat(awaitItem()).isEqualTo(MediaPreviewConfig(MediaPreviewValue.Off, hideInviteAvatar = false))

            sync(UNSTABLE, """{"media_previews": "on", "invite_avatars": "off"}""")
            advanceTimeBy(1.seconds)
            expectNoEvents()

            sync(STABLE, """{"media_previews": "private"}""")
            assertThat(awaitItem()).isEqualTo(MediaPreviewConfig(MediaPreviewValue.Private, hideInviteAvatar = false))
        }
    }

    @Test
    fun `an empty stable event counts as absent, and what isn't understood as the default`() = runTest {
        store[STABLE] = "{}"
        store[UNSTABLE] = """{"media_previews": "sometimes", "invite_avatars": "off"}"""
        createService().mediaPreviewConfigFlow.test {
            assertThat(awaitItem()).isEqualTo(nothingShows)
            assertThat(awaitItem()).isEqualTo(MediaPreviewConfig(MediaPreviewValue.On, hideInviteAvatar = true))
        }
    }

    @Test
    fun `a change goes under the unstable name alone and counts at once`() = runTest {
        homeserver[UNSTABLE] = """{"media_previews":"on","invite_avatars":"off"}"""
        store += homeserver
        val service = createService()
        service.mediaPreviewConfigFlow.test {
            skipItems(1)
            assertThat(awaitItem()).isEqualTo(MediaPreviewConfig(MediaPreviewValue.On, hideInviteAvatar = true))

            assertThat(service.setMediaPreviewValue(MediaPreviewValue.Off).isSuccess).isTrue()

            assertThat(awaitItem()).isEqualTo(MediaPreviewConfig(MediaPreviewValue.Off, hideInviteAvatar = true))
        }
        assertThat(writes).containsExactly(UNSTABLE to """{"media_previews":"off","invite_avatars":"off"}""")
    }

    @Test
    fun `a change goes under both names where the stable one exists, from its content`() = runTest {
        homeserver[STABLE] = """{"media_previews":"private","invite_avatars":"off","org.example":1}"""
        homeserver[UNSTABLE] = """{"media_previews":"on"}"""

        assertThat(createService().setHideInviteAvatars(false).isSuccess).isTrue()

        val content = """{"media_previews":"private","invite_avatars":"on","org.example":1}"""
        assertThat(writes).containsExactly(UNSTABLE to content, STABLE to content).inOrder()
    }

    @Test
    fun `an empty stable event is never filled, and the other choice stays`() = runTest {
        homeserver[STABLE] = "{}"
        homeserver[UNSTABLE] = """{"media_previews":"on","invite_avatars":"off"}"""

        assertThat(createService().setMediaPreviewValue(MediaPreviewValue.Private).isSuccess).isTrue()

        assertThat(writes).containsExactly(UNSTABLE to """{"media_previews":"private","invite_avatars":"off"}""")
    }

    @Test
    fun `the first choice of all is written alone`() = runTest {
        assertThat(createService().setMediaPreviewValue(MediaPreviewValue.Off).isSuccess).isTrue()

        assertThat(writes).containsExactly(UNSTABLE to """{"media_previews":"off"}""")
    }

    @Test
    fun `asks through the SDK where its own requests fail, and keeps what the SDK doesn't give`() = runTest {
        isReachable = false
        store[STABLE] = """{"invite_avatars":"on","org.example":1}"""
        // Hidden on another device since
        homeserver[STABLE] = """{"invite_avatars":"off","org.example":1}"""

        assertThat(createService().setMediaPreviewValue(MediaPreviewValue.Off).isSuccess).isTrue()

        val content = """{"invite_avatars":"off","org.example":1,"media_previews":"off"}"""
        assertThat(writes).containsExactly(UNSTABLE to content, STABLE to content).inOrder()
    }

    @Test
    fun `a choice of another device stays, however old the synced one is`() = runTest {
        isReachable = false
        store[UNSTABLE] = """{"media_previews":"off","invite_avatars":"on"}"""
        homeserver += store
        val service = createService()
        assertThat(service.setMediaPreviewValue(MediaPreviewValue.On).isSuccess).isTrue()

        // Put back elsewhere, and the sync still has the text from before both
        homeserver += store
        assertThat(service.setHideInviteAvatars(true).isSuccess).isTrue()

        assertThat(homeserver[UNSTABLE]).isEqualTo("""{"media_previews":"off","invite_avatars":"off"}""")
    }

    @Test
    fun `writes nothing when the homeserver can't be asked at all`() = runTest {
        isReachable = false
        isReachableForSdk = false
        store[UNSTABLE] = """{"media_previews":"on"}"""

        assertThat(createService().setHideInviteAvatars(true).isFailure).isTrue()

        assertThat(writes).isEmpty()
    }

    @Test
    fun `two choices made at the same time both stay`() = runTest {
        for (stable in listOf(null, """{"media_previews":"on","invite_avatars":"on"}""")) {
            for (isAskable in listOf(true, false)) {
                isReachable = isAskable
                homeserver.clear()
                homeserver[UNSTABLE] = """{"media_previews":"on","invite_avatars":"on"}"""
                stable?.let { homeserver[STABLE] = it }
                store.clear()
                store += homeserver
                val service = createService()

                val choices = listOf(
                    async { service.setMediaPreviewValue(MediaPreviewValue.Off) },
                    async { service.setHideInviteAvatars(true) },
                )

                assertThat(choices.awaitAll().all { it.isSuccess }).isTrue()
                val both = """{"media_previews":"off","invite_avatars":"off"}"""
                assertThat(homeserver).isEqualTo(if (stable == null) mapOf(UNSTABLE to both) else mapOf(UNSTABLE to both, STABLE to both))
            }
        }
    }

    @Test
    fun `a refused write is a failure and changes nothing here`() = runTest {
        homeserver[STABLE] = """{"media_previews":"on"}"""
        store += homeserver
        for (type in listOf(UNSTABLE, STABLE)) {
            refusedType = type
            val service = createService()
            service.mediaPreviewConfigFlow.test {
                skipItems(1)
                assertThat(awaitItem()).isEqualTo(MediaPreviewConfig.DEFAULT)

                assertThat(service.setMediaPreviewValue(MediaPreviewValue.Off).isFailure).isTrue()

                advanceTimeBy(1.seconds)
                expectNoEvents()
            }
        }
    }

    private fun sync(type: String, content: String) {
        store[type] = content
        checkNotNull(listener).onChange(null)
    }

    private fun TestScope.createService() = RustMediaPreviewService(
        sessionCoroutineScope = backgroundScope,
        sessionDispatcher = StandardTestDispatcher(testScheduler),
        innerClient = FakeFfiClient(
            accountDataResult = { type ->
                check(isStoreReadable) { "The store can't be read" }
                store[type]
            },
            setAccountDataResult = { type, content ->
                check(type != refusedType) { "The homeserver refused" }
                writes += type to content
                homeserver[type] = content
            },
            subscribeToMediaPreviewConfigResult = { listener = it },
            fetchMediaPreviewConfigResult = {
                check(isReachableForSdk) { "Offline" }
                MediaPreviewContent.of(homeserver[STABLE], homeserver[UNSTABLE])?.let { content ->
                    RustMediaPreviewConfig(
                        mediaPreviews = MediaPreviews.entries.find { it.name.lowercase() == MediaPreviewContent.mediaPreviews(content) },
                        inviteAvatars = if (MediaPreviewContent.hidesInviteAvatars(content)) InviteAvatars.OFF else InviteAvatars.ON,
                    )
                }
            },
        ),
        fetchAccountData = { type ->
            delay(100.milliseconds)
            if (isReachable) Result.success(homeserver[type]) else Result.failure(IllegalStateException("Offline"))
        },
    )
}
