/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.telement.room

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.telement.room.OwnReadReceipt
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoom
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.A_USER_ID
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rustcomponents.sdk.Receipt
import org.matrix.rustcomponents.sdk.ReceiptThread
import org.matrix.rustcomponents.sdk.ReceiptType
import org.matrix.rustcomponents.sdk.UserReceipt

class OwnReadReceiptsTest {
    private val requested = mutableListOf<Pair<ReceiptThread, ReceiptType>>()

    @Test
    fun `a thread's receipts are the ones on it and the ones for the whole room, public and private`() = runTest {
        val thread = ReceiptThread.Thread(A_THREAD_ID.value)
        val room = aRoom(
            thread to ReceiptType.READ to UserReceipt(AN_EVENT_ID.value, Receipt(timestamp = 10u)),
            ReceiptThread.Unthreaded to ReceiptType.READ_PRIVATE to UserReceipt(AN_EVENT_ID_2.value, Receipt(timestamp = null)),
        )
        assertThat(room.loadOwnReadReceipts(A_USER_ID, A_THREAD_ID)).containsExactly(
            OwnReadReceipt(AN_EVENT_ID, timestamp = 10),
            OwnReadReceipt(AN_EVENT_ID_2, timestamp = null),
        )
        assertThat(requested).containsExactly(
            thread to ReceiptType.READ,
            thread to ReceiptType.READ_PRIVATE,
            ReceiptThread.Unthreaded to ReceiptType.READ,
            ReceiptThread.Unthreaded to ReceiptType.READ_PRIVATE,
        )
    }

    @Test
    fun `the receipts for the messages outside threads are the main timeline's and the whole room's`() = runTest {
        val room = aRoom(ReceiptThread.Main to ReceiptType.READ to UserReceipt(AN_EVENT_ID.value, Receipt(timestamp = 10u)))
        assertThat(room.loadOwnReadReceipts(A_USER_ID, threadId = null)).containsExactly(OwnReadReceipt(AN_EVENT_ID, timestamp = 10))
        assertThat(requested.map { it.first }.toSet()).containsExactly(ReceiptThread.Main, ReceiptThread.Unthreaded)
    }

    private fun aRoom(vararg receipts: Pair<Pair<ReceiptThread, ReceiptType>, UserReceipt>) = FakeFfiRoom(
        loadUserReceiptLambda = { receiptType, thread, userId ->
            assertThat(userId).isEqualTo(A_USER_ID.value)
            requested.add(thread to receiptType)
            receipts.toMap()[thread to receiptType]
        },
    )
}
