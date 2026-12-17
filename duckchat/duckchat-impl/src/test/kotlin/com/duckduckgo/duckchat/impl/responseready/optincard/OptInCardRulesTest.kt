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

package com.duckduckgo.duckchat.impl.responseready.optincard

import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.duckchat.impl.pendingresponse.OnScreenResponse
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds

class OptInCardRulesTest {

    private val defaults = OptInCardRemoteSettings()
    private val start = 1_000_000_000L

    // --- Eligibility ---

    private val generating = OnScreenResponse(
        id = 1,
        tabId = "t1",
        chatId = "A",
        browserMode = BrowserMode.REGULAR,
        isImageGeneration = false,
        canNotify = true,
        done = false,
    )

    private fun ineligibility(
        response: OnScreenResponse = generating,
        state: State = State.OFF,
        everEnabled: Boolean = false,
        killSwitchOn: Boolean = true,
    ) = ineligibilityOf(response, state, everEnabled, killSwitchOn)

    @Test
    fun `when a regular response generates with the setting off then it is eligible`() {
        assertNull(ineligibility())
    }

    @Test
    fun `when the kill switch is off then it is not eligible`() {
        assertEquals(Ineligibility.KILL_SWITCH_OFF, ineligibility(killSwitchOn = false))
    }

    @Test
    fun `when the setting is hidden, needs history or is on then it is not eligible`() {
        listOf(State.HIDDEN, State.NEEDS_CHAT_HISTORY, State.ON).forEach {
            assertEquals(Ineligibility.SETTING_NOT_OFF, ineligibility(state = it))
        }
    }

    @Test
    fun `when the setting was ever enabled then it is not eligible`() {
        assertEquals(Ineligibility.EVER_ENABLED, ineligibility(everEnabled = true))
    }

    @Test
    fun `when the response is in fire mode then it is not eligible`() {
        assertEquals(Ineligibility.NOT_REGULAR_MODE, ineligibility(generating.copy(browserMode = BrowserMode.FIRE, canNotify = false)))
    }

    @Test
    fun `when the response can't notify, such as in a voice session, then it is not eligible`() {
        assertEquals(Ineligibility.CANNOT_NOTIFY, ineligibility(generating.copy(canNotify = false)))
    }

    @Test
    fun `when the response is done then it is not eligible`() {
        assertEquals(Ineligibility.DONE, ineligibility(generating.copy(done = true)))
    }

    // --- Schedule ---

    /** Runs qualifying responses in tabs without the card, each [gap] apart, and returns how many showed the card. */
    private fun OptInCardSchedule.qualify(
        times: Int,
        gap: Duration,
        from: Long,
        settings: OptInCardRemoteSettings = defaults,
    ): Pair<Int, OptInCardSchedule> {
        var schedule = this
        var shows = 0
        repeat(times) { i ->
            val now = from + (gap * i).inWholeMilliseconds
            schedule = if (schedule.allowsShow(now, settings)) {
                shows++
                schedule.afterShow(now)
            } else {
                schedule.afterNoShow()
            }
        }
        return shows to schedule
    }

    private fun afterShows(count: Int): OptInCardSchedule {
        var schedule = OptInCardSchedule()
        repeat(count) { schedule = schedule.afterShow(start) }
        assertEquals(count, schedule.shownCount)
        return schedule
    }

    /** Whether the next show needs exactly [wait] and [responses] qualifying responses since [start]. */
    private fun assertNextShowNeeds(schedule: OptInCardSchedule, wait: Duration, responses: Int, settings: OptInCardRemoteSettings = defaults) {
        var counted = schedule
        repeat(responses - 1) { counted = counted.afterNoShow() }
        assertFalse("too few responses", counted.allowsShow(start + wait.inWholeMilliseconds, settings))
        counted = counted.afterNoShow()
        assertFalse("too early", counted.allowsShow(start + wait.inWholeMilliseconds - 1, settings))
        assertTrue("due", counted.allowsShow(start + wait.inWholeMilliseconds, settings))
    }

    @Test
    fun `when the first four qualifying responses come back to back then each shows the card`() {
        val (shows, schedule) = OptInCardSchedule().qualify(times = 4, gap = 1.milliseconds, from = start)

        assertEquals(4, shows)
        assertEquals(4, schedule.shownCount)
    }

    @Test
    fun `when a fifth qualifying response comes right after the free shows then it only counts`() {
        val (shows, schedule) = OptInCardSchedule().qualify(times = 5, gap = 1.milliseconds, from = start)

        assertEquals(4, shows)
        assertEquals(1, schedule.longResponsesSinceCooldown)
    }

    @Test
    fun `when shows five, six and seven are due then they need 7, 14 and 90 days and 3 responses`() {
        assertNextShowNeeds(afterShows(4), wait = 7.days, responses = 3)
        assertNextShowNeeds(afterShows(5), wait = 14.days, responses = 3)
        assertNextShowNeeds(afterShows(6), wait = 90.days, responses = 3)
    }

    @Test
    fun `when the cooldowns run out then the last one repeats`() {
        assertNextShowNeeds(afterShows(7), wait = 90.days, responses = 3)
        assertNextShowNeeds(afterShows(12), wait = 90.days, responses = 3)
    }

    @Test
    fun `when settings are not the defaults then the schedule follows them`() {
        val settings = OptInCardRemoteSettings(showsBeforeCooldown = 1, cooldowns = listOf(2.days, 5.days), longResponsesBeforeReshow = 2)

        val (shows, _) = OptInCardSchedule().qualify(times = 2, gap = 1.milliseconds, from = start, settings = settings)
        assertEquals(1, shows)
        assertNextShowNeeds(afterShows(1), wait = 2.days, responses = 2, settings = settings)
        assertNextShowNeeds(afterShows(2), wait = 5.days, responses = 2, settings = settings)
        assertNextShowNeeds(afterShows(3), wait = 5.days, responses = 2, settings = settings)
    }

    @Test
    fun `when there is one cooldown then every later show waits for it`() {
        val settings = defaults.copy(cooldowns = listOf(3.days))

        assertNextShowNeeds(afterShows(4), wait = 3.days, responses = 3, settings = settings)
        assertNextShowNeeds(afterShows(9), wait = 3.days, responses = 3, settings = settings)
    }

    @Test
    fun `when there are more cooldowns than shows reached then each show uses the entry for its position`() {
        val settings = defaults.copy(cooldowns = listOf(1.days, 2.days, 3.days, 4.days, 5.days))

        assertNextShowNeeds(afterShows(4), wait = 1.days, responses = 3, settings = settings)
        assertNextShowNeeds(afterShows(5), wait = 2.days, responses = 3, settings = settings)
    }

    @Test
    fun `when a show happens then the wait starts from it and the count resets`() {
        val schedule = OptInCardSchedule(shownCount = 2, cooldownStartedAt = 5, longResponsesSinceCooldown = 4).afterShow(start)

        assertEquals(OptInCardSchedule(shownCount = 3, cooldownStartedAt = start, longResponsesSinceCooldown = 0), schedule)
    }

    @Test
    fun `when a qualifying response comes in a tab that has the card then it counts toward the next show`() {
        val schedule = OptInCardSchedule(shownCount = 1, cooldownStartedAt = start).afterNoShow()

        assertEquals(OptInCardSchedule(shownCount = 1, cooldownStartedAt = start, longResponsesSinceCooldown = 1), schedule)
    }

    @Test
    fun `when the user refuses during the free shows then the next show waits for the first cooldown`() {
        val refusedAt = start + 1.days.inWholeMilliseconds

        val schedule = afterShows(1).afterRefusal(refusedAt, defaults)

        assertEquals(OptInCardSchedule(shownCount = 4, cooldownStartedAt = refusedAt, longResponsesSinceCooldown = 0), schedule)
        assertFalse(schedule.copy(longResponsesSinceCooldown = 3).allowsShow(refusedAt + 7.days.inWholeMilliseconds - 1, defaults))
        assertTrue(schedule.copy(longResponsesSinceCooldown = 3).allowsShow(refusedAt + 7.days.inWholeMilliseconds, defaults))
    }

    @Test
    fun `when the user refuses a later show then the current wait restarts from the tap`() {
        val refusedAt = start + 10.days.inWholeMilliseconds
        val shown = afterShows(5).copy(longResponsesSinceCooldown = 2)

        val schedule = shown.afterRefusal(refusedAt, defaults)

        assertEquals(OptInCardSchedule(shownCount = 5, cooldownStartedAt = refusedAt, longResponsesSinceCooldown = 0), schedule)
        val counted = schedule.copy(longResponsesSinceCooldown = 3)
        assertFalse(counted.allowsShow(refusedAt + 14.days.inWholeMilliseconds - 1, defaults))
        assertTrue(counted.allowsShow(refusedAt + 14.days.inWholeMilliseconds, defaults))
    }

    @Test
    fun `when showsBeforeCooldown grows remotely then the stored count stays and earns free shows again`() {
        val schedule = afterShows(5)

        assertTrue(schedule.allowsShow(start, defaults.copy(showsBeforeCooldown = 6)))
        assertEquals(5, schedule.shownCount)
    }
}
