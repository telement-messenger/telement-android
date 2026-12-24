/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.test.telement

import dev.hloth.telement.libraries.pushcrypto.WebPushKeys
import kotlin.io.encoding.Base64

/**
 * Pushes that telement-push 638f3d3 has made of homeservers' notifies with its own code, in base64url as Firebase gets them. They
 * are encrypted to the example phone of RFC 8291, whose keys are in the RFC.
 */
object GatewayMessages {
    const val CLIENT_SECRET = "7a1ffbf6-5e3b-4c0a-9d3e-3c2f0f6b8d11"

    /** Of `!aRoomId:domain` and `$anEventId`, with 3 unread. */
    const val EVENT =
        "bZyaVVpGtANSZo_LZZ9qagAAEABBBBRALaTdLRSLPwCWfBxCya7VAlvU0wFr2g-uGAHEdcyZyyXqOMwtH5Pgxw89xpevQQCgqwNtpKJdyMVG7_B44ILB73mMrTFQQ3r5F2dce8P21nrE" +
        "Xqp5XhPX9j4WPnIRn1ZIq2iMayeao88memSTO5hxWz_WmxagT44Oh-dfezlN-jwQIctdSpT8m5c4LyVxwnA4wNUVlqmO0yMVfJIb61EFoWnSmUhsUiyGwOtjQ7YoOSdWt2F1cMjr97A-" +
        "ipfesRWZCOqoEsYEJeEWM52m0PiYvxoCZWeGD-Zh-iJGKSsE_O6UuHy92oxc9YzZefGxkitXdB-WalWr40t291MFQcfYb851oHPOd4Gx2HFJkmQ0PqFFUfnjPWvn49z-YtLbn6rMPzQT" +
        "kqpRfQcOfY1P03lm92zzFHUsiqYDVkMs3F2RL5e1R_qhgmjsDMvFdX5P9qYkLxvt-VgTixT5jJP606dmgEq3K34AHSMGSc5YsF4qknn6Aox17h0sTniQaQHUwGlFuvQH4GNypQZtPqpD" +
        "7jNwA7Zfv6G7X4oua1YFtMORr6nJpEaAUe52Nz81GhFMOjRMy9YAVrwmvzwfY5-aLPKI0uagWjMaDxzv_v8x4eCScako2QCtQLu--10nB90zkvk-4SaB5cdNX884WyGk4x2aIh4Z4PP5" +
        "9rUovuW1j9pi1uW7GOCJRVucNCA880bVUuPRtPIv066w19ufLt5_HvzvMoj_RAFycV9q0wtzOl3yD3gwJ0tbAySBxJElLjsJonxvkXwL7oCqJD48PsewHTuu2OrrVsDrX-Xw20dyATVu" +
        "tmiBvA3yxJnw-lK2knrRCbrtt769iEjK15JPOkKdm8dVYAfZu0HHzdGZ_3ThNk0WH2h5K_8x9e5Oxs222MOo7zx6rHCiGnGk6v84M3XaHTUiWwYsq2FGt3zu2B7VQCYymoYVRwIjIp0s" +
        "Pzu6KwnXx0zDPzeSMF95d9SzeOi0YFq2Deu4Ui7eWLO_GpFfW9_RraKXsZEFjkSsNDfSUi3S6pEiydTrr1CEy1gkl-jzV5lHLo16wkW023X0D6rky5LsWh30rtMogOFx3MdizIcIM3-L" +
        "1SBjheYb3fTruRDwoknFBVBscVe_fwX6dXCxOvL2y5N7EFsGyyN3oU1Cx1JDbokGf26CwMIYOp4Z73T5GBMAd6_COhC2JIc3p_yacQhpYK-UTHqou8YlAwxzd7w8BFVVXYxozXuVpetu" +
        "qdZWBoeHHb_ZuZeyW1WJdJCDo1N15c7WuRkDHnCrxoIcBbcurv1hK0xdShHWFKABRJjeLXn0WpG33Mk2b9x22jAInyy5r_JPioostETG5A7TbzseUH9q9JlOfexiVoED_O7TCCQKctfD" +
        "V_C_imn1lVwIc6t3-4jJHp-IE9Ld51J33R7QTan4vZPUxngQf01jTiV0U-nMy-_YytgNuQw7a-VZPIlYLdsLDEW2CY9Ui7ttMJnvsg"

    /** The same event. The homeserver didn't say how many are unread. */
    const val EVENT_WITHOUT_UNREAD =
        "6lqRFntfvNAv89lMiPKxMgAAEABBBNroyrnUa31V5X6fdEZE-LEpT2a0koZls6HqfwYoDJjgeTz4dl71xKQlf0YIoAmdLqEOu2R1lmiZ0GYajRSe_fqDheYBin-L_PT0CihwMi6M_UFA" +
        "VqN15qVxMmqmXhRu8afH2XUVRmQX1WlYXjCuA4h64Dp44NaCenfb_po0xk0bDj7hyLaw56Gc-hpA_qBQsomTHFDN20S8H7a-TZyF38RF-tNFi4OBy_DBPnvFDd8Y7A-yyTiAlup6v7io" +
        "i0gDdtMUM1yzwTM2_7jvkDPvZG_IDUYQAAqu0Oq-QHzt5gfe24KKFI5aJs1kkpA19phMboyPz09eayvylxLhGjuAIDbwQ9K7k757j0FSq0BSVHGazdDrDCCy28P7wErumVS0abgyteZu" +
        "ADeWwzo999Gels8iPWdKOSCdzFggd-f78Zuo3htrjuc8LE1Y-70ZJ0fwN9CKNS7Xb_uKmpV4rMbyQfPfz-bv80uYH3zIcyoXxsXrKyoc7_JwEhjbCRWhqCTzXqIbX9B_3P-aaWCpMMug" +
        "ki7eQSr5Jqt5w3Yuud4WWtbkEFoZ6ySMiRN4DqRXLKb9bVvHEjDeVXxf-UHKbHuZ2ArXEL5vEpl7ZClUJaU6YgZdmolVLLlnKhikj2dXI3nmvwWvSZYiaCG0uaJyB4Heyio-5_4ycXqo" +
        "eIK6G5Dt-UaRBbT3iwjvYTwPOY1KXw2ATpHMYfF7npxKrsDNrJRMYAwx6u-0ww4JBHfBArEng40V9-rayTS4LX46-4MkvsV4EfWQPn9drHrqNXRfoy_w36xzNXvM6YgKYg7UsUpaarzV" +
        "vDIRPm-sCZu0ADV814UUw32yUT7qcPIhn88Lu1L7yyvzxeNgJUnChbuV9G_sJgvGR3swiQmbf8O3hAGiHjlYc8PBzSlWWD7YlM0SWVFhKtR6Psk_peEHmbNJc7Lx5SNIxZP7SOcGtNn6" +
        "ALTsud_BXs1YQug14vLxoz0nNZiURpLpGXyFY-YhEq305FDHyNIZqKfgLp8V5U9Ip2oMv0g9FVM1XYLg0Ss8Affu8E4aywujaACIqDu911utePrQExRbLx5JcugPUYO6EVIEXXgTz9bx" +
        "SuQSHPaLMLXXRd3Z43sETHXji7EJ4sxsRkjHJk_zD1fF4OEcRtpDWEdC5oXc5BB3OdTcW5kl1kUjFiau-nuLZJbNyzyTGMiGMl-JdfQW63W_JFAinTgl1kfrVooi7U9Gix4O5BoIM4Jx" +
        "9_NXTVeJoeeAQhwgUpjx13USAKqCIJMvcKfwsuvPxIkAWhSzRV4xoz5PTR0Rfsm8iHJ8tsEv_ns0ASC2kjcCcB5i1_wAhDIDX6qpzP2KiGQnDK9YrnX2MUZCcvVZSzKrA24Vb-xOk5M6" +
        "KpDPlqNh_-Hwv4P6LdH8pqwIkDg-17i2w0ZAk_TZ2pxFMLRYUren4_b9ebOgnO-KEsqr9AzRdVycHZAc5RW2HQ3gGvod-7bWnUgQ_w"

    /** Everything is read, for which Synapse sends no number. */
    const val COUNTS =
        "7LsGrvfpE5I9kQZvrHBUgQAAEABBBOfCgl5NBQDlT3URFuzJyXdKbaKcEysJPD8NkyNvf4ovnK0fYdMSgc3NkUpJK68i8Z4-ycMZTKEs5AAet50fJGWFPJvNlpqB1xikgfjz2NVCLMFC" +
        "tSTYzJxf7OYfmz7pWwMnNZBC3QqkFDhffmmyAo5ICuUW2KgWOrXSAR5DxCXmuVcbQoAQxmhN2xzJg9KKB-DBkjXtCNV0zM_0FsymZjijMpcoXk0TP6y4S593IdVc2CnQCXDm47skH9tj" +
        "VSfyT3o--iPosPxXS0oH9-k84aeFzNewSuXmPP4fP3CA2FSurOhPcxcRAaCFLiiGIHMIuFdBEROURaNsufT1AXI8O_aVzGXxISeVFFxF9f0oY4uGEUCebXkBV8yS23zIdfGPN7I5pww4" +
        "MiU47hctS3Al7g_g0zAI0NHrltAal2j8BmOY1OvzfFdvmgz3dSyTXsnFJRpF9OdnQ5HXR8G_tKOkpCdO-NvEjybYHkkKSHRVigPkwcUATH5BsaB043ZfKovolt5CCIKDbLbjPit5LiOP" +
        "sjuMUXCN-Ad4InehOFHny4o5GhQp2Ljqslj2jphFPuPt_Q49tUa302QsnNfg08CfnzH9cf_Tm7KRsJtiI6utNh0Dl6O2JCcp3YWJ88bTAURpAAg99Zfzp3SgOBpYqZICXf15YQexKmam" +
        "UGr65KJhndvK9Z-zSFjWQBoj3XZaj5BgZwRY_zwwGOPx3M4Jd17Y2tHZRTJMInUGWTLYB2KyEcPHa5gdNS2M0SKKB6egSxJXIGtb0qNmLywoBZ9LaYD6OYP2PMF8qZlpbVHzBeI-t0L-" +
        "GWoP2OtleeNn5iiYwvhxJG3lcW99i6MCo2IaIitbESw-xXKcDgOjJHk-XHkd5DH8LknLqIz3FjQoYw55SJvb7WQJHxcv2psf97814Sd8jzVM2q7rQrSfBp3tsj604zwKfe3vcR8BGDzY" +
        "GgzDqWzqKNbKxJgiRd_RhQP-JG3TTpVYA_GJoMefc26kI6Vfu8hcjBkEdA8172EvdePmc9rjVLFXp5dH37qRtq5X8W-0Bx-FpD5ZFk0PBKwtoliyPOgbX46PqiU94XocR4pZKYZxxzBI" +
        "Puiz6_z0rR9f4dvISV8Z86pwOdOz1ZooevQIbfRTNCIC1G_Lo9NXp6K9jKlwfO_jt4DTzA02Uxwk4retN4E-1QQmJFk7Nl3XWFyaJI53r5SFlvP_E0LHhM0hF9Z8gBAydp2g-wqM_jXy" +
        "wUfIhDQh6ty-K09R6kFIHm2B475sGiZ1_DTWMQgUXOaTfg6wFTJGckiq2Kkz4fHEe-_9KVcHm46Y9ZVw0-bS62CjexhZ1ZmZruzoJW6xG-OywlGXtOwdRPXtz4rSwTA7JRucFvciWfxk" +
        "cDtoKXs7QfdTiPwurT_eHoz4MNF11Y_Jxre4j0s6ttoBZcdK--Aa7F0GCqyq_7c9iR4Rnvaz_FPg2w3TLMlwCT7oOfJ5-45sXfK7Rw"

    /** The longest there is: a client secret of 64 characters "s", two IDs of 255 bytes, and 2147483647 unread. */
    const val LONGEST =
        "xY19J4Jr5tNT2hNxEa5qlAAAEABBBDGNYqMmZ_lp2w6BC-B3x89_x4TKGsVUh1oRgMkUQ7ePgtqNQNWXD2JPukLt-7oQlTqA2IcVAhnmiDXdcnBZSmzczurSunfs2BVsHhtOdNRaDkvF" +
        "p3KkHmk_55-TLwNeHL8Romf6ZeuF-IMRrpL4yOoEsGkfbRf3v9Dsv1VrwlpfvkR12H2DOS9I7qY0hY_VaIsrUE8mSHnm0w_8qozSReIOY2PI1RKKpjK1173xRejWkrE7aAMDB6HuQafy" +
        "b2csOsfC_NonQ2um2Nq-6h5ae2JIq2EuVIK6cvZjBW2ElvSKu3bCv1ZTi9V1Sly4DyCQWIdXezYuTfplZvhcehIj-21qMkITYKZgk7FS5go58uLbVASMKCUclCo7F247BxJjKfkEO6U0" +
        "ZuNrFHoma6jVnMiqQwoED1C54i9JVPiDgUx6t1nRl1oQcnA61bmjo-1zSx8kBW5i8N4WZv8MHMAdOl9ocK-F4bX2hnI6_lqhuxQ0AwxAvU6wdDTRi50lw-Me1zqIKNZ6cu0glsfldQ9u" +
        "fetBAGpJvn9oRrZf2bmJYJECgahSyIMkuDY5F7EvQlXE4ESCQmnw_nuhCIZ42VyOzAiN1-O89z_rak1yBBc2jN40L4ni07E7Ana0-uJSf4mIMp1bk9O_RW5SkDd1rbqub9DKCM5RMe8i" +
        "jRUz2wr9IXdrRGh6sV4tSv9Q16mSP0HdmPdDVtivSvGoNJTe5wo6i9zez39mGu8j1iWAO5BptuIAcE5fp5URCDA18JwmRWSgY9ggDBsUHx70-_mpZOJrgI3EmDI57giHnHStYxtXpI22" +
        "0XidDIVt-xDg2xY3X3FOiWPC_hhgK-SxW9EVmiGV8bsaXTjD9ghxHmsBukDoibg9bIJy0rrJeQJjYo9L8Ac4tlwbLuVI5g_yCg1KFGz3xxDPuckdySI78htKQ82W-p_ObCSnIeFRZyoa" +
        "W_eQ84nrLlZYX6XoCUKX9bPhiwhuOUHpBlWfbIUyePN1d0fecRwOH1TZGMtqUJH-sVWlaQjPbEKctMByetvEtjoLKAO3_xr_Gu1vQQGXQOmx2a-MjbDMDMMyJFfI2eRhf70smS3dUYGa" +
        "qSkroynQuNMmjC7WV9WOiEhDba5FAzR4mDx8Z7XATqFtAQdrmFpWztJeLWPkvsfQC3VZjGp0rBVjCOb0ewbF8uFbObgCyg7ieg0_tmfSpY-2jh20X4CpYbf_yRfw0HJqvt4c6ierAn-A" +
        "S-mZ5-uy7H8o-PyVvluqzR2hKwD2DFjKwc4tzUEMklxeBDE6ymoITxR-TzX5VGxqK3G_f87r4sgvf1ctOQXpkyLlGD30KkvEIzFB-ow4c5HB1Qdl2_3ae6exOB4JYCxVjcijCbgsS5Pv" +
        "SFsR4ZZyuryw0K-kZO0mnbegi7FZONMFjeeV_bD3gqgoQWMXOM3tiXvTCxQ5DtTPOFcXC9Pt-g9PSqOjy4Dys0k2XE-cQ4oLjvE5_g"

    /** RFC 8291's own example. It says "When I grow up, I want to be a watermelon". */
    const val RFC_8291 =
        "DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95bQpu6cVPTpK4Mqgkf1CXz" +
        "tLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN"

    /** The authentication secret, the public key and the private key, in the format of [WebPushKeys]. */
    private const val PHONE =
        "BTBZMqHH6r4Tts7J_aSIggQlcbK-zf3jYFUarx7Q9M02bBHOvlVfiby3sYalMzkXMWjs4uvgGFl70wR5uG48j47O1XfKWRh-kkaZDbaCAIsOMEECAQAwEwYHKoZIzj0CAQYIKoZIzj0D" +
        "AQcEJzAlAgEBBCCrV1enDdSlPlU6a79x_-_qKHTsB6azeePEj4laAtwz3g"

    fun phone(): WebPushKeys = checkNotNull(WebPushKeys.decode(decode(PHONE)))

    fun decode(message: String): ByteArray = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).decode(message)
}
