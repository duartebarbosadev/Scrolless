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
package com.scrolless.app.ui.overlay

import android.os.Looper
import android.view.WindowManager
import android.widget.TextView
import androidx.core.view.allViews
import com.scrolless.app.R
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BlockCardOverlayManagerTest {

    private val manager = BlockCardOverlayManager()
    private var leaveCount = 0

    @Before
    fun setUp() {
        manager.attachServiceContext(RuntimeEnvironment.getApplication())
        manager.show(
            "Time's up.",
            BlockCardOverlayManager.Button(R.string.kick_out_prompt_leave_now) { leaveCount++ },
            BlockCardOverlayManager.Button(R.string.kick_out_prompt_after_reel),
        )
    }

    private fun texts() = manager.card!!.allViews.filterIsInstance<TextView>().toList()

    private fun tap(label: String) {
        texts().single { it.text == label }.performClick()
    }

    @Test
    fun `shows the message and buttons over the whole screen`() {
        assertEquals(listOf("Time's up.", "Leave now", "After this reel"), texts().map { it.text.toString() })
        val params = manager.card!!.layoutParams as WindowManager.LayoutParams
        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, params.width)
        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, params.height)
    }

    @Test
    fun `a button closes the card and runs its action`() {
        tap("Leave now")

        assertEquals(1, leaveCount)
        assertNull(manager.card)
    }

    @Test
    fun `a button without an action only closes the card`() {
        tap("After this reel")

        assertEquals(0, leaveCount)
        assertNull(manager.card)
    }

    @Test
    fun `stays until the user taps`() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(10))

        assertNotNull(manager.card)
    }

    @Test
    fun `a new card replaces the old one`() {
        manager.show("Reels are blocked.")

        assertEquals(listOf("Reels are blocked."), texts().map { it.text.toString() })
    }
}
