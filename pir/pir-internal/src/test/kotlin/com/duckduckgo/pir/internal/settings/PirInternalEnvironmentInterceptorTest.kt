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

package com.duckduckgo.pir.internal.settings

import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

class PirInternalEnvironmentInterceptorTest {

    private val store: PirInternalSettingsDataStore = mock()
    private val interceptor = PirInternalEnvironmentInterceptor(store)

    @Test
    fun whenStagingThenDbpRequestGoesToStagingHostKeepingPathAndQuery() {
        whenever(store.environment).thenReturn(PirEnvironment.STAGING)

        val proceeded = intercept("https://dbp.duckduckgo.com/dbp/remote/v0?name=all.zip&type=spec")

        assertEquals("https://dbp-staging.duckduckgo.com/dbp/remote/v0?name=all.zip&type=spec", proceeded.url.toString())
    }

    @Test
    fun whenStagingThenDbpRequestKeepsMethodHeadersAndTags() {
        whenever(store.environment).thenReturn(PirEnvironment.STAGING)
        val tag = Any()
        val original = Request.Builder()
            .url("https://dbp.duckduckgo.com/dbp/em/v0/generate")
            .header("Authorization", "bearer token")
            .tag(Any::class.java, tag)
            .build()

        val proceeded = intercept(original)

        assertEquals("dbp-staging.duckduckgo.com", proceeded.url.host)
        assertEquals("bearer token", proceeded.header("Authorization"))
        assertSame(tag, proceeded.tag(Any::class.java))
    }

    @Test
    fun whenProductionThenDbpRequestIsUnchanged() {
        whenever(store.environment).thenReturn(PirEnvironment.PRODUCTION)
        val original = Request.Builder().url("https://dbp.duckduckgo.com/dbp/remote/v0/main_config.json").build()

        val proceeded = intercept(original)

        assertSame(original, proceeded)
    }

    @Test
    fun whenRequestIsNotForDbpThenItIsUnchangedAndStoreIsNotRead() {
        val original = Request.Builder().url("https://duckduckgo.com/dbp/remote/v0/main_config.json").build()

        val proceeded = intercept(original)

        assertSame(original, proceeded)
        verifyNoInteractions(store)
    }

    private fun intercept(url: String): Request = intercept(Request.Builder().url(url).build())

    private fun intercept(request: Request): Request {
        val chain: Interceptor.Chain = mock()
        whenever(chain.request()).thenReturn(request)
        whenever(chain.proceed(any())).thenAnswer { invocation ->
            Response.Builder()
                .request(invocation.getArgument(0))
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .build()
        }

        interceptor.intercept(chain)

        val captor = argumentCaptor<Request>()
        verify(chain).proceed(captor.capture())
        return captor.firstValue
    }
}
