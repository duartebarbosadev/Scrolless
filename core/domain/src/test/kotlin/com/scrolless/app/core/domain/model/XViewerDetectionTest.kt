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

/**
 * X 12.x is built with Jetpack Compose, so its view IDs are only read during a tree walk.
 * The viewer IDs and the selected Videos tab come from real X accessibility dumps.
 */
class XViewerDetectionTest {
    private val packageId = "com.twitter.android"
    private val app = ResolvedBlockableApp(BlockableApp.X, packageId)

    private fun node(
        viewId: String?,
        heightFraction: Float = 0.9f,
        widthFraction: Float = 1f,
        selected: Boolean = false,
        visible: Boolean = true,
        packageId: String = this.packageId,
    ) = DetectionNode(
        nodeId = 0,
        viewId = viewId?.let { "$packageId:id/$it" },
        className = "android.view.View",
        screenWidthFraction = widthFraction,
        screenHeightFraction = heightFraction,
        isVisible = visible,
        isSelected = selected,
    )

    @Test
    fun `X resolves only to its own package`() {
        assertEquals(listOf(BlockableApp.X), BlockableApp.entries.filter { it.resolvePackage(packageId) != null })
    }

    @Test
    fun `immersive viewer is detected by any known id`() {
        val ids = listOf(
            "ImmersiveVideo",
            "VideoTab",
            "immersive_video_player",
            "immersive_media_player_view",
            "immersive_viewer_pager",
        )
        for (id in ids) {
            assertTrue(id, app.matchesDetectionNodes(listOf(node(id))))
        }
    }

    @Test
    fun `Compose test tags are matched without a package prefix`() {
        // X 12.52 reports these IDs bare, as Compose test tags rather than package-qualified resource IDs.
        for (id in listOf("ImmersiveVideo", "VideoTab")) {
            assertTrue(id, app.matchesDetectionNodes(listOf(node(id).copy(viewId = id))))
        }
        assertFalse(
            app.matchesDetectionNodes(listOf(node("ImmersiveVideo").copy(viewId = "com.example.other:id/ImmersiveVideo"))),
        )
    }

    @Test
    fun `a letterboxed viewer is still detected`() {
        assertTrue(app.matchesDetectionNodes(listOf(node("immersive_video_player", widthFraction = 0.5f))))
    }

    @Test
    fun `small hidden or other-app viewers are not detected`() {
        assertFalse(app.matchesDetectionNodes(listOf(node("immersive_video_player", heightFraction = 0.3f))))
        assertFalse(app.matchesDetectionNodes(listOf(node("immersive_video_player", visible = false))))
        assertFalse(app.matchesDetectionNodes(listOf(node("immersive_video_player", packageId = "com.example.other"))))
        assertFalse(app.matchesDetectionNodes(listOf(node("tweet_auto_playable_content_parent"))))
        assertFalse(app.matchesDetectionNodes(listOf(node(null, heightFraction = 1f))))
    }

    @Test
    fun `only the selected Videos tab is detected`() {
        val selectedTab = node("video_tab", heightFraction = 0.05f, selected = true)
        val unselectedTab = node("video_tab", heightFraction = 0.05f, selected = false)
        assertTrue(app.matchesDetectionNodes(listOf(selectedTab)))
        assertFalse(app.matchesDetectionNodes(listOf(unselectedTab)))
    }
}
