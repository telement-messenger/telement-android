/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package config.telement

/**
 * Telement's release number on the Element X version in Versions.kt, counted from 1: Telement 26.12.3-1 is the first
 * Telement release on Element X 26.12.3. Set it back to 1 when merging an upstream release.
 */
object TelementVersion {
    const val RELEASE_NUMBER = 1
}
