/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package dev.hloth.telement.libraries.wire

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LocalNotificationSettingsTest {
    @Test
    fun `the type is the one Desktop and Element Web use, with the device's ID`() {
        assertThat(LocalNotificationSettings.accountDataType("ABCDEFG")).isEqualTo("org.matrix.msc3890.local_notification_settings.ABCDEFG")
    }

    @Test
    fun `only the boolean true silences`() {
        assertThat(LocalNotificationSettings.isSilenced("""{"is_silenced": true}""")).isTrue()
        assertThat(LocalNotificationSettings.isSilenced("""{"is_silenced": false}""")).isFalse()
        assertThat(LocalNotificationSettings.isSilenced("""{"is_silenced": "true"}""")).isFalse()
        assertThat(LocalNotificationSettings.isSilenced("{}")).isFalse()
        assertThat(LocalNotificationSettings.isSilenced("[]")).isFalse()
        assertThat(LocalNotificationSettings.isSilenced("not JSON")).isFalse()
    }
}
