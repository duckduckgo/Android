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

package com.duckduckgo.duckchat.impl.responseready

import android.content.Context
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.common.test.CoroutineTestRule
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class ResponseNotificationsPermissionBrokerTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(StandardTestDispatcher())

    private val context: Context = mock {
        on { packageName } doReturn InstrumentationRegistry.getInstrumentation().targetContext.packageName
    }
    private val testee = ResponseNotificationsPermissionBroker(context, coroutineTestRule.testDispatcherProvider)

    /** The request id the last started activity carries. */
    private val requestId: String?
        get() = argumentCaptor<Intent>().apply { verify(context, atLeastOnce()).startActivity(capture()) }.lastValue
            .getStringExtra(ResponseNotificationsPermissionActivity.EXTRA_REQUEST_ID)

    @Test
    fun `when a flow is requested then the permission activity starts in a new task`() = runTest {
        val flow = async { testee.runPermissionFlow() }
        runCurrent()

        val intent = argumentCaptor<Intent>().apply { verify(context).startActivity(capture()) }.firstValue
        assertEquals(ResponseNotificationsPermissionActivity::class.java.name, intent.component?.className)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        testee.onFlowStarted(requestId)
        testee.onFlowFinished(requestId)
        flow.await()
    }

    @Test
    fun `when the flow finishes then the caller resumes`() = runTest {
        val flow = async { testee.runPermissionFlow() }
        runCurrent()
        testee.onFlowStarted(requestId)
        runCurrent()
        assertFalse(flow.isCompleted)

        testee.onFlowFinished(requestId)
        runCurrent()

        assertTrue(flow.isCompleted)
    }

    @Test
    fun `when a second caller asks while a flow runs then it joins that flow`() = runTest {
        val first = async { testee.runPermissionFlow() }
        runCurrent()
        testee.onFlowStarted(requestId)
        val second = async { testee.runPermissionFlow() }
        runCurrent()

        verify(context, times(1)).startActivity(any())
        testee.onFlowFinished(requestId)
        runCurrent()
        assertTrue(first.isCompleted)
        assertTrue(second.isCompleted)
    }

    @Test
    fun `when a caller asks after a flow finished then a new flow starts`() = runTest {
        val first = async { testee.runPermissionFlow() }
        runCurrent()
        testee.onFlowStarted(requestId)
        testee.onFlowFinished(requestId)
        first.await()

        val second = async { testee.runPermissionFlow() }
        runCurrent()

        verify(context, times(2)).startActivity(any())
        testee.onFlowStarted(requestId)
        testee.onFlowFinished(requestId)
        second.await()
    }

    @Test
    fun `when the activity never starts then the caller resumes after the start timeout`() = runTest {
        val flow = async { testee.runPermissionFlow() }
        runCurrent()
        advanceTimeBy(4_000)
        runCurrent()
        assertFalse(flow.isCompleted)

        advanceTimeBy(2_000)
        runCurrent()

        assertTrue(flow.isCompleted)
    }

    @Test
    fun `when the activity started then the start timeout does not end the flow`() = runTest {
        val flow = async { testee.runPermissionFlow() }
        runCurrent()
        testee.onFlowStarted(requestId)

        advanceTimeBy(60_000)
        runCurrent()

        assertFalse(flow.isCompleted)
        testee.onFlowFinished(requestId)
        flow.await()
    }

    @Test
    fun `when starting the activity throws then the caller resumes`() = runTest {
        whenever(context.startActivity(any())).doThrow(IllegalStateException("no activity"))

        testee.runPermissionFlow()
    }

    @Test
    fun `when the activity finishes with no flow pending then no caller was waiting`() {
        testee.onFlowStarted("stale")

        assertFalse(testee.onFlowFinished("stale"))
    }

    @Test
    fun `when the flow finishes then a caller was waiting`() = runTest {
        val flow = async { testee.runPermissionFlow() }
        runCurrent()
        testee.onFlowStarted(requestId)

        assertTrue(testee.onFlowFinished(requestId))
        flow.await()
    }

    @Test
    fun `when an earlier activity reports late then the newer flow keeps running`() = runTest {
        val first = async { testee.runPermissionFlow() }
        runCurrent()
        val firstId = requestId
        testee.onFlowStarted(firstId)
        testee.onFlowFinished(firstId)
        first.await()
        val second = async { testee.runPermissionFlow() }
        runCurrent()
        testee.onFlowStarted(requestId)

        assertFalse(testee.onFlowFinished(firstId))
        runCurrent()

        assertFalse(second.isCompleted)
        testee.onFlowFinished(requestId)
        second.await()
    }

    @Test
    fun `when an activity starts after the start timeout then it does not mark a newer flow started`() = runTest {
        val first = async { testee.runPermissionFlow() }
        runCurrent()
        val firstId = requestId
        advanceTimeBy(6_000)
        first.await()
        val second = async { testee.runPermissionFlow() }
        runCurrent()

        testee.onFlowStarted(firstId)
        advanceTimeBy(6_000)
        runCurrent()

        assertTrue(second.isCompleted)
    }
}
