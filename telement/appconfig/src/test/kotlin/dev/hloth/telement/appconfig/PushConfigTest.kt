/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.appconfig

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.math.BigInteger
import kotlin.io.encoding.Base64

class PushConfigTest {
    /** With a mistake in it no phone could register with a push app. */
    @Test
    fun `the VAPID key is a public key of the gateway's kind`() {
        val key = PushConfig.VAPID_PUBLIC_KEY
        assertWithMessage("The VAPID key isn't an uncompressed point in base64url").that(key).matches("B[A-Za-z0-9_-]{86}")

        val point = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).decode(key)
        val x = BigInteger(1, point.copyOfRange(1, 33))
        val y = BigInteger(1, point.copyOfRange(33, 65))
        // On P-256, y² = x³ - 3x + b. A key with a wrong character isn't.
        val p = BigInteger("ffffffff00000001000000000000000000000000ffffffffffffffffffffffff", 16)
        val b = BigInteger("5ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b", 16)
        val expected = (x.pow(3) - x * BigInteger.valueOf(3) + b).mod(p)
        assertWithMessage("The VAPID key isn't a point on P-256").that(y.pow(2).mod(p)).isEqualTo(expected)
    }
}
