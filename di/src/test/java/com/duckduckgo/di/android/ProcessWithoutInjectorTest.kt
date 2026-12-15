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

package com.duckduckgo.di.android

import android.app.Activity
import android.app.Application
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowProcess

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class ProcessWithoutInjectorTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun whenActivityHasNoInjectorThenItsIntentIsHandedToRelaunchActivityAndTheProcessIsKilled() {
        val source = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .setClassName(context, InjectingActivity::class.java.name)
            .putExtra("key", "value")
            .putExtra("nested", Intent("nested"))

        val controller = Robolectric.buildActivity(InjectingActivity::class.java, source).create()

        val relaunch = shadowOf(context).nextStartedActivity
        assertEquals(RelaunchActivity::class.java.name, relaunch.component?.className)
        assertEquals(Process.myPid(), relaunch.getIntExtra("pid", -1))
        assertEquals(InjectingActivity::class.java.name, relaunch.getStringExtra("component"))
        assertEquals(Intent.ACTION_VIEW, relaunch.getStringExtra("action"))
        assertEquals("https://example.com", relaunch.getStringExtra("data"))
        assertEquals("value", relaunch.getBundleExtra("extras")?.getString("key"))
        assertTrue(controller.get().isFinishing)
        assertTrue(ShadowProcess.wasKilled(Process.myPid()))
    }

    @Test
    fun whenRelaunchedActivityHasNoInjectorEitherThenItIsNotRelaunchedAgain() {
        val source = Intent().setClassName(context, InjectingActivity::class.java.name).putExtra(RelaunchActivity.EXTRA_RELAUNCHED, true)

        val controller = Robolectric.buildActivity(InjectingActivity::class.java, source).create()

        assertNull(shadowOf(context).nextStartedActivity)
        assertTrue(controller.get().isFinishing)
        assertTrue(ShadowProcess.wasKilled(Process.myPid()))
    }

    @Test
    fun whenServiceHasNoInjectorThenTheProcessIsKilledAndNothingIsStarted() {
        Robolectric.buildService(InjectingService::class.java).create()

        assertNull(shadowOf(context).nextStartedActivity)
        assertTrue(ShadowProcess.wasKilled(Process.myPid()))
    }

    @Test
    fun whenReceiverHasNoInjectorThenTheProcessIsKilledAndNothingIsStarted() {
        InjectingReceiver().onReceive(context, Intent())

        assertNull(shadowOf(context).nextStartedActivity)
        assertTrue(ShadowProcess.wasKilled(Process.myPid()))
    }

    @Test
    @Config(application = InjectingApplication::class)
    fun whenApplicationHasAnInjectorThenNothingIsKilledOrRelaunched() {
        Robolectric.buildActivity(InjectingActivity::class.java).create()

        assertNull(shadowOf(context).nextStartedActivity)
        assertFalse(ShadowProcess.wasKilled(Process.myPid()))
    }

    @Test
    fun whenRelaunchActivityRunsThenItStartsTheOriginalIntentOnceTheProcessIsGone() {
        val intent = Intent(context, RelaunchActivity::class.java)
            .putExtra("pid", -1)
            .putExtra("component", InjectingActivity::class.java.name)
            .putExtra("action", Intent.ACTION_VIEW)
            .putExtra("data", "https://example.com")
            .putExtra(
                "extras",
                Bundle().apply {
                    putString("key", "value")
                    putParcelable("nested", Intent("nested"))
                },
            )

        val controller = Robolectric.buildActivity(RelaunchActivity::class.java, intent).create()

        val started = shadowOf(context).nextStartedActivity
        assertEquals(InjectingActivity::class.java.name, started.component?.className)
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals(Uri.parse("https://example.com"), started.data)
        assertEquals("value", started.getStringExtra("key"))
        assertFalse(started.hasExtra("nested"))
        assertTrue(started.getBooleanExtra(RelaunchActivity.EXTRA_RELAUNCHED, false))
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(controller.get().isFinishing)
    }

    class InjectingActivity : Activity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            AndroidInjection.inject(this)
        }
    }

    class InjectingService : Service() {
        override fun onCreate() {
            super.onCreate()
            AndroidInjection.inject(this)
        }

        override fun onBind(intent: Intent?): IBinder? = null
    }

    class InjectingReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            AndroidInjection.inject(this, context)
        }
    }

    class InjectingApplication : Application(), HasInjector {
        override fun injectorFactoryFor(key: Class<*>): AndroidInjector.Factory<*, *> {
            return object : AndroidInjector.Factory<Any, AndroidInjector<Any>> {
                override fun create(instance: Any): AndroidInjector<Any> = object : AndroidInjector<Any> {
                    @Suppress("unused")
                    fun inject(activity: InjectingActivity) = Unit
                    override fun inject(instance: Any) = Unit
                }
            }
        }
    }
}
