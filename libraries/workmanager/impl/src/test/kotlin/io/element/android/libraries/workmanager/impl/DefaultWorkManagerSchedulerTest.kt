/*
 * Copyright (c) 2025 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.workmanager.impl

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.WorkRequest
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.sessionstorage.test.observer.FakeSessionObserver
import io.element.android.libraries.workmanager.api.WorkManagerRequestBuilder
import io.element.android.libraries.workmanager.api.WorkManagerRequestType
import io.element.android.libraries.workmanager.api.WorkManagerRequestWrapper
import io.element.android.libraries.workmanager.api.WorkManagerWorkerType
import io.element.android.libraries.workmanager.api.workManagerTag
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.spyk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultWorkManagerSchedulerTest {
    @Test
    fun `starts observing sessions on init to remove work for logged out sessions`() = runTest {
        val sessionId = "@session1:matrix.org"
        val sessionObserver = FakeSessionObserver()

        val workManager = spyk<WorkManager>()

        DefaultWorkManagerScheduler(
            lazyWorkManager = lazy { workManager },
            sessionObserver = sessionObserver,
        )

        // We remove the session
        sessionObserver.onSessionDeleted(sessionId)

        runCurrent()

        // The session is now gone and work associated with the session is cancelled
        verify { workManager.cancelAllWorkByTag("notifications-$sessionId") }
    }

    @Test
    fun `submit builds the request and enqueues it`() = runTest {
        val workManager = spyk<WorkManager>()

        val scheduler = DefaultWorkManagerScheduler(
            lazyWorkManager = lazy { workManager },
            sessionObserver = FakeSessionObserver(),
        )

        scheduler.submit(FakeWorkManagerRequestBuilder())

        verify { workManager.enqueue(any<List<WorkRequest>>()) }
    }

    @Test
    fun `submit won't do anything if building the work request fails`() = runTest {
        val workManager = spyk<WorkManager>()

        val scheduler = DefaultWorkManagerScheduler(
            lazyWorkManager = lazy { workManager },
            sessionObserver = FakeSessionObserver(),
        )

        scheduler.submit(FakeWorkManagerRequestBuilder(result = Result.failure(IllegalStateException("Test error"))))

        verify(exactly = 0) { workManager.enqueue(any<List<WorkRequest>>()) }
    }

    // Telement: a new push doesn't wait for an older one's retry (TL-NTF-016)
    @Test
    fun `work to append replaces work that waits to retry`() = runTest {
        assertThat(policyWith(aWorkInfo(runAttemptCount = 1))).isEqualTo(ExistingWorkPolicy.REPLACE)
    }

    @Test
    fun `work is appended to work that hasn't run yet, or when none waits`() = runTest {
        assertThat(policyWith(aWorkInfo(runAttemptCount = 0))).isEqualTo(ExistingWorkPolicy.APPEND_OR_REPLACE)
        assertThat(policyWith(null)).isEqualTo(ExistingWorkPolicy.APPEND_OR_REPLACE)
    }

    @Test
    fun `any other policy is kept, without looking at the work there is`() = runTest {
        val queries = mutableListOf<WorkQuery>()
        val workManager = aWorkManager(emptyList(), queries)
        submitUnique(workManager, ExistingWorkPolicy.KEEP)
        verify { workManager.enqueueUniqueWork(A_WORK_NAME, ExistingWorkPolicy.KEEP, workRequest) }
        assertThat(queries).isEmpty()
    }

    /** The policy that work to append is enqueued with, when [waiting] is all that waits under its name. */
    private suspend fun policyWith(waiting: WorkInfo?): ExistingWorkPolicy {
        val queries = mutableListOf<WorkQuery>()
        val workManager = aWorkManager(listOfNotNull(waiting), queries)
        submitUnique(workManager, ExistingWorkPolicy.APPEND_OR_REPLACE)
        // Running work isn't asked for: what is appended to it runs right after it
        assertThat(queries.single().uniqueWorkNames).containsExactly(A_WORK_NAME)
        assertThat(queries.single().states).containsExactly(WorkInfo.State.ENQUEUED)
        val policy = slot<ExistingWorkPolicy>()
        verify { workManager.enqueueUniqueWork(A_WORK_NAME, capture(policy), workRequest) }
        return policy.captured
    }

    private suspend fun submitUnique(workManager: WorkManager, policy: ExistingWorkPolicy) {
        val wrapper = WorkManagerRequestWrapper(workRequest, WorkManagerWorkerType.Unique(A_WORK_NAME, policy))
        DefaultWorkManagerScheduler(
            lazyWorkManager = lazy { workManager },
            sessionObserver = FakeSessionObserver(),
        ).submit(FakeWorkManagerRequestBuilder(Result.success(listOf(wrapper))))
    }

    private fun aWorkManager(workInfos: List<WorkInfo>, queries: MutableList<WorkQuery>) = mockk<WorkManager> {
        every { getWorkInfosFlow(capture(queries)) } returns flowOf(workInfos)
        every { enqueueUniqueWork(any<String>(), any(), any<OneTimeWorkRequest>()) } returns mockk()
    }

    private fun aWorkInfo(runAttemptCount: Int) = WorkInfo(
        id = UUID.randomUUID(),
        state = WorkInfo.State.ENQUEUED,
        tags = emptySet(),
        runAttemptCount = runAttemptCount,
    )

    @Test
    fun `cancel will cancel all pending work for a session id`() = runTest {
        val workManager = spyk<WorkManager>()

        val scheduler = DefaultWorkManagerScheduler(
            lazyWorkManager = lazy { workManager },
            sessionObserver = FakeSessionObserver(),
        )

        val sessionId = SessionId("@alice:matrix.org")
        val tagToRemove = workManagerTag(sessionId, WorkManagerRequestType.NOTIFICATION_SYNC)
        val mockSessionA = mockk<WorkRequest> {
            every { tags } returns setOf(tagToRemove)
        }
        scheduler.submit(FakeWorkManagerRequestBuilder(result = Result.success(listOf(WorkManagerRequestWrapper(mockSessionA)))))

        scheduler.cancel(sessionId)

        verify { workManager.cancelAllWorkByTag(tagToRemove) }
    }
}

private const val A_WORK_NAME = "aWorkName"

private val workRequest = OneTimeWorkRequest.Builder(FakeWorker::class.java).build()

private class FakeWorkManagerRequestBuilder(
    private val result: Result<List<WorkManagerRequestWrapper>> = Result.success(listOf(WorkManagerRequestWrapper(workRequest))),
) : WorkManagerRequestBuilder {
    override suspend fun build(): Result<List<WorkManagerRequestWrapper>> {
        return result
    }
}

internal class FakeWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = Result.success()
}
