/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.homeserver

/** The homeserver answered a request of [HomeserverApi] with an error. Holds nothing else of the request or the answer, as it ends up in the log. */
internal class HomeserverException(
    status: Int,
    errorCode: String?,
) : Exception("The homeserver answered " + listOfNotNull(status, errorCode).joinToString(" "))
