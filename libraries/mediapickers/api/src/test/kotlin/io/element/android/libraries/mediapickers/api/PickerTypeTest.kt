/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediapickers.api

import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test

class PickerTypeTest : RobolectricTest() {
    // Telement: only the pickers of several files are left (TL-CMP-002)
    @Test
    fun `ImageAndVideoMulti - assert types`() {
        val pickerType = PickerType.ImageAndVideoMulti
        assertThat(pickerType.getContract()).isInstanceOf(ActivityResultContracts.PickMultipleVisualMedia::class.java)
        assertThat(pickerType.getDefaultRequest().mediaType).isEqualTo(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
        assertThat(pickerType.getDefaultRequest().isOrderedSelection).isTrue()
    }

    @Test
    fun `FileMulti - assert types`() {
        val pickerType = PickerType.FileMulti(MimeTypes.Images)
        assertThat(pickerType.getContract()).isInstanceOf(ActivityResultContracts.OpenMultipleDocuments::class.java)
        assertThat(pickerType.getDefaultRequest()).isEqualTo(arrayOf(MimeTypes.Images))
    }

    @Test
    fun `CameraPhoto - assert types`() {
        val uri = Uri.parse("file:///tmp/test")
        val pickerType = PickerType.Camera.Photo(uri)
        assertThat(pickerType.getContract()).isInstanceOf(ActivityResultContracts.TakePicture::class.java)
        assertThat(pickerType.getDefaultRequest()).isEqualTo(uri)
    }

    @Test
    fun `CameraVideo - assert types`() {
        val uri = Uri.parse("file:///tmp/test")
        val pickerType = PickerType.Camera.Video(uri)
        assertThat(pickerType.getContract()).isInstanceOf(ActivityResultContracts.CaptureVideo::class.java)
        assertThat(pickerType.getDefaultRequest()).isEqualTo(uri)
    }
}
