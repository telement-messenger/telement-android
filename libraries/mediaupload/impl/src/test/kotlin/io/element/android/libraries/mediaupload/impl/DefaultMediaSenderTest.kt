/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaupload.impl

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.androidutils.file.OutgoingFiles
import io.element.android.libraries.androidutils.file.TempDirectory
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.media.AudioInfo
import io.element.android.libraries.matrix.api.media.FileInfo
import io.element.android.libraries.matrix.api.media.ImageInfo
import io.element.android.libraries.matrix.api.media.MediaUploadHandler
import io.element.android.libraries.matrix.api.room.IntentionalMention
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.media.FakeMediaUploadHandler
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.timeline.FakeTimeline
import io.element.android.libraries.mediaupload.api.MediaOptimizationConfig
import io.element.android.libraries.mediaupload.api.MediaOptimizationConfigProvider
import io.element.android.libraries.mediaupload.api.MediaPreProcessor
import io.element.android.libraries.mediaupload.api.MediaUploadInfo
import io.element.android.libraries.mediaupload.test.FakeMediaPreProcessor
import io.element.android.libraries.preferences.api.store.VideoCompressionPreset
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.seconds

class DefaultMediaSenderTest : RobolectricTest() {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val mediaOptimizationConfig = MediaOptimizationConfig(
        compressImages = true,
        videoCompressionPreset = VideoCompressionPreset.STANDARD,
    )

    @Test
    fun `given an attachment when sending it the preprocessor always runs`() = runTest {
        val preProcessor = FakeMediaPreProcessor()
        val sender = createDefaultMediaSender(
            preProcessor = preProcessor,
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendFileLambda = lambdaRecorder<
                        File,
                        FileInfo,
                        String?,
                        String?,
                        List<IntentionalMention>,
                        EventId?,
                        Result<FakeMediaUploadHandler>,
                        > { _, _, _, _, _, _ ->
                        Result.success(FakeMediaUploadHandler())
                    }
                },
            )
        )

        val uri = Uri.parse("content://image.jpg")
        sender.sendMedia(uri = uri, mimeType = MimeTypes.Jpeg, mediaOptimizationConfig = mediaOptimizationConfig)

        assertThat(preProcessor.processCallCount).isEqualTo(1)
    }

    @Test
    fun `given an attachment when sending it the Room will call sendMedia`() = runTest {
        val sendImageResult =
            lambdaRecorder { _: File, _: File?, _: ImageInfo, _: String?, _: String?, _: List<IntentionalMention>, _: EventId? ->
                Result.success(FakeMediaUploadHandler())
            }
        val room = FakeJoinedRoom(
            liveTimeline = FakeTimeline().apply {
                sendImageLambda = sendImageResult
            },
        )
        val sender = createDefaultMediaSender(room = room)

        val uri = Uri.parse("content://image.jpg")
        sender.sendMedia(uri = uri, mimeType = MimeTypes.Jpeg, mediaOptimizationConfig = mediaOptimizationConfig)
    }

    @Test
    fun `given a failure in the preprocessor when sending the whole process fails`() = runTest {
        val preProcessor = FakeMediaPreProcessor().apply {
            givenResult(Result.failure(Exception()))
        }
        val sender = createDefaultMediaSender(preProcessor)

        val uri = Uri.parse("content://image.jpg")
        val result = sender.sendMedia(uri = uri, mimeType = MimeTypes.Jpeg, mediaOptimizationConfig = mediaOptimizationConfig)

        assertThat(result.exceptionOrNull()).isNotNull()
    }

    @Test
    fun `given a failure in the media upload when sending the whole process fails`() = runTest {
        val preProcessor = FakeMediaPreProcessor().apply {
            givenImageResult()
        }
        val sendImageResult =
            lambdaRecorder { _: File, _: File?, _: ImageInfo, _: String?, _: String?, _: List<IntentionalMention>, _: EventId? ->
                Result.failure<FakeMediaUploadHandler>(Exception())
            }
        val room = FakeJoinedRoom(
            liveTimeline = FakeTimeline().apply {
                sendImageLambda = sendImageResult
            },
        )
        val sender = createDefaultMediaSender(
            preProcessor = preProcessor,
            room = room,
        )

        val uri = Uri.parse("content://image.jpg")
        val result = sender.sendMedia(uri = uri, mimeType = MimeTypes.Jpeg, mediaOptimizationConfig = mediaOptimizationConfig)

        assertThat(result.exceptionOrNull()).isNotNull()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `given a cancellation in the media upload when sending the job is cancelled`() = runTest(StandardTestDispatcher()) {
        val sendFileResult =
            lambdaRecorder<File, FileInfo, String?, String?, List<IntentionalMention>, EventId?, Result<FakeMediaUploadHandler>> { _, _, _, _, _, _ ->
                Result.success(FakeMediaUploadHandler())
            }
        val room = FakeJoinedRoom(
            liveTimeline = FakeTimeline().apply {
                sendFileLambda = sendFileResult
            },
        )
        val sender = createDefaultMediaSender(room = room)
        val sendJob = launch {
            val uri = Uri.parse("content://image.jpg")
            sender.sendMedia(uri = uri, mimeType = MimeTypes.Jpeg, mediaOptimizationConfig = mediaOptimizationConfig)
        }
        // Wait until several internal tasks run and the file is being uploaded
        advanceTimeBy(3L)

        // Assert the file is being uploaded
        assertThat(sender.hasOngoingMediaUploads).isTrue()

        // Cancel the coroutine
        sendJob.cancel()

        // Wait for the coroutine cleanup to happen
        advanceTimeBy(1L)

        // Assert the file is not being uploaded anymore
        assertThat(sender.hasOngoingMediaUploads).isFalse()
        sendFileResult.assertions().isCalledOnce()
    }

    @Test
    fun `given a thread, the created timeline is closed once the media is sent`() = runTest {
        val threadedTimeline = FakeTimeline(mode = Timeline.Mode.Thread(A_THREAD_ID)).apply {
            sendFileLambda = { _, _, _, _, _, _ -> Result.success(FakeMediaUploadHandler()) }
        }
        val liveTimeline = FakeTimeline()
        val room = FakeJoinedRoom(
            liveTimeline = liveTimeline,
            createTimelineResult = { Result.success(threadedTimeline) },
        )
        val sender = createDefaultMediaSender(
            room = room,
            timelineMode = Timeline.Mode.Thread(A_THREAD_ID),
        )

        val uri = Uri.parse("content://image.jpg")
        val result = sender.sendMedia(uri = uri, mimeType = MimeTypes.Jpeg, mediaOptimizationConfig = mediaOptimizationConfig)

        assertThat(result.isSuccess).isTrue()
        assertThat(threadedTimeline.closeCounter).isEqualTo(1)
        assertThat(liveTimeline.closeCounter).isEqualTo(0)
    }

    @Test
    fun `given a live timeline, the timeline is not closed once the media is sent`() = runTest {
        val liveTimeline = FakeTimeline().apply {
            sendFileLambda = { _, _, _, _, _, _ -> Result.success(FakeMediaUploadHandler()) }
        }
        val sender = createDefaultMediaSender(room = FakeJoinedRoom(liveTimeline = liveTimeline))

        val uri = Uri.parse("content://image.jpg")
        val result = sender.sendMedia(uri = uri, mimeType = MimeTypes.Jpeg, mediaOptimizationConfig = mediaOptimizationConfig)

        assertThat(result.isSuccess).isTrue()
        assertThat(liveTimeline.closeCounter).isEqualTo(0)
    }

    @Test
    fun `a failure reported by the upload itself is not swallowed`() = runTest {
        var preparedFile: File? = null
        val sender = createDefaultMediaSender(
            preProcessor = aFilePreProcessor { preparedFile = it },
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendFileLambda = { _, _, _, _, _, _ ->
                        Result.success(FakeMediaUploadHandler(Result.failure(RuntimeException("upload failed"))))
                    }
                },
            ),
        )

        val result = sender.sendMedia(uri = Uri.parse("content://image.jpg"), mimeType = MimeTypes.Jpeg, mediaOptimizationConfig = mediaOptimizationConfig)

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).hasMessageThat().isEqualTo("upload failed")
        // It resolved, so the files go even though it did not succeed.
        assertThat(preparedFile?.exists()).isFalse()
    }

    @Test
    fun `a cancelled one-shot send keeps its files for the upload still reading them`() = runTest {
        var preparedFile: File? = null
        val sender = createDefaultMediaSender(
            preProcessor = aFilePreProcessor { preparedFile = it },
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendFileLambda = { _, _, _, _, _, _ ->
                        // uniffi resumes the continuation with the exception, it does not return a failure.
                        Result.success(
                            object : MediaUploadHandler {
                                override suspend fun await(): Result<Unit> = throw CancellationException()
                                override fun cancel() = Unit
                            }
                        )
                    }
                },
            ),
        )

        sender.sendMedia(uri = Uri.parse("content://image.jpg"), mimeType = MimeTypes.Jpeg, mediaOptimizationConfig = mediaOptimizationConfig)

        // The Rust upload is not cancelled with the coroutine, so it may still be reading this.
        assertThat(preparedFile?.exists()).isTrue()
    }

    @Test
    fun `a finished one-shot send releases its files`() = runTest {
        var preparedFile: File? = null
        val sender = createDefaultMediaSender(
            preProcessor = aFilePreProcessor { preparedFile = it },
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendFileLambda = { _, _, _, _, _, _ -> Result.success(FakeMediaUploadHandler()) }
                },
            ),
        )

        sender.sendMedia(uri = Uri.parse("content://image.jpg"), mimeType = MimeTypes.Jpeg, mediaOptimizationConfig = mediaOptimizationConfig)

        assertThat(preparedFile?.exists()).isFalse()
    }

    // Telement: a caption mentions people like a message's text (TL-TML-034)
    @Test
    fun `the mentions of a caption reach the timeline with every kind of media`() = runTest {
        val sent = mutableListOf<List<IntentionalMention>>()
        fun record(intentionalMentions: List<IntentionalMention>): Result<MediaUploadHandler> {
            sent.add(intentionalMentions)
            return Result.success(FakeMediaUploadHandler())
        }
        val preProcessor = FakeMediaPreProcessor()
        val sender = createDefaultMediaSender(
            preProcessor = preProcessor,
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendImageLambda = { _, _, _, _, _, intentionalMentions, _ -> record(intentionalMentions) }
                    sendVideoLambda = { _, _, _, _, _, intentionalMentions, _ -> record(intentionalMentions) }
                    sendAudioLambda = { _, _, _, _, intentionalMentions, _ -> record(intentionalMentions) }
                    sendFileLambda = { _, _, _, _, intentionalMentions, _ -> record(intentionalMentions) }
                },
            ),
        )
        val mentions = listOf(IntentionalMention.User(A_USER_ID))
        suspend fun send() = sender.sendMedia(
            uri = Uri.parse("content://media"),
            mimeType = MimeTypes.Any,
            intentionalMentions = mentions,
            mediaOptimizationConfig = mediaOptimizationConfig,
        )
        send()
        preProcessor.givenImageResult()
        send()
        preProcessor.givenVideoResult()
        send()
        preProcessor.givenAudioResult()
        send()

        assertThat(sent).containsExactly(mentions, mentions, mentions, mentions)
    }

    @Test
    fun `a voice message is sent under Element's file name`() = runTest {
        var sentFile: File? = null
        var sentText: String? = null
        val sender = createDefaultMediaSender(
            preProcessor = anAudioPreProcessor(),
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendVoiceMessageLambda = { file, _, _, _ ->
                        sentFile = file
                        sentText = file.readText()
                        Result.success(FakeMediaUploadHandler())
                    }
                },
            ),
        )

        val result = sender.sendVoiceMessage(uri = Uri.parse("content://voice"), mimeType = MimeTypes.Ogg, waveForm = listOf(0.5f))

        assertThat(result.isSuccess).isTrue()
        assertThat(sentFile?.name).isEqualTo("Voice message.ogg")
        assertThat(sentText).isEqualTo("bytes")
    }

    @Test
    fun `a voice message that can't be renamed is sent as it is`() = runTest {
        var sentText: String? = null
        val sender = createDefaultMediaSender(
            // A folder that isn't empty is in the way of the new name
            preProcessor = anAudioPreProcessor { into -> File(into.newFileNamed("Voice message.ogg"), "folder").mkdirs() },
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendVoiceMessageLambda = { file, _, _, _ ->
                        sentText = file.readText()
                        Result.success(FakeMediaUploadHandler())
                    }
                },
            ),
        )

        sender.sendVoiceMessage(uri = Uri.parse("content://voice"), mimeType = MimeTypes.Ogg, waveForm = listOf(0.5f))

        assertThat(sentText).isEqualTo("bytes")
    }

    private fun anAudioPreProcessor(beforeProcessing: (TempDirectory) -> Unit = {}) = FakeMediaPreProcessor(
        processLambda = { into ->
            beforeProcessing(into)
            val file = into.newFile("ogg").apply { writeText("bytes") }
            Result.success(MediaUploadInfo.Audio(file, AudioInfo(duration = 1.seconds, size = file.length(), mimetype = MimeTypes.Ogg)))
        },
    )

    /** A pre-processor that writes a real file into the directory it is given. */
    private fun aFilePreProcessor(onFileCreated: (File) -> Unit) = FakeMediaPreProcessor(
        processLambda = { into ->
            val file = into.newFileNamed("image.jpg").apply { writeText("bytes") }
            onFileCreated(file)
            Result.success(
                MediaUploadInfo.AnyFile(
                    file = file,
                    fileInfo = FileInfo(mimetype = MimeTypes.Jpeg, size = file.length(), thumbnailInfo = null, thumbnailSource = null),
                )
            )
        },
    )

    private fun createDefaultMediaSender(
        preProcessor: MediaPreProcessor = FakeMediaPreProcessor(),
        room: JoinedRoom = FakeJoinedRoom(),
        timelineMode: Timeline.Mode = Timeline.Mode.Live,
        outgoingFiles: OutgoingFiles = OutgoingFiles(temporaryFolder.root),
        mediaOptimizationConfigProvider: MediaOptimizationConfigProvider = MediaOptimizationConfigProvider { mediaOptimizationConfig },
    ) = DefaultMediaSender(
        preProcessor = preProcessor,
        room = room,
        timelineMode = timelineMode,
        outgoingFiles = outgoingFiles,
        mediaOptimizationConfigProvider = mediaOptimizationConfigProvider,
    )
}
