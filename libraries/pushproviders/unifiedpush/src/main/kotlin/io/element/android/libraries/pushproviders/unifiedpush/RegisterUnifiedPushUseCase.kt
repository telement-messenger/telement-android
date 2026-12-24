/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush

import android.content.Context
import dev.hloth.telement.appconfig.PushConfig
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.extensions.mapFailure
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.pushproviders.api.Distributor
import io.element.android.libraries.pushproviders.api.telement.DistributorFailure
import io.element.android.libraries.pushproviders.unifiedpush.registration.EndpointRegistrationHandler
import io.element.android.libraries.pushproviders.unifiedpush.telement.EndpointRefused
import io.element.android.libraries.pushproviders.unifiedpush.telement.RegistrationRefused
import io.element.android.libraries.pushproviders.unifiedpush.telement.SafeKeyManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.unifiedpush.android.connector.UnifiedPush
import org.unifiedpush.android.connector.keys.DefaultKeyManager
import kotlin.time.Duration.Companion.seconds

interface RegisterUnifiedPushUseCase {
    suspend fun execute(distributor: Distributor, clientSecret: String, sessionId: SessionId): Result<Unit>
}

@ContributesBinding(AppScope::class)
class DefaultRegisterUnifiedPushUseCase(
    @ApplicationContext private val context: Context,
    private val endpointRegistrationHandler: EndpointRegistrationHandler,
) : RegisterUnifiedPushUseCase {
    override suspend fun execute(distributor: Distributor, clientSecret: String, sessionId: SessionId): Result<Unit> {
        // Telement: a failure names the push app and the reason, so the user knows what to do (TL-NTF-016)
        return runCatchingExceptions {
            UnifiedPush.saveDistributor(context, distributor.value)
            // This will trigger the callback
            // VectorUnifiedPushMessagingReceiver.onNewEndpoint
            UnifiedPush.register(
                context = context,
                instance = clientSecret,
                messageForDistributor = sessionId.value,
                vapid = PushConfig.VAPID_PUBLIC_KEY,
                keyManager = SafeKeyManager(DefaultKeyManager(context)),
            )
            // Wait for VectorUnifiedPushMessagingReceiver.onNewEndpoint to proceed
            val registration = withTimeoutOrNull(30.seconds) {
                endpointRegistrationHandler.state.first { it.clientSecret == clientSecret }
            } ?: throw DistributorFailure(distributor.name, DistributorFailure.Reason.NotInTime)
            registration.result.getOrThrow()
        }.mapFailure {
            when (it) {
                is RegistrationRefused -> it.toDistributorFailure(distributor.name)
                is EndpointRefused -> DistributorFailure(distributor.name, DistributorFailure.Reason.EndpointRefused)
                else -> it
            }
        }
    }
}
