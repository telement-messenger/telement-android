/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.widget

import org.matrix.rustcomponents.sdk.WidgetCapabilities
import org.matrix.rustcomponents.sdk.WidgetEventFilter

internal const val RAGESHAKE_REQUEST_EVENT_TYPE = "org.matrix.rageshake_request"

/**
 * Removes the reading and sending of rageshake requests, with which Element Call asks the other call members for bug
 * reports. Telement sends no bug reports, so it refuses them without asking the user (TL-DAT-019).
 */
internal fun WidgetCapabilities.withoutRageshakeRequests(): WidgetCapabilities = copy(
    read = read.filterNot { it.isRageshakeRequest() },
    send = send.filterNot { it.isRageshakeRequest() },
)

private fun WidgetEventFilter.isRageshakeRequest(): Boolean =
    this is WidgetEventFilter.MessageLikeWithType && eventType == RAGESHAKE_REQUEST_EVENT_TYPE
