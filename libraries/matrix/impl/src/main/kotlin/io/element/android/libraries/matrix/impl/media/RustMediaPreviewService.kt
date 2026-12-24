/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.media

import dev.hloth.telement.libraries.wire.MediaPreviewContent
import dev.hloth.telement.libraries.wire.WireKeys
import io.element.android.libraries.core.extensions.mapCatchingExceptions
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.media.MediaPreviewConfig
import io.element.android.libraries.matrix.api.media.MediaPreviewService
import io.element.android.libraries.matrix.api.media.MediaPreviewValue
import io.element.android.libraries.matrix.api.media.telement.mediaPreviewValueOf
import io.element.android.libraries.matrix.api.media.telement.wireValue
import io.element.android.libraries.matrix.impl.util.mxCallbackFlow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import org.matrix.rustcomponents.sdk.Client
import org.matrix.rustcomponents.sdk.InviteAvatars
import org.matrix.rustcomponents.sdk.MediaPreviewConfigListener
import org.matrix.rustcomponents.sdk.MediaPreviews
import org.matrix.rustcomponents.sdk.MediaPreviewConfig as RustMediaPreviewConfig

class RustMediaPreviewService(
    sessionCoroutineScope: CoroutineScope,
    private val sessionDispatcher: CoroutineDispatcher,
    private val innerClient: Client,
    private val fetchAccountData: suspend (String) -> Result<String?>,
) : MediaPreviewService {
    // One write at a time, as each starts from the content before it and the other choice would get lost
    private val writing = Mutex()
    private val writtenConfigs = MutableSharedFlow<MediaPreviewConfig>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    // Telement: until the choice is read, nothing shows. It is read here, as the SDK gives whichever of the two types changed last (TL-MED-009)
    override val mediaPreviewConfigFlow: StateFlow<MediaPreviewConfig> =
        merge(
            innerClient.getMediaPreviewConfigChanges().onStart { emit(Unit) }.mapNotNull { storedContent().map { content -> content.toConfig() }.getOrNull() },
            writtenConfigs,
        )
            .stateIn(sessionCoroutineScope, started = SharingStarted.Lazily, initialValue = HIDDEN_UNTIL_KNOWN)

    override suspend fun fetchMediaPreviewConfig(): Result<MediaPreviewConfig?> = withContext(sessionDispatcher) {
        runCatchingExceptions {
            innerClient.fetchMediaPreviewConfig()?.into()
        }
    }

    override suspend fun setMediaPreviewValue(mediaPreviewValue: MediaPreviewValue): Result<Unit> {
        return write { MediaPreviewContent.withMediaPreviews(it, mediaPreviewValue.wireValue) }
    }

    override suspend fun setHideInviteAvatars(hide: Boolean): Result<Unit> {
        return write { MediaPreviewContent.withInviteAvatarsHidden(it, hide) }
    }

    override suspend fun getStoredMediaPreviewConfig(): Result<MediaPreviewConfig> = withContext(sessionDispatcher) {
        storedContent().mapCatchingExceptions { content ->
            // Nothing at all means the default only once there was a sync. The flow can't tell the two apart, as the SDK says nothing when the
            // first sync brings no choice.
            check(content != null || innerClient.accountData(WireKeys.PUSH_RULES) != null) { "The account data was never synced" }
            content.toConfig()
        }
    }

    private suspend fun storedContent(): Result<JsonObject?> = withContext(sessionDispatcher) {
        runCatchingExceptions {
            MediaPreviewContent.of(
                stable = innerClient.accountData(WireKeys.MEDIA_PREVIEW_CONFIG_STABLE),
                unstable = innerClient.accountData(WireKeys.MEDIA_PREVIEW_CONFIG_UNSTABLE),
            )
        }
    }

    /**
     * Writes the change under the unstable name, the only one Element Web reads, and under the stable one where that exists, as it wins
     * there. The SDK writes only the first and starts from the stable content even when it is empty, which loses the other choice.
     */
    private suspend fun write(change: (JsonObject) -> JsonObject): Result<Unit> = withContext(sessionDispatcher) {
        writing.withLock {
            runCatchingExceptions {
                val (stable, unstable) = newestContents()
                val content = change(stable ?: unstable ?: JsonObject(emptyMap()))
                // The stable one last: as long as it isn't written, the old choice counts here too
                innerClient.setAccountData(WireKeys.MEDIA_PREVIEW_CONFIG_UNSTABLE, content.toString())
                if (stable != null) {
                    innerClient.setAccountData(WireKeys.MEDIA_PREVIEW_CONFIG_STABLE, content.toString())
                }
                content.toConfig()
            }
                // It counts from now on, not only once the sync brings it
                .map { writtenConfigs.emit(it) }
        }
    }

    /** What the homeserver has under the stable and the unstable name. */
    private suspend fun newestContents(): Pair<JsonObject?, JsonObject?> = runCatchingExceptions {
        val stable = fetchAccountData(WireKeys.MEDIA_PREVIEW_CONFIG_STABLE).getOrThrow()
        val unstable = fetchAccountData(WireKeys.MEDIA_PREVIEW_CONFIG_UNSTABLE).getOrThrow()
        MediaPreviewContent.contentOf(stable) to MediaPreviewContent.contentOf(unstable)
    }.getOrElse {
        // The SDK's requests get through where Telement's own fail, as over plain http. But it gives only the two choices, so the rest comes from the
        // last sync.
        val newest = innerClient.fetchMediaPreviewConfig()
        val stable = MediaPreviewContent.contentOf(innerClient.accountData(WireKeys.MEDIA_PREVIEW_CONFIG_STABLE))
        val unstable = MediaPreviewContent.contentOf(innerClient.accountData(WireKeys.MEDIA_PREVIEW_CONFIG_UNSTABLE))
        if (stable == null) null to newest.over(unstable) else newest.over(stable) to unstable
    }

    private fun RustMediaPreviewConfig?.over(content: JsonObject?): JsonObject? {
        var result = content
        this?.mediaPreviews?.let { result = MediaPreviewContent.withMediaPreviews(result ?: JsonObject(emptyMap()), it.into().wireValue) }
        this?.inviteAvatars?.let { result = MediaPreviewContent.withInviteAvatarsHidden(result ?: JsonObject(emptyMap()), it == InviteAvatars.OFF) }
        return result
    }

    private companion object {
        val HIDDEN_UNTIL_KNOWN = MediaPreviewConfig(mediaPreviewValue = MediaPreviewValue.Off, hideInviteAvatar = true)
    }
}

private fun JsonObject?.toConfig(): MediaPreviewConfig {
    if (this == null) return MediaPreviewConfig.DEFAULT
    return MediaPreviewConfig(
        mediaPreviewValue = mediaPreviewValueOf(MediaPreviewContent.mediaPreviews(this)) ?: MediaPreviewValue.DEFAULT,
        hideInviteAvatar = MediaPreviewContent.hidesInviteAvatars(this),
    )
}

private fun RustMediaPreviewConfig.into(): MediaPreviewConfig {
    return MediaPreviewConfig(
        mediaPreviewValue = mediaPreviews.into(),
        hideInviteAvatar = inviteAvatars == InviteAvatars.OFF
    )
}

private fun Client.getMediaPreviewConfigChanges() = mxCallbackFlow<Unit> {
    subscribeToMediaPreviewConfig(object : MediaPreviewConfigListener {
        override fun onChange(mediaPreviewConfig: RustMediaPreviewConfig?) {
            trySend(Unit)
        }
    }).also {
        // In case it changed before the subscription
        trySend(Unit)
    }
}.conflate()

private fun MediaPreviews?.into(): MediaPreviewValue {
    return when (this) {
        null -> MediaPreviewValue.DEFAULT
        MediaPreviews.ON -> MediaPreviewValue.On
        MediaPreviews.OFF -> MediaPreviewValue.Off
        MediaPreviews.PRIVATE -> MediaPreviewValue.Private
    }
}
