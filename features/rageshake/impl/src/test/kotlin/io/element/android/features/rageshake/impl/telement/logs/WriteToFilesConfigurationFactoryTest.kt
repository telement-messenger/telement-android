/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.rageshake.impl.telement.logs

import com.google.common.truth.Truth.assertThat
import io.element.android.features.rageshake.api.logs.createWriteToFilesConfiguration
import io.element.android.libraries.matrix.api.tracing.WriteToFilesConfiguration
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WriteToFilesConfigurationFactoryTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `a build that isn't debuggable writes no log files`() {
        val cacheDirectory = temporaryFolder.newFolder("cache")

        val configuration = createWriteToFilesConfiguration(cacheDirectory, isDebuggable = false)

        assertThat(configuration).isEqualTo(WriteToFilesConfiguration.Disabled)
        assertThat(File(cacheDirectory, "logs2").exists()).isFalse()
    }

    @Test
    fun `a debuggable build writes its log files to the logs2 folder of the cache`() {
        val cacheDirectory = temporaryFolder.newFolder("cache")

        val configuration = createWriteToFilesConfiguration(cacheDirectory, isDebuggable = true)

        assertThat(configuration).isInstanceOf(WriteToFilesConfiguration.Enabled::class.java)
        assertThat((configuration as WriteToFilesConfiguration.Enabled).directory).isEqualTo(File(cacheDirectory, "logs2").absolutePath)
        assertThat(File(cacheDirectory, "logs2").isDirectory).isTrue()
    }
}
