/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.rageshake.impl.crash

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test
import timber.log.Timber

class VectorUncaughtExceptionHandlerTest : RobolectricTest() {
    @Test
    fun `activate should change the default handler`() {
        val sut = VectorUncaughtExceptionHandler()
        sut.activate()
        assertThat(Thread.getDefaultUncaughtExceptionHandler()).isInstanceOf(VectorUncaughtExceptionHandler::class.java)
    }

    // Telement: the crash is only logged locally and passed on to the previous handler (TL-FND-017)
    @Test
    fun `uncaught exception is logged and passed to the previous handler`() {
        val logs = mutableListOf<String>()
        val tree = object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                logs.add(message)
            }
        }
        val handledExceptions = mutableListOf<Throwable>()
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, throwable -> handledExceptions.add(throwable) }
        Timber.plant(tree)
        try {
            val sut = VectorUncaughtExceptionHandler()
            sut.activate()
            sut.uncaughtException(Thread(), AN_EXCEPTION)
        } finally {
            Timber.uproot(tree)
            Thread.setDefaultUncaughtExceptionHandler(defaultHandler)
        }
        assertThat(handledExceptions).containsExactly(AN_EXCEPTION)
        val fatalLog = logs.single { it.startsWith("FATAL EXCEPTION") }
        assertThat(fatalLog).contains("Memory statuses")
    }
}
