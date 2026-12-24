/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.api.telement

import androidx.annotation.StringRes
import dev.hloth.telement.libraries.uistrings.TelementStrings

/** A push app couldn't be set up (TL-NTF-016). */
class DistributorFailure(
    val distributorName: String,
    val reason: Reason,
) : Exception("$distributorName: $reason") {
    /** @property text what the user can do about it; its argument is the name of the push app. */
    enum class Reason(@StringRes val text: Int) {
        NotInTime(TelementStrings.telement_push_service_not_in_time),
        ActionRequired(TelementStrings.telement_push_service_action_required),
        NoNetwork(TelementStrings.telement_push_service_no_network),
        Failed(TelementStrings.telement_push_service_failed),
        EndpointRefused(TelementStrings.telement_push_service_endpoint_refused),
    }
}
