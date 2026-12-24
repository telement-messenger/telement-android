/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushstore.impl.telement

import com.google.common.truth.Truth.assertThat
import dev.hloth.telement.libraries.wire.parseJsonObject
import io.element.android.libraries.pushstore.api.telement.NotificationSwitch
import kotlinx.serialization.json.JsonObject
import org.junit.Test

class NotificationSwitchTest {
    private val saysOn = settings("""{"is_silenced":false}""")
    private val saysOff = settings("""{"is_silenced":true}""")

    @Test
    fun `the settings count, whatever was last set here`() {
        for (isOnHere in listOf(true, false)) {
            assertThat(NotificationSwitch(isOnHere).isOn(saysOn)).isTrue()
            assertThat(NotificationSwitch(isOnHere).isOn(saysOff)).isFalse()
        }
    }

    @Test
    fun `without settings only this device has set it`() {
        for (settings in listOf(null, settings("{}"), settings("""{"other":1}"""))) {
            assertThat(NotificationSwitch(isOnHere = true).isOn(settings)).isTrue()
            assertThat(NotificationSwitch(isOnHere = false).isOn(settings)).isFalse()
            assertThat(tapped(isOn = false).isOn(settings)).isFalse()
            assertThat(told(isOn = false).isOnNow(settings)).isFalse()
            assertThat(told(isOn = false).caughtUp(settings, newest = saysOn)).isEqualTo(told(isOn = false))
        }
    }

    @Test
    fun `a tap counts over all settings until it is told, whatever they say`() {
        for (isOn in listOf(true, false)) {
            val tapped = tapped(isOn)
            for (settings in listOf(saysOn, saysOff, null)) {
                assertThat(tapped.caughtUp(settings, newest = settings)).isEqualTo(tapped)
                assertThat(tapped.isOn(settings)).isEqualTo(isOn)
                assertThat(tapped.isOnNow(settings)).isEqualTo(isOn)
            }
        }
    }

    @Test
    fun `an on isn't lost to settings from before the off that came before it`() {
        // Off and on again while the homeserver gets only the off
        val tapped = NotificationSwitch().tapped(isOn = false, now = 1).tapped(isOn = true, now = 2)

        assertThat(tapped.caughtUp(saysOn, newest = saysOff).isOn(saysOff)).isTrue()
    }

    @Test
    fun `a told tap ends when the settings have it, and what comes after it counts then`() {
        val back = told(isOn = false).caughtUp(saysOff)

        assertThat(back).isEqualTo(NotificationSwitch(isOnHere = false, lastTap = null))
        assertThat(back.isOn(saysOn)).isTrue()
    }

    @Test
    fun `a told tap counts over older settings, but not over the same ones that the homeserver has now`() {
        val told = told(isOn = false)

        assertThat(told.isOn(saysOn)).isFalse()
        for (newest in listOf(null, saysOff)) {
            assertThat(told.caughtUp(saysOn, newest)).isEqualTo(told)
        }
        assertThat(told.caughtUp(saysOn, newest = saysOn).isOn(saysOn)).isTrue()
    }

    @Test
    fun `what the homeserver has now is newer than a tap that it had`() {
        assertThat(told(isOn = true).isOnNow(saysOff)).isFalse()
        assertThat(told(isOn = false).isOnNow(saysOn)).isTrue()
    }

    @Test
    fun `telling an older tap doesn't tell a newer one`() {
        val first = tapped(isOn = true)
        val last = first.tapped(isOn = false, now = 2).tapped(isOn = true, now = 3)

        assertThat(last.told(checkNotNull(first.lastTap))).isEqualTo(last)
    }

    private fun tapped(isOn: Boolean) = NotificationSwitch(isOnHere = !isOn).tapped(isOn, now = 1)

    private fun told(isOn: Boolean) = tapped(isOn).let { it.told(checkNotNull(it.lastTap)) }

    private fun settings(json: String): JsonObject = checkNotNull(parseJsonObject(json))
}
