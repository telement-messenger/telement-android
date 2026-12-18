/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.login.impl.accesscontrol

import com.google.common.truth.Truth.assertThat
import io.element.android.features.enterprise.test.FakeEnterpriseService
import io.element.android.features.login.impl.changeserver.AccountProviderAccessException
import io.element.android.libraries.matrix.api.accountprovider.AccountProvider
import io.element.android.libraries.matrix.test.AN_ACCOUNT_PROVIDER
import io.element.android.libraries.matrix.test.AN_ACCOUNT_PROVIDER_2
import io.element.android.libraries.matrix.test.AN_ACCOUNT_PROVIDER_URL
import io.element.android.libraries.matrix.test.accountprovider.anAccountProviderManaged
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test

class DefaultAccountProviderAccessControlTest {
    /**
     * The account provider the assertions are run against: its server name is the title reported by the exceptions,
     * its base url is what the enterprise service is queried with.
     */
    private fun anAccountProviderUnderTest() = anAccountProviderManaged(
        serverName = AN_ACCOUNT_PROVIDER,
        baseUrl = AN_ACCOUNT_PROVIDER_URL,
    )

    // Telement: the test names no longer mention the Element Pro check, which is gone (TL-FND-018)
    @Test
    fun `should allow using an allowed account provider`() = runTest {
        val accessControl = createDefaultAccountProviderAccessControl(
            isAllowedToConnectToAccountProvider = true,
            enterpriseService = FakeEnterpriseService(
                isAllowedToConnectToAccountProviderResult = { true },
            ),
        )
        accessControl.expectAllowed()
    }

    @Test
    fun `should not allow using an account provider that is not allowed`() {
        val accessControl = createDefaultAccountProviderAccessControl(
            isAllowedToConnectToAccountProvider = false,
            allowedAccountProviders = listOf(anAccountProviderManaged(serverName = AN_ACCOUNT_PROVIDER_2)),
            enterpriseService = FakeEnterpriseService(
                isAllowedToConnectToAccountProviderResult = { false },
                accountProviderAllowListResult = { listOf(anAccountProviderManaged(serverName = AN_ACCOUNT_PROVIDER_2)) },
            ),
        )
        accessControl.expectUnauthorizedAccountProviderException()
    }

    private fun createDefaultAccountProviderAccessControl(
        isAllowedToConnectToAccountProvider: Boolean = false,
        allowedAccountProviders: List<AccountProvider> = emptyList(),
        enterpriseService: FakeEnterpriseService = FakeEnterpriseService(
            isAllowedToConnectToAccountProviderResult = { isAllowedToConnectToAccountProvider },
            accountProviderAllowListResult = { allowedAccountProviders },
        )
    ) = DefaultAccountProviderAccessControl(
        enterpriseService = enterpriseService,
    )

    private fun DefaultAccountProviderAccessControl.expectUnauthorizedAccountProviderException() {
        val exception = assertThrows(AccountProviderAccessException.UnauthorizedAccountProviderException::class.java) {
            runTest {
                assertIsAllowedToConnectToAccountProvider(anAccountProviderUnderTest())
            }
        }
        assertThat(exception.unauthorisedAccountProviderTitle).isEqualTo(AN_ACCOUNT_PROVIDER)
        assertThat(exception.authorisedAccountProviderTitles).containsExactly(AN_ACCOUNT_PROVIDER_2)
        runTest {
            assertThat(
                isAllowedToConnectToAccountProvider(anAccountProviderUnderTest())
            ).isFalse()
        }
    }

    private suspend fun DefaultAccountProviderAccessControl.expectAllowed() {
        // If no exception is thrown, the test passes
        assertIsAllowedToConnectToAccountProvider(anAccountProviderUnderTest())
        runTest {
            assertThat(
                isAllowedToConnectToAccountProvider(anAccountProviderUnderTest())
            ).isTrue()
        }
    }
}
