/*
 * Copyright (c) 2026 DuckDuckGo
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.duckduckgo.common.utils.network

import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedBasicAuthAuthenticatorTest {

    private val credentialsByTypedOnOrigin = mapOf(
        ("https://example.com:443" to "files") to ("user" to "pässword"),
        ("https://norealm.example.com:443" to "") to ("user" to "pass"),
    )

    private val authenticator = SavedBasicAuthAuthenticator { url, realm ->
        credentialsByTypedOnOrigin["${url.scheme}://${url.host}:${url.port}" to realm]
    }

    @Test
    fun whenBasicChallengeWithSavedCredentialsThenAuthorizationIsUtf8BasicCredentials() {
        val challenged = challengedResponse(wwwAuthenticate = "Basic realm=\"files\"")

        assertEquals("Basic dXNlcjpww6Rzc3dvcmQ=", authenticator.authorization(challenged))
    }

    @Test
    fun whenBasicChallengeWithSavedCredentialsThenAuthenticateRetriesSameRequestWithAuthorization() {
        val challenged = challengedResponse(wwwAuthenticate = "Basic realm=\"files\"")

        val retry = authenticator.authenticate(null, challenged)!!

        assertEquals("https://example.com/report.pdf", retry.url.toString())
        assertEquals("Basic dXNlcjpww6Rzc3dvcmQ=", retry.header("Authorization"))
    }

    @Test
    fun whenBasicSchemeIsNotCapitalizedThenAuthorizationIsReturned() {
        val challenged = challengedResponse(wwwAuthenticate = "basic realm=\"files\"")

        assertEquals("Basic dXNlcjpww6Rzc3dvcmQ=", authenticator.authorization(challenged))
    }

    @Test
    fun whenNoCredentialsSavedForRealmThenNull() {
        val challenged = challengedResponse(wwwAuthenticate = "Basic realm=\"other\"")

        assertNull(authenticator.authorization(challenged))
        assertNull(authenticator.authenticate(null, challenged))
    }

    @Test
    fun whenNoCredentialsSavedForHostThenNull() {
        val challenged = challengedResponse(url = "https://other.com/report.pdf", wwwAuthenticate = "Basic realm=\"files\"")

        assertNull(authenticator.authorization(challenged))
    }

    @Test
    fun whenChallengedRequestAlreadyCarriedAuthorizationThenNull() {
        val challenged = challengedResponse(
            wwwAuthenticate = "Basic realm=\"files\"",
            requestAuthorization = "Basic dXNlcjpww6Rzc3dvcmQ=",
        )

        assertNull(authenticator.authorization(challenged))
        assertNull(authenticator.authenticate(null, challenged))
    }

    @Test
    fun whenOnlyDigestChallengeThenNull() {
        val challenged = challengedResponse(wwwAuthenticate = "Digest realm=\"files\", nonce=\"abc\"")

        assertNull(authenticator.authorization(challenged))
    }

    @Test
    fun whenOnlyBearerChallengeThenNull() {
        val challenged = challengedResponse(wwwAuthenticate = "Bearer realm=\"files\"")

        assertNull(authenticator.authorization(challenged))
    }

    @Test
    fun whenNoChallengeThenNull() {
        val challenged = challengedResponse(wwwAuthenticate = null)

        assertNull(authenticator.authorization(challenged))
    }

    @Test
    fun whenProxyAuthenticationRequiredThenNull() {
        val challenged = challengedResponse(code = 407, wwwAuthenticate = null, proxyAuthenticate = "Basic realm=\"files\"")

        assertNull(authenticator.authorization(challenged))
        assertNull(authenticator.authenticate(null, challenged))
    }

    @Test
    fun whenBasicChallengeHasNoRealmThenCredentialsSavedForEmptyRealmAreUsed() {
        val challenged = challengedResponse(url = "https://norealm.example.com/file.zip", wwwAuthenticate = "Basic")

        assertEquals("Basic dXNlcjpwYXNz", authenticator.authorization(challenged))
    }

    @Test
    fun whenPlainHttpOnTheHostChallengesForCredentialsTypedOnHttpsThenNull() {
        val challenged = challengedResponse(url = "http://example.com/report.pdf", wwwAuthenticate = "Basic realm=\"files\"")

        assertNull(authenticator.authorization(challenged))
        assertNull(authenticator.authenticate(null, challenged))
    }

    @Test
    fun whenAnotherPortOnTheHostChallengesThenNull() {
        val challenged = challengedResponse(url = "https://example.com:8443/report.pdf", wwwAuthenticate = "Basic realm=\"files\"")

        assertNull(authenticator.authorization(challenged))
    }

    @Test
    fun whenChallengeFollowsRedirectWithinTheSameOriginThenAuthorizationIsReturned() {
        val challenged = challengedResponse(wwwAuthenticate = "Basic realm=\"files\"", redirectedFrom = listOf("https://example.com/latest"))

        assertEquals("Basic dXNlcjpww6Rzc3dvcmQ=", authenticator.authorization(challenged))
    }

    @Test
    fun whenChallengeFollowsRedirectToPlainHttpThenNull() {
        val challenged = challengedResponse(
            url = "http://example.com/report.pdf",
            wwwAuthenticate = "Basic realm=\"files\"",
            redirectedFrom = listOf("https://example.com/latest"),
        )

        assertNull(authenticator.authorization(challenged))
        assertNull(authenticator.authenticate(null, challenged))
    }

    @Test
    fun whenChallengeFollowsRedirectToAnotherPortThenNull() {
        val challenged = challengedResponse(
            url = "https://example.com:8443/report.pdf",
            wwwAuthenticate = "Basic realm=\"files\"",
            redirectedFrom = listOf("https://example.com/latest"),
        )

        assertNull(authenticator.authorization(challenged))
    }

    @Test
    fun whenChallengeFollowsRedirectFromAnotherHostThenCredentialsTypedOnTheChallengingOriginAreUsed() {
        val challenged = challengedResponse(wwwAuthenticate = "Basic realm=\"files\"", redirectedFrom = listOf("https://other.com/latest"))

        assertEquals("Basic dXNlcjpww6Rzc3dvcmQ=", authenticator.authorization(challenged))
    }

    @Test
    fun whenChallengeFollowsRedirectAwayFromTheOriginTheCredentialsWereTypedOnThenNull() {
        val challenged = challengedResponse(
            url = "https://files.example.com/report.pdf",
            wwwAuthenticate = "Basic realm=\"files\"",
            redirectedFrom = listOf("https://example.com/latest"),
        )

        assertNull(authenticator.authorization(challenged))
    }

    private fun challengedResponse(
        url: String = "https://example.com/report.pdf",
        code: Int = 401,
        wwwAuthenticate: String?,
        proxyAuthenticate: String? = null,
        requestAuthorization: String? = null,
        redirectedFrom: List<String> = emptyList(),
    ): Response {
        val request = Request.Builder().url(url).apply {
            requestAuthorization?.let { header("Authorization", it) }
        }.build()
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("Unauthorized")
            .apply {
                wwwAuthenticate?.let { header("WWW-Authenticate", it) }
                proxyAuthenticate?.let { header("Proxy-Authenticate", it) }
                redirectChain(redirectedFrom + url)?.let { priorResponse(it) }
            }
            .build()
    }

    private fun redirectChain(urls: List<String>): Response? {
        return urls.zipWithNext().fold(null as Response?) { prior, (from, to) ->
            Response.Builder()
                .request(Request.Builder().url(from).build())
                .protocol(Protocol.HTTP_1_1)
                .code(302)
                .message("Found")
                .header("Location", to)
                .priorResponse(prior)
                .build()
        }
    }
}
