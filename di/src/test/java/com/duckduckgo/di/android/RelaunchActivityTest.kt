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
import android.app.ActivityManager.RunningAppProcessInfo
import android.app.Application
import android.app.PendingIntent
import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.Serializable
import java.time.Duration

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class RelaunchActivityTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun whenActivityWithSerializableParamsIsRelaunchedThenTheParamsSurvive() {
        val params = Params("screen", 42)
        val source = Intent(context, ProcessWithoutInjectorTest.InjectingActivity::class.java).putExtra(PARAMS_KEY, params)

        val started = relaunch(source)

        assertEquals(params, started.getSerializableExtra(PARAMS_KEY))
    }

    @Test
    fun whenActivityWithParcelableAndClipDataIsRelaunchedThenTheyAreForwarded() {
        val uri = Uri.parse("content://example/1")
        val source = Intent(context, ProcessWithoutInjectorTest.InjectingActivity::class.java)
            .putExtra("uri", uri)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .apply { clipData = ClipData.newRawUri("label", uri) }

        val started = relaunch(source)

        assertEquals(uri, started.getParcelableExtra<Uri>("uri"))
        assertEquals(uri, started.clipData?.getItemAt(0)?.uri)
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
    }

    @Test
    fun whenActivityWasGrantedUriPermissionsThenTheGrantFlagsAreNotForwarded() {
        val source = Intent(context, ProcessWithoutInjectorTest.InjectingActivity::class.java)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)

        val started = relaunch(source)

        assertEquals(0, started.flags and GRANT_FLAGS)
    }

    @Test
    fun whenExtrasHoldNestedIntentsThenTheyAreDropped() {
        val source = Intent(context, ProcessWithoutInjectorTest.InjectingActivity::class.java)
            .putExtra("keep", "value")
            .putExtra("intent", Intent("nested"))
            .putExtra("pending", PendingIntent.getActivity(context, 0, Intent("nested"), PendingIntent.FLAG_IMMUTABLE))

        val started = relaunch(source)

        assertEquals("value", started.getStringExtra("keep"))
        assertFalse(started.hasExtra("intent"))
        assertFalse(started.hasExtra("pending"))
    }

    @Test
    fun whenComponentIsMissingThenTheActionAndDataAreStartedWithinOurPackage() {
        val relaunchIntent = Intent(context, RelaunchActivity::class.java)
            .putExtra("pid", -1)
            .putExtra("action", Intent.ACTION_VIEW)
            .putExtra("data", "https://example.com")

        val controller = Robolectric.buildActivity(RelaunchActivity::class.java, relaunchIntent).create()

        val started = shadowOf(context).nextStartedActivity
        assertNull(started.component)
        assertEquals(context.packageName, started.`package`)
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals(Uri.parse("https://example.com"), started.data)
        assertTrue(controller.get().isFinishing)
    }

    @Test
    fun whenNothingCanBeLaunchedThenTheActivityOnlyFinishes() {
        val relaunchIntent = Intent(context, RelaunchActivity::class.java).putExtra("pid", -1)

        val controller = Robolectric.buildActivity(RelaunchActivity::class.java, relaunchIntent).create()

        assertNull(shadowOf(context).nextStartedActivity)
        assertTrue(controller.get().isFinishing)
    }

    @Test
    fun whenTheOldProcessNeverExitsThenTheIntentIsStartedAfterTheTimeout() {
        shadowOf(context.getSystemService(Activity.ACTIVITY_SERVICE) as android.app.ActivityManager).setProcesses(
            listOf(RunningAppProcessInfo(context.packageName, Process.myPid(), null).apply { pid = Process.myPid() }),
        )
        val relaunchIntent = Intent(context, RelaunchActivity::class.java)
            .putExtra("pid", Process.myPid())
            .putExtra("component", ProcessWithoutInjectorTest.InjectingActivity::class.java.name)

        val controller = Robolectric.buildActivity(RelaunchActivity::class.java, relaunchIntent).create()

        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(2_000))
        assertNull(shadowOf(context).peekNextStartedActivity())
        assertFalse(controller.get().isFinishing)

        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(1_500))
        val started = shadowOf(context).nextStartedActivity
        assertNotNull(started)
        assertEquals(ProcessWithoutInjectorTest.InjectingActivity::class.java.name, started.component?.className)
        assertTrue(controller.get().isFinishing)
    }

    @Test
    fun relaunchActivityIsNotExportedAndRunsInItsOwnProcess() {
        val info = context.packageManager.getActivityInfo(ComponentName(context, RelaunchActivity::class.java), 0)

        assertFalse(info.exported)
        assertTrue(info.processName.endsWith(":relaunch"))
    }

    private fun relaunch(source: Intent): Intent {
        Robolectric.buildActivity(ProcessWithoutInjectorTest.InjectingActivity::class.java, source).create()
        val relaunchIntent = shadowOf(context).nextStartedActivity.apply { putExtra("pid", -1) }
        Robolectric.buildActivity(RelaunchActivity::class.java, relaunchIntent).create()
        return shadowOf(context).nextStartedActivity
    }

    data class Params(val name: String, val id: Int) : Serializable

    private companion object {
        const val PARAMS_KEY = "ACTIVITY_SERIALIZABLE_PARAMETERS_ARG"
        const val GRANT_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
    }
}
