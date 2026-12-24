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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The tags and sizes come from X 12.53 on a real phone. */
class XViewerDetectionTest {
    private val packageId = "com.twitter.android"
    private val app = ResolvedBlockableApp(BlockableApp.X, packageId)

    private fun node(tag: String, heightFraction: Float = 1f, visible: Boolean = true) = DetectionNode(
        nodeId = 0,
        viewId = tag,
        className = "android.view.View",
        screenWidthFraction = 1f,
        screenHeightFraction = heightFraction,
        isVisible = visible,
    )

    @Test
    fun `X resolves only to its own package`() {
        assertEquals(listOf(BlockableApp.X), BlockableApp.entries.filter { it.resolvePackage(packageId) != null })
    }

    @Test
    fun `the player is still detected halfway through a swipe`() {
        val halfwayThroughSwipe = listOf(node("VideoTab"), node("ImmersiveVideo", 0.45f), node("ImmersiveVideo", 0.45f))
        assertTrue(app.matchesDetectionNodes(halfwayThroughSwipe))
    }

    @Test
    fun `small hidden or other app views are not detected`() {
        assertFalse(app.matchesDetectionNodes(listOf(node("VideoTab", heightFraction = 0.08f))))
        assertFalse(app.matchesDetectionNodes(listOf(node("VideoTab", visible = false))))
        assertFalse(app.matchesDetectionNodes(listOf(node("com.example.other:id/VideoTab"))))
    }

    @Test
    fun `the feed and the photo viewer are not detected`() {
        for (tag in listOf("MainLanding", "scaffold_home_tabbed", "timeline_post", "MediaGallery")) {
            assertFalse(tag, app.matchesDetectionNodes(listOf(node(tag))))
        }
    }
}
