/*
 * Copyright (C) 2026 Scrolless
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.scrolless.app.accessibility

import com.scrolless.app.core.model.BlockableApp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KickOutGateTest {

    private val gate = KickOutGate()

    private val countedApps =
        setOf(BlockableApp.REELS, BlockableApp.FACEBOOK, BlockableApp.TIKTOK, BlockableApp.SHORTS, BlockableApp.SNAPCHAT)

    private fun arm(app: BlockableApp = BlockableApp.REELS, isStories: Boolean = false, enabled: Boolean = true, nowMillis: Long = 0L) =
        gate.arm(app, isStories, enabled, nowMillis)

    @Test
    fun `counted apps can wait for the next swipe`() {
        countedApps.forEach {
            assertTrue(it.name, arm(it))
            gate.clear()
        }
    }

    @Test
    fun `apps without a swipe signal can't wait`() {
        val others = BlockableApp.entries - countedApps

        others.forEach { assertFalse(it.name, arm(it)) }
        assertFalse(gate.isArmed)
    }

    @Test
    fun `stories can't wait`() {
        assertFalse(arm(isStories = true))
        assertFalse(gate.isArmed)
    }

    @Test
    fun `nothing waits when the setting is off`() {
        assertFalse(arm(enabled = false))
        assertFalse(gate.isArmed)
    }

    @Test
    fun `the next swipe kicks out once`() {
        arm()

        assertTrue(gate.onSwipe(BlockableApp.REELS))
        assertFalse(gate.isArmed)
        assertFalse(gate.onSwipe(BlockableApp.REELS))
    }

    @Test
    fun `a swipe does nothing when not armed`() {
        assertFalse(gate.onSwipe(BlockableApp.REELS))
    }

    @Test
    fun `a swipe in another app does not kick out`() {
        arm(BlockableApp.REELS)

        assertFalse(gate.onSwipe(BlockableApp.FACEBOOK))
        assertTrue(gate.isArmed)
    }

    @Test
    fun `clearing disarms`() {
        arm()

        gate.clear()

        assertFalse(gate.isArmed)
        assertFalse(gate.onSwipe(BlockableApp.REELS))
    }

    @Test
    fun `a wait with no recognised swipe ends after the limit`() {
        countedApps.forEach {
            val limit = if (it == BlockableApp.SHORTS) 60_000L else 300_000L
            arm(it, nowMillis = 10_000L)

            assertFalse(it.name, gate.hasWaitedTooLong(10_000L + limit - 1))
            assertTrue(it.name, gate.hasWaitedTooLong(10_000L + limit))
        }
    }

    @Test
    fun `seeing the same reel again restarts the wait`() {
        arm(BlockableApp.SHORTS, nowMillis = 0L)

        gate.onSameReel(BlockableApp.SHORTS, nowMillis = 50_000L)

        assertFalse(gate.hasWaitedTooLong(109_999L))
        assertTrue(gate.hasWaitedTooLong(110_000L))
    }

    @Test
    fun `a reel seen in another app does not restart the wait`() {
        arm(BlockableApp.SHORTS, nowMillis = 0L)

        gate.onSameReel(BlockableApp.REELS, nowMillis = 50_000L)

        assertTrue(gate.hasWaitedTooLong(60_000L))
    }

    @Test
    fun `nothing is due again while the user is being asked`() {
        arm(nowMillis = 0L)

        gate.ask()

        assertTrue(gate.isArmed)
        assertFalse(gate.hasWaitedTooLong(3_600_000L))
    }

    @Test
    fun `still watching asks again five minutes later in every app`() {
        countedApps.forEach {
            arm(it, nowMillis = 0L)
            gate.ask()

            gate.keepWaiting(nowMillis = 400_000L)

            assertFalse(it.name, gate.hasWaitedTooLong(699_999L))
            assertTrue(it.name, gate.hasWaitedTooLong(700_000L))
        }
    }

    @Test
    fun `reading the same Short after still watching brings back the short wait`() {
        arm(BlockableApp.SHORTS, nowMillis = 0L)
        gate.ask()
        gate.keepWaiting(nowMillis = 100_000L)

        gate.onSameReel(BlockableApp.SHORTS, nowMillis = 110_000L)

        assertTrue(gate.hasWaitedTooLong(170_000L))
    }

    @Test
    fun `a swipe or a new wait forgets the question`() {
        arm(nowMillis = 0L)
        gate.ask()
        assertTrue(gate.onSwipe(BlockableApp.REELS))
        assertFalse(gate.hasWaitedTooLong(3_600_000L))

        arm(nowMillis = 0L)

        assertTrue(gate.hasWaitedTooLong(300_000L))
    }

    @Test
    fun `nothing has waited too long when not armed`() {
        assertFalse(gate.hasWaitedTooLong(3_600_000L))
    }
}
