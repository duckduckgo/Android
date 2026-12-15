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

package com.duckduckgo.customtabs.impl.service

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.IBinder
import android.support.customtabs.ICustomTabsCallback
import android.support.customtabs.ICustomTabsService
import androidx.browser.customtabs.CustomTabsService
import androidx.browser.customtabs.CustomTabsSessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.di.android.AndroidInjector
import com.duckduckgo.di.android.HasInjector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class DuckDuckGoCustomTabServiceTest {

    // Restricted mode: the process runs with the base Application, e.g. during backup or restore.

    @Test
    fun whenApplicationCannotInjectThenServiceIsStillCreated() {
        val controller = Robolectric.buildService(DuckDuckGoCustomTabService::class.java).create()

        assertNotNull(controller.get())
    }

    @Test
    fun whenApplicationCannotInjectThenNewSessionIsRejected() {
        val client = bindClient()

        assertFalse(client.service.newSession(client.callback))
    }

    @Test
    fun whenApplicationCannotInjectThenClientDisconnectingDoesNotThrow() {
        val client = bindClient()
        client.service.newSession(client.callback)

        client.disconnect()
    }

    @Test
    fun whenApplicationCannotInjectThenOtherCallsKeepTheirResults() {
        val client = bindClient()
        val service = client.service
        val callback = client.callback

        assertTrue(service.warmup(0L))
        assertTrue(service.mayLaunchUrl(callback, Uri.parse("https://example.com"), null, null))
        assertNull(service.extraCommand("command", null))
        assertFalse(service.updateVisuals(callback, null))
        assertFalse(service.requestPostMessageChannel(callback, Uri.parse("https://example.com")))
        assertEquals(CustomTabsService.RESULT_FAILURE_DISALLOWED, service.postMessage(callback, "message", null))
        assertTrue(service.validateRelationship(callback, CustomTabsService.RELATION_HANDLE_ALL_URLS, Uri.parse("https://example.com"), null))
        val purpose = CustomTabsService.FILE_PURPOSE_TRUSTED_WEB_ACTIVITY_SPLASH_IMAGE
        assertFalse(service.receiveFile(callback, Uri.parse("content://example/file"), purpose, null))
    }

    // Normal mode: the Application provides the injector.

    @Test
    @Config(application = InjectingTestApplication::class)
    fun whenApplicationCanInjectThenNewSessionIsAcceptedAndRecordedForTheCallingPackage() {
        val client = bindClient(callerPackages = listOf(CLIENT_PACKAGE))

        assertTrue(client.service.newSession(client.callback))

        assertEquals(listOf(CLIENT_PACKAGE), client.registry.sessions.values.toList())
    }

    @Test
    @Config(application = InjectingTestApplication::class)
    fun whenApplicationCanInjectAndCallerSharesItsUidThenNewSessionIsAcceptedButNotRecorded() {
        val client = bindClient(callerPackages = listOf(CLIENT_PACKAGE, "com.example.sibling"))

        assertTrue(client.service.newSession(client.callback))

        assertTrue(client.registry.sessions.isEmpty())
    }

    @Test
    @Config(application = InjectingTestApplication::class)
    fun whenApplicationCanInjectThenClientDisconnectingClearsItsSession() {
        val client = bindClient(callerPackages = listOf(CLIENT_PACKAGE))
        client.service.newSession(client.callback)

        client.disconnect()

        assertTrue(client.registry.sessions.isEmpty())
    }

    @Test
    @Config(application = InjectingTestApplication::class)
    fun whenApplicationCanInjectThenOtherCallsKeepTheirResults() {
        val client = bindClient()
        val service = client.service
        val callback = client.callback

        assertTrue(service.warmup(0L))
        assertTrue(service.mayLaunchUrl(callback, Uri.parse("https://example.com"), null, null))
        assertNull(service.extraCommand("command", null))
        assertFalse(service.updateVisuals(callback, null))
        assertEquals(CustomTabsService.RESULT_FAILURE_DISALLOWED, service.postMessage(callback, "message", null))
    }

    private fun bindClient(callerPackages: List<String> = emptyList()): Client {
        val application = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(application.packageManager).setPackagesForCallingUid(*callerPackages.toTypedArray())
        val service = Robolectric.buildService(DuckDuckGoCustomTabService::class.java).create().get()
        val binder = service.onBind(Intent(CustomTabsService.ACTION_CUSTOM_TABS_CONNECTION))
        val clientBinder = mock<IBinder>()
        val callback = mock<ICustomTabsCallback>()
        whenever(callback.asBinder()).thenReturn(clientBinder)
        return Client(ICustomTabsService.Stub.asInterface(binder), callback, clientBinder, application as? InjectingTestApplication)
    }

    private class Client(
        val service: ICustomTabsService,
        val callback: ICustomTabsCallback,
        private val clientBinder: IBinder,
        application: InjectingTestApplication?,
    ) {
        val registry: FakeSessionRegistry = application?.registry ?: FakeSessionRegistry()

        fun disconnect() {
            val recipients = argumentCaptor<IBinder.DeathRecipient>()
            verify(clientBinder).linkToDeath(recipients.capture(), any())
            recipients.allValues.forEach { it.binderDied() }
        }
    }

    private companion object {
        const val CLIENT_PACKAGE = "com.example.client"
    }
}

class FakeSessionRegistry : InternalCustomTabsSessionRegistry {
    val sessions = mutableMapOf<CustomTabsSessionToken, String>()

    override fun recordSession(sessionToken: CustomTabsSessionToken, packageName: String) {
        sessions[sessionToken] = packageName
    }

    override fun clearSession(sessionToken: CustomTabsSessionToken) {
        sessions.remove(sessionToken)
    }

    override fun lookupClientPackage(sessionToken: CustomTabsSessionToken): String? = sessions[sessionToken]
}

class InjectingTestApplication : Application(), HasInjector {
    val registry = FakeSessionRegistry()

    override fun injectorFactoryFor(key: Class<*>): AndroidInjector.Factory<*, *> {
        return object : AndroidInjector.Factory<DuckDuckGoCustomTabService, AndroidInjector<DuckDuckGoCustomTabService>> {
            override fun create(instance: DuckDuckGoCustomTabService): AndroidInjector<DuckDuckGoCustomTabService> = ServiceInjector(registry)
        }
    }
}

class ServiceInjector(private val registry: InternalCustomTabsSessionRegistry) : AndroidInjector<DuckDuckGoCustomTabService> {
    override fun inject(instance: DuckDuckGoCustomTabService) {
        instance.sessionRegistry = registry
    }
}
