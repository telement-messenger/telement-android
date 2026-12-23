/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush.telement

import io.element.android.libraries.pushproviders.api.telement.DistributorFailure
import org.unifiedpush.android.connector.FailedReason

/** The push app answered that it can't register Telement (TL-NTF-016). */
class RegistrationRefused(val reason: FailedReason) : Exception("Registration failed. Reason: $reason") {
    fun toDistributorFailure(distributorName: String) = DistributorFailure(
        distributorName = distributorName,
        reason = when (reason) {
            FailedReason.ACTION_REQUIRED -> DistributorFailure.Reason.ActionRequired
            FailedReason.NETWORK -> DistributorFailure.Reason.NoNetwork
            FailedReason.INTERNAL_ERROR,
            FailedReason.VAPID_REQUIRED -> DistributorFailure.Reason.Failed
        },
    )
}
