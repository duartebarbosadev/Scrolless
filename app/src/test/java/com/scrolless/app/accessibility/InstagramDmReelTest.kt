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
    fun `opening the keyboard for a comment hides the sender without ruling a DM out`() {
        // On the phone, tapping the comment field hides the sender and timestamp for ~200 ms; the reply bar stays.
        typeInto("com.instagram.android")
        showReel(listOf("reply_bar_edittext"))
        assertEquals(DmExemption.Unclear, dmExemption())
    }

    @Test
    fun `typing in the reel's own text field keeps a reel with no DM views unclear`() {
        typeInto("com.instagram.android")
        showReel(emptyList())
        assertEquals(DmExemption.Unclear, dmExemption())
    }

    @Test
    fun `typing in another app or a suggested reel is still clearly not exempt`() {
        typeInto("com.example.other")
        showReel(emptyList())
        assertEquals(DmExemption.DoesNotApply, dmExemption())

        typeInto("com.instagram.android")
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

    /** Gives input focus to an editable text field of [packageId], as tapping a comment box does. */
    private fun typeInto(packageId: String) {
        service.inputFocus = testNode().apply {
            packageName = packageId
            isEditable = true
            isFocused = true
        }
    }

    private fun showReel(childViewIds: List<String>) =
        service.showTestWindow(instagram.packageId, viewId = "clips_viewer_view_pager", childViewIds = childViewIds)

    private fun dmExemption() = requireNotNull(scanner.findVisibleBlockedContent(instagram)).dmExemption
}
