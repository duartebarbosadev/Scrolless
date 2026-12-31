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
package com.scrolless.app.core.domain.model

import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.DetectionNode
import com.scrolless.app.core.model.ResolvedBlockableApp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The views and sizes come from Facebook 590 on an Android 16 emulator. */
class FacebookDetectionTest {
    private val app = ResolvedBlockableApp(BlockableApp.FACEBOOK, "com.facebook.katana")

    private fun list(heightFraction: Float) = DetectionNode(
        nodeId = 0,
        className = "androidx.recyclerview.widget.RecyclerView",
        screenWidthFraction = 1f,
        screenHeightFraction = heightFraction,
        isScrollable = true,
    )

    private fun button(heightFraction: Float, canTap: Boolean, canHold: Boolean, widthFraction: Float = 1f, nodeId: Int = 1) =
        DetectionNode(
            nodeId = nodeId,
            parentNodeId = 0,
            className = "android.widget.Button",
            screenWidthFraction = widthFraction,
            screenHeightFraction = heightFraction,
            isClickable = canTap,
            isLongClickable = canHold,
        )

    private fun reel(heightFraction: Float, nodeId: Int = 1) = button(heightFraction, canTap = false, canHold = true, nodeId = nodeId)

    @Test
    fun `reels are detected from the Reels tab and from the feed`() {
        assertTrue(app.matchesDetectionNodes(listOf(list(0.86f), reel(0.86f))))
        assertTrue(app.matchesDetectionNodes(listOf(list(0.92f), reel(0.92f))))
    }

    @Test
    fun `a reel is still detected halfway through a swipe`() {
        assertTrue(app.matchesDetectionNodes(listOf(list(0.86f), reel(0.49f), reel(0.37f, nodeId = 2))))
        assertTrue(app.matchesDetectionNodes(listOf(list(0.86f), reel(0.43f), reel(0.43f, nodeId = 2))))
    }

    @Test
    fun `a reel is detected in a small split screen`() {
        assertTrue(app.matchesDetectionNodes(listOf(list(0.7f), reel(0.7f))))
    }

    @Test
    fun `a reel next to another app on a phone on its side is detected`() {
        val list = list(0.76f).copy(screenWidthFraction = 0.875f)
        assertTrue(app.matchesDetectionNodes(listOf(list, button(0.76f, canTap = false, canHold = true, widthFraction = 0.875f))))
    }

    @Test
    fun `videos in the feed are not detected at any size`() {
        for (heightFraction in listOf(0.11f, 0.56f, 0.94f)) {
            assertFalse(app.matchesDetectionNodes(listOf(list(0.94f), button(heightFraction, canTap = true, canHold = false))))
        }
    }

    @Test
    fun `the Reels cards in the feed are not detected`() {
        assertFalse(app.matchesDetectionNodes(listOf(list(0.5f), button(0.5f, canTap = true, canHold = true, widthFraction = 0.64f))))
    }

    @Test
    fun `something big that can be tapped and held is not detected`() {
        assertFalse(app.matchesDetectionNodes(listOf(list(0.94f), button(0.94f, canTap = true, canHold = true))))
    }

    @Test
    fun `something big that can't be tapped or held is not detected`() {
        assertFalse(app.matchesDetectionNodes(listOf(list(0.94f), button(0.94f, canTap = false, canHold = false))))
    }

    @Test
    fun `a long comment is not detected`() {
        // Comments can be held but not tapped too, but they aren't buttons.
        assertFalse(app.matchesDetectionNodes(listOf(list(0.94f), reel(0.8f).copy(className = "android.view.ViewGroup"))))
    }

    @Test
    fun `something small that can be held is not detected`() {
        assertFalse(app.matchesDetectionNodes(listOf(list(0.94f), reel(0.1f))))
    }

    @Test
    fun `a reel must be inside a list that scrolls`() {
        assertFalse(app.matchesDetectionNodes(listOf(reel(0.86f).copy(parentNodeId = null))))
        assertFalse(app.matchesDetectionNodes(listOf(list(0.86f).copy(isScrollable = false), reel(0.86f))))
    }
}
