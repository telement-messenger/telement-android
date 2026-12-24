/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.pushcrypto

import com.google.crypto.tink.apps.fixed_webpush.WebPushHybridDecrypt
import com.google.crypto.tink.subtle.EllipticCurves
import io.element.android.libraries.core.data.tryOrNull
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import kotlin.io.encoding.Base64

private const val AUTH_SIZE = 16
private const val POINT_SIZE = 65

private val curve = EllipticCurves.CurveType.NIST_P256
private val base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

/**
 * The keys that Web Push messages are encrypted to (RFC 8291). UnifiedPush's connector has its own, one set for each account. These
 * are for Firebase, as the connector keeps none without a registration with a push app (TL-NTF-016).
 */
class WebPushKeys private constructor(
    private val privateKey: ECPrivateKey,
    private val publicPoint: ByteArray,
    private val auth: ByteArray,
) {
    val publicKeySet = PushKeySet(p256dh = base64.encode(publicPoint), auth = base64.encode(auth))

    /** What a push says. Null when it isn't for these keys, or not as its sender has made it. */
    fun decrypt(message: ByteArray): ByteArray? = tryOrNull {
        WebPushHybridDecrypt.Builder()
            .withRecipientPrivateKey(privateKey)
            .withRecipientPublicKey(publicPoint)
            .withAuthSecret(auth)
            .build()
            .decrypt(message, null)
    }

    /** All of them, the private one included, for [decode]. To be encrypted before it is stored. */
    fun encode(): ByteArray = auth + publicPoint + privateKey.encoded

    companion object {
        fun generate(): WebPushKeys {
            val keyPair = EllipticCurves.generateKeyPair(curve)
            val publicKey = keyPair.public as ECPublicKey
            return WebPushKeys(
                privateKey = keyPair.private as ECPrivateKey,
                publicPoint = EllipticCurves.pointEncode(curve, EllipticCurves.PointFormatType.UNCOMPRESSED, publicKey.w),
                auth = ByteArray(AUTH_SIZE).also(SecureRandom()::nextBytes),
            )
        }

        fun decode(encoded: ByteArray): WebPushKeys? = tryOrNull {
            val privateKey = encoded.copyOfRange(AUTH_SIZE + POINT_SIZE, encoded.size)
            WebPushKeys(
                privateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(privateKey)) as ECPrivateKey,
                publicPoint = encoded.copyOfRange(AUTH_SIZE, AUTH_SIZE + POINT_SIZE),
                auth = encoded.copyOfRange(0, AUTH_SIZE),
            )
        }
    }
}
