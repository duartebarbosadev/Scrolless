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

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.ContentBlockAction
import com.scrolless.app.core.model.ResolvedBlockableApp
import com.scrolless.app.ui.overlay.ContentCover
import com.scrolless.app.ui.overlay.ContentCoverTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentSessionTest {
    private val app = ResolvedBlockableApp(BlockableApp.TIKTOK, "com.zhiliaoapp.musically")
    private val cover = ContentCover(ContentCoverTarget.Screen(ContentBounds(0, 0, 1080, 2160)), 1, 2)
    private val content = DetectedBlockedContent(app, DmExemption.DoesNotApply, cover)

    @Test
    fun `covering finishes viewing only once`() {
        val session = ContentSession(content, 1_000)

        assertEquals(5_000L, session.cover(6_000)!!.durationMillis)
        assertTrue(session.isCovered)
        assertNull(session.cover(10_000))
        assertNull(session.finish(60_000))
    }

    @Test
    fun `viewing after a covered interval starts at the new time`() {
        val covered = ContentSession(content, 1_000)
        assertEquals(1_000L, covered.cover(2_000)!!.durationMillis)

        val resumed = ContentSession(content, 20_000)
        assertEquals(20_000L, resumed.startedAtMillis)
        assertEquals(5_000L, resumed.finish(25_000)!!.durationMillis)
    }

    @Test
    fun `suppressed content still records viewing time`() {
        val session = ContentSession(content.copy(dmExemption = DmExemption.Applies), 1_000)

        assertTrue(session.blockingSuppressed)
        assertEquals(5_000L, session.finish(6_000)!!.durationMillis)
    }

    @Test
    fun `a DM video stays allowed while the app hides the signs it came from a DM`() {
        val shared = content.copy(dmExemption = DmExemption.Applies)
        val controlsHidden = content.copy(dmExemption = DmExemption.Unclear)

        assertTrue(controlsHidden.keepingDmExemptionOf(shared).blockingSuppressed)
    }

    @Test
    fun `a sign the video is not from a DM ends the allowance`() {
        val shared = content.copy(dmExemption = DmExemption.Applies)
        val suggested = content.copy(dmExemption = DmExemption.DoesNotApply)

        assertFalse(suggested.keepingDmExemptionOf(shared).blockingSuppressed)
    }

    @Test
    fun `an unclear video is blocked unless the session already showed it came from a DM`() {
        val unclear = content.copy(dmExemption = DmExemption.Unclear)

        assertFalse(unclear.blockingSuppressed)
        assertFalse(unclear.keepingDmExemptionOf(unclear).blockingSuppressed)
        assertFalse(unclear.keepingDmExemptionOf(content).blockingSuppressed)
    }

    @Test
    fun `layout updates keep the original viewing start`() {
        val session = ContentSession(content, 1_000)
        session.content = content.copy(cover = cover.copy(target = ContentCoverTarget.Screen(ContentBounds(0, 0, 2160, 1000))))

        assertFalse(session.isCovered)
        assertEquals(1_000L, session.cover(2_000)!!.durationMillis)
    }

    @Test
    fun `clock moving backwards cannot record negative usage`() {
        val session = ContentSession(content, 10_000)

        assertEquals(0L, session.finish(1_000)!!.durationMillis)
    }

    @Test
    fun `sends home after two backs in one visit`() {
        val shorts = content.copy(app = ResolvedBlockableApp(BlockableApp.SHORTS, "com.google.android.youtube"), cover = null)
        val back = shorts.blockAction as ContentBlockAction.PerformGlobalAction
        val session = ContentSession(shorts, 1_000)

        assertEquals(GLOBAL_ACTION_BACK, session.nextGlobalAction(back))
        assertEquals(GLOBAL_ACTION_BACK, session.nextGlobalAction(back))
        assertEquals(GLOBAL_ACTION_HOME, session.nextGlobalAction(back))
        assertEquals(GLOBAL_ACTION_HOME, session.nextGlobalAction(back))
    }
}
