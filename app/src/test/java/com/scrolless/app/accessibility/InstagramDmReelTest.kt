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

import android.graphics.Rect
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
    private val service: TestAccessibilityService = Robolectric.buildService(TestAccessibilityService::class.java).create().get()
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
    fun `typing a comment keeps a reel unclear even if the keyboard hides every DM view`() {
        // On the phone, tapping the comment box hides the sender and timestamp for ~200 ms while the keyboard opens.
        typeInto(COMMENT_BOX)
        showReel(emptyList())
        assertEquals(DmExemption.Unclear, dmExemption())
    }

    @Test
    fun `closing the comment keyboard keeps a reel unclear while the box slides off screen`() {
        // On the phone, Back hides every DM view for a moment, and the still-focused box reports it isn't visible.
        typeInto(COMMENT_BOX, visible = false)
        showReel(emptyList())
        assertEquals(DmExemption.Unclear, dmExemption())
    }

    @Test
    fun `a focused field that is unknown or in another app does not count as typing`() {
        showReel(emptyList())

        typeInto("com.instagram.android:id/action_bar_search_edit_text")
        assertEquals(DmExemption.DoesNotApply, dmExemption())

        typeInto("com.example.other:id/layout_comment_thread_edittext_multiline")
        assertEquals(DmExemption.DoesNotApply, dmExemption())
    }

    @Test
    fun `a suggested reel is clearly not exempt even while typing a comment`() {
        typeInto(COMMENT_BOX)
        showReel(listOf("suggested_title"))
        assertEquals(DmExemption.DoesNotApply, dmExemption())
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

    /** Gives input focus to the text field [viewId], as tapping it does. */
    private fun typeInto(viewId: String, visible: Boolean = true) {
        service.inputFocus = testNode().apply {
            packageName = viewId.substringBefore(':')
            viewIdResourceName = viewId
            isEditable = true
            isFocused = true
            isVisibleToUser = visible
            setBoundsInScreen(Rect(0, 2100, 1080, 2250))
        }
    }

    private companion object {
        const val COMMENT_BOX = "com.instagram.android:id/layout_comment_thread_edittext_multiline"
    }

    private fun showReel(childViewIds: List<String>) =
        service.showTestWindow(instagram.packageId, viewId = "clips_viewer_view_pager", childViewIds = childViewIds)

    private fun content() = requireNotNull(scanner.findVisibleBlockedContent(instagram))

    private fun dmExemption() = content().dmExemption
}
