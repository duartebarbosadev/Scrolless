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
import com.scrolless.app.core.model.ResolvedBlockableApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35, 37], shadows = [IndexedTestNode::class])
class InstagramDmReelTest {
    private var allowVideosSentByDm = true
    private val service = Robolectric.buildService(TestAccessibilityService::class.java).create().get()
    private val scanner = ContentScanner(service, { false }, { allowVideosSentByDm }, { false })
    private val instagram = ResolvedBlockableApp(BlockableApp.REELS, "com.instagram.android")
    private val dmViews = listOf("sender_username_or_fullname", "sender_timestamp", "reply_bar_edittext")

    @Test
    fun `a reel showing its sender and reply bar is allowed`() {
        showReel(dmViews)
        assertEquals(DmExemption.Applies, dmExemption())
    }

    @Test
    fun `holding a shared reel to play it at 2x hides some DM views without ruling a DM out`() {
        // On the phone, the hold hides the sender and timestamp but keeps the reply bar.
        showReel(listOf("reply_bar_edittext"))
        assertEquals(DmExemption.Unclear, dmExemption())
    }

    @Test
    fun `a reel with no DM views is clearly not exempt even without the suggested reels title`() {
        showReel(emptyList())
        assertEquals(DmExemption.DoesNotApply, dmExemption())
    }

    @Test
    fun `suggested reels and a disabled allowance are clearly not exempt`() {
        showReel(dmViews + "suggested_title")
        assertEquals(DmExemption.DoesNotApply, dmExemption())
        allowVideosSentByDm = false
        showReel(dmViews)
        assertEquals(DmExemption.DoesNotApply, dmExemption())
    }

    // The next two follow one viewing session the way the service does: each scan continues the session and keeps
    // its DM answer when the new screen is unclear. The scanner can't tell reels apart, so swiping in the viewer
    // stays in the same session.

    @Test
    fun `a later reel in the same viewer that shows only the reply bar keeps the DM answer`() {
        showReel(dmViews)
        val shared = content()
        // Another reel the user swiped to. On the phone, reels after a shared one show no DM views, but if one
        // showed only a reply bar, it would be allowed like the shared reel.
        showReel(listOf("reply_bar_edittext"))
        val next = content()

        assertTrue(shared.canContinueWith(next))
        assertTrue(next.keepingDmExemptionOf(shared).blockingSuppressed)
    }

    @Test
    fun `a later reel in the same viewer with no DM views is blocked after a shared reel`() {
        showReel(dmViews)
        val shared = content()
        showReel(emptyList())
        val next = content()

        assertTrue(shared.canContinueWith(next))
        assertFalse(next.keepingDmExemptionOf(shared).blockingSuppressed)
    }

    private fun showReel(childViewIds: List<String>) =
        service.showTestWindow(instagram.packageId, viewId = "clips_viewer_view_pager", childViewIds = childViewIds)

    private fun content() = requireNotNull(scanner.findVisibleBlockedContent(instagram))

    private fun dmExemption() = content().dmExemption
}
