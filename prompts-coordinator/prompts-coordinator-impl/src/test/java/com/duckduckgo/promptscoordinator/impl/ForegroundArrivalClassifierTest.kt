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

package com.duckduckgo.promptscoordinator.impl

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.LifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.Robolectric
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class ForegroundArrivalClassifierTest {

    private val application: Application = ApplicationProvider.getApplicationContext()
    private val processOwner: LifecycleOwner = mock()
    private val clock = FakeCurrentTimeProvider(elapsedRealtimeMillis = 1_000)
    private val classifier = ForegroundArrivalClassifier(clock)

    @Before
    fun setUp() {
        application.registerActivityLifecycleCallbacks(classifier)
    }

    @After
    fun tearDown() {
        application.unregisterActivityLifecycleCallbacks(classifier)
    }

    @Test
    fun whenNothingHappenedYetThenArrivalIsPending() {
        assertEquals(Arrival.Pending(0), classifier.arrival.value)
    }

    @Test
    fun whenOpenedFromTheLauncherThenArrivalHasNoIntent() {
        launch(launcherIntent())

        assertEquals(Arrival.Settled(0, canShowPrompts = true), classifier.arrival.value)
    }

    @Test
    fun whenOpenedWithALinkThenArrivalHasAnIntent() {
        launch(linkIntent())

        assertEquals(Arrival.Settled(0, canShowPrompts = false), classifier.arrival.value)
    }

    @Test
    fun whenOpenedFromRecentsThenArrivalHasNoIntent() {
        launch(linkIntent().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))

        assertEquals(Arrival.Settled(0, canShowPrompts = true), classifier.arrival.value)
    }

    @Test
    fun whenRecreatedAfterProcessDeathAndResumedThenArrivalCanShowPrompts() {
        Robolectric.buildActivity(ComponentActivity::class.java, Intent()).create(Bundle()).start().resume()

        assertEquals(Arrival.Settled(0, canShowPrompts = true), classifier.arrival.value)
    }

    @Test
    fun whenRecreatedAfterProcessDeathWithANewIntentThenArrivalCannotShowPrompts() {
        Robolectric.buildActivity(ComponentActivity::class.java, Intent()).create(Bundle()).start().newIntent(linkIntent()).resume()

        assertEquals(Arrival.Settled(0, canShowPrompts = false), classifier.arrival.value)
    }

    @Test
    fun whenRecreatedActivityDropsItsSavedStateThenItsOldIntentDoesNotSettleTheArrival() {
        Robolectric.buildActivity(StateDroppingActivity::class.java, Intent()).create(Bundle()).start().resume()

        assertEquals(Arrival.Settled(0, canShowPrompts = true), classifier.arrival.value)
    }

    @Test
    @Config(sdk = [28])
    fun whenOnApi28ThenACreateLeavesTheArrivalToTheFirstResume() {
        launch(linkIntent()).resume()

        assertEquals(Arrival.Settled(0, canShowPrompts = true), classifier.arrival.value)
    }

    @Test
    fun whenLauncherOpensAnotherActivityThenTheFirstActivityDecides() {
        launch(launcherIntent())
        launch(Intent())

        assertEquals(Arrival.Settled(0, canShowPrompts = true), classifier.arrival.value)
    }

    @Test
    fun whenAppReturnsToTheForegroundWithoutAnIntentThenArrivalHasNoIntent() {
        val activity = launch(launcherIntent()).resume()
        leaveForeground(activity)

        activity.start().resume()

        assertEquals(Arrival.Settled(1, canShowPrompts = true, timeAwayMillis = 0), classifier.arrival.value)
    }

    @Test
    fun whenAppReturnsToTheForegroundWithANewIntentThenArrivalHasAnIntent() {
        val activity = launch(launcherIntent()).resume()
        leaveForeground(activity)

        activity.start().newIntent(linkIntent()).resume()

        assertEquals(Arrival.Settled(1, canShowPrompts = false, timeAwayMillis = 0), classifier.arrival.value)
    }

    @Test
    fun whenNewIntentArrivesAfterTheArrivalSettledThenItIsIgnored() {
        val activity = launch(launcherIntent()).resume()

        activity.newIntent(linkIntent())

        assertEquals(Arrival.Settled(0, canShowPrompts = true), classifier.arrival.value)
    }

    @Test
    fun whenAppLeavesTheForegroundThenTheNextArrivalIsPending() {
        val activity = launch(linkIntent()).resume()

        leaveForeground(activity)

        assertEquals(Arrival.Pending(1, stoppedAtMillis = 1_000), classifier.arrival.value)
    }

    @Test
    fun whenAppReturnsToTheForegroundThenArrivalRecordsHowLongItWasAway() {
        val activity = launch(launcherIntent()).resume()
        leaveForeground(activity)

        clock.elapsedRealtimeMillis += 90_000
        activity.start().resume()

        assertEquals(Arrival.Settled(1, canShowPrompts = true, timeAwayMillis = 90_000), classifier.arrival.value)
    }

    @Test
    fun whenFirstArrivalOfTheProcessThenTimeAwayIsUnknown() {
        launch(launcherIntent()).resume()

        assertEquals(Arrival.Settled(0, canShowPrompts = true, timeAwayMillis = null), classifier.arrival.value)
    }

    private fun launch(intent: Intent): ActivityController<ComponentActivity> =
        Robolectric.buildActivity(ComponentActivity::class.java, intent).create().start()

    private fun leaveForeground(activity: ActivityController<ComponentActivity>) {
        activity.pause().stop()
        classifier.onStop(processOwner)
    }

    private fun launcherIntent() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

    private fun linkIntent() = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
}

class StateDroppingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(null)
    }
}
