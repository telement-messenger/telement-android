/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.tests.konsist.telement

import com.google.common.truth.Truth.assertThat
import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.verify.assertTrue
import org.junit.Test
import java.io.File

class TelementModulesTest {
    private val telementHeader = """
        \A/\*
         \* Copyright 20\d\d((, |-)20\d\d)? .+
         \*
         \* SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
         \* Please see LICENSE files in the repository root for full details\.
         \*/
        """.trimIndent().toRegex()

    @Test
    fun `Kotlin files in Telement's modules are in dev_hloth_telement packages`() {
        Konsist
            .scopeFromProject()
            .files
            .filter { it.isInTelementModule() && it.isKotlin() }
            .also { assertThat(it).isNotEmpty() }
            .assertTrue {
                val packageName = it.packagee?.name.orEmpty()
                packageName == "dev.hloth.telement" || packageName.startsWith("dev.hloth.telement.")
            }
    }

    @Test
    fun `files in Telement's modules carry only Telement's license header`() {
        Konsist
            .scopeFromProject()
            .files
            .filter { it.isInTelementModule() }
            .also { assertThat(it).isNotEmpty() }
            .assertTrue {
                it.text.startsWithTelementHeader() && "LicenseRef-Element-Commercial" !in it.text
            }
    }

    @Test
    fun `Telement's Kotlin files in upstream modules are in a telement package`() {
        Konsist
            .scopeFromProject()
            .files
            .filter { !it.isInTelementModule() && it.isKotlin() && it.text.startsWithTelementHeader() }
            .also { assertThat(it).isNotEmpty() }
            .assertTrue {
                "telement" in it.packagee?.name.orEmpty().split('.')
            }
    }

    @Test
    fun `the GitHub mirror has no files but Telement's to run`() {
        val files = File(Konsist.projectRootPath, ".github").walk().filter { it.isFile }.map { it.name }.toList()
        assertThat(files).isEmpty()
    }

    private fun KoFileDeclaration.isInTelementModule() = moduleName.startsWith("telement/")

    private fun KoFileDeclaration.isKotlin() = nameWithExtension.endsWith(".kt")

    private fun String.startsWithTelementHeader() = telementHeader.containsMatchIn(this)
}
