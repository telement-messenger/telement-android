/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.appconfig

object PushConfig {
    /**
     * Telement's push gateway, which encrypts what homeservers send it to the keys in the pusher (TL-NTF-016). Homeservers get this
     * URL with each pusher.
     */
    const val GATEWAY_URL = "https://telement.hloth.dev/_matrix/push/v1/notify"

    /**
     * The gateway's public key, with which push servers check that a push comes from the gateway (VAPID, RFC 8292). It is what
     * `telement-push vapid <file>` prints on the gateway's machine. Another one needs an update of the app.
     */
    const val VAPID_PUBLIC_KEY = "BOO9pusaSBOSvLmfYeb8-_DnXa_ZtjmdCNhNspHYL8UuRddD1ysBXoBW3Zn4RU3UPg-PNomuNe21P8Vs9X2APxQ"
}
