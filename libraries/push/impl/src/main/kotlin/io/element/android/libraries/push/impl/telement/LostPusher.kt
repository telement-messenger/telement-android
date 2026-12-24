/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.telement

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.push.impl.BuildConfig
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import io.element.android.libraries.pushstore.api.telement.RegisteredPusher
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

/** A registration waits for the homeserver's answer. */
private val ANSWER_TIME = 10.seconds

/**
 * A homeserver drops the pusher when the push gateway rejects its push key, and tells nobody (TL-NTF-016). Nothing would arrive
 * from then on, so this device asks for it at most once a day, and when the app has been updated.
 */
@Inject
class LostPusher(
    private val userPushStoreFactory: UserPushStoreFactory,
    private val appInstallTime: AppInstallTime,
    private val clock: SystemClock,
) {
    /** Whether the homeserver says that it doesn't have the pusher any more. One that another session has turned off isn't lost. */
    suspend fun isLost(matrixClient: MatrixClient): Boolean {
        val userPushStore = userPushStoreFactory.getOrCreate(matrixClient.sessionId)
        val pushKey = userPushStore.getCurrentRegisteredPushKey() ?: return false
        val pusher = userPushStore.getRegisteredPusher()?.takeIf { it.isDue() } ?: return false
        val isThere = withTimeoutOrNull(ANSWER_TIME) { matrixClient.pushersService.hasHttpPusher(pushKey, BuildConfig.PUSHER_APP_ID) }
            ?.onFailure { Timber.w(it, "Failed to look for the pusher") }
            ?.getOrNull()
            ?: return false
        if (isThere) {
            userPushStore.updateRegisteredPusher { if (it == pusher) pusher.copy(seenAt = clock.epochMillis()) else it }
        }
        // Another one may have been registered meanwhile
        return !isThere && userPushStore.getRegisteredPusher() == pusher
    }

    private fun RegisteredPusher.isDue(): Boolean {
        val now = clock.epochMillis()
        // An install time after now is from a clock that was wrong, and would make it due for good
        return appInstallTime.epochMillis() in seenAt + 1..now || now - seenAt !in 0..1.days.inWholeMilliseconds
    }
}

/** When this version of the app was installed, by an update or anew. */
fun interface AppInstallTime {
    fun epochMillis(): Long
}

@ContributesBinding(AppScope::class)
class DefaultAppInstallTime(
    @ApplicationContext private val context: Context,
) : AppInstallTime {
    override fun epochMillis(): Long = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
}
