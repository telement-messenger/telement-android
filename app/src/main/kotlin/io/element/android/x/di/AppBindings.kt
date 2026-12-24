/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.x.di

import dev.hloth.telement.libraries.mediavisibility.api.RoomMediaChoiceStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import io.element.android.features.callnative.api.NativeCallScreenHost
import io.element.android.features.lockscreen.api.LockScreenEntryPoint
import io.element.android.features.lockscreen.api.LockScreenService
import io.element.android.features.migration.api.MigrationEntryPoint
import io.element.android.libraries.core.meta.BuildMeta
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.matrix.api.platform.InitPlatformService
import io.element.android.libraries.matrix.api.tracing.TracingService
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import io.element.android.libraries.push.api.PushService
import io.element.android.services.appnavstate.api.AppNavigationStateService

@ContributesTo(AppScope::class)
interface AppBindings {
    fun snackbarDispatcher(): SnackbarDispatcher

    fun tracingService(): TracingService

    fun platformService(): InitPlatformService

    fun lockScreenService(): LockScreenService

    fun preferencesStore(): AppPreferencesStore

    fun migrationEntryPoint(): MigrationEntryPoint

    fun lockScreenEntryPoint(): LockScreenEntryPoint

    fun featureFlagService(): FeatureFlagService

    fun pushService(): PushService // Telement: it has to exist from the app's start on (TL-NTF-016)

    fun buildMeta(): BuildMeta

    fun appNavigationStateService(): AppNavigationStateService // Telement: whether the main screen is visible (TL-NTF-001)

    fun roomMediaChoiceStoreFactory(): RoomMediaChoiceStore.Factory

    /** For `ElementXApplication`, which the native call screen asks for its host. */
    fun nativeCallScreenHost(): NativeCallScreenHost
}
