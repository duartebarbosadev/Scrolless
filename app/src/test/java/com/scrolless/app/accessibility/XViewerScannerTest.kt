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

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.ResolvedBlockableApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Simulates X 12.x's Compose tree: nodes carry view IDs but Android's indexed lookup finds nothing,
 * so detection must come from the scanner's tree walk.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35, 37])
class XViewerScannerTest {
    private val packageId = "com.twitter.android"
    private val service = Robolectric.buildService(TestAccessibilityService::class.java).create().get()
    private val scanner = ContentScanner(service, { false }, { false }, { false })
    private val x = ResolvedBlockableApp(BlockableApp.X, packageId)

    private fun newNode(): AccessibilityNodeInfo = if (Build.VERSION.SDK_INT >= 33) {
        AccessibilityNodeInfo()
    } else {
        @Suppress("DEPRECATION")
        AccessibilityNodeInfo.obtain()
    }

    private fun view(
        viewId: String,
        bounds: Rect = Rect(0, 0, 1080, 2400),
        selected: Boolean = false,
        visible: Boolean = true,
        qualified: Boolean = false,
    ) = newNode().apply {
        packageName = packageId
        viewIdResourceName = if (qualified) "$packageId:id/$viewId" else viewId
        className = "android.view.View"
        isVisibleToUser = visible
        isSelected = selected
        setBoundsInScreen(bounds)
    }

    private fun showChildren(vararg nodes: AccessibilityNodeInfo) {
        val root = newNode().apply {
            setSource(android.view.View(service))
            packageName = packageId
            className = "android.view.View"
            isVisibleToUser = true
            setBoundsInScreen(Rect(0, 0, 1080, 2400))
        }
        nodes.forEach { shadowOf(root).addChild(it) }
        val window = AccessibilityWindowInfo.obtain()
        shadowOf(window).apply {
            setId(1)
            setRoot(root)
            setType(AccessibilityWindowInfo.TYPE_APPLICATION)
            setActive(true)
            setFocused(true)
        }
        shadowOf(root).setAccessibilityWindowInfo(window)
        shadowOf(service).apply {
            setRootInActiveWindow(root)
            setWindows(listOf(window))
        }
    }

    @Test
    fun `fullscreen viewer is detected by the tree walk`() {
        showChildren(view("ImmersiveVideo", bounds = Rect(0, 0, 1080, 2158)))
        assertNotNull(scanner.findVisibleBlockedContent(x))
        showChildren(view("immersive_video_player", qualified = true))
        assertNotNull(scanner.findVisibleBlockedContent(x))
    }

    @Test
    fun `small inline video is not detected`() {
        showChildren(view("ImmersiveVideo", bounds = Rect(0, 800, 1080, 1400)))
        assertNull(scanner.findVisibleBlockedContent(x))
    }

    @Test
    fun `selected Videos tab is detected but unselected is not`() {
        showChildren(view("video_tab", bounds = Rect(0, 2200, 270, 2400), selected = true))
        assertNotNull(scanner.findVisibleBlockedContent(x))
        showChildren(view("video_tab", bounds = Rect(0, 2200, 270, 2400), selected = false, qualified = true))
        assertNull(scanner.findVisibleBlockedContent(x))
    }

    @Test
    fun `normal timeline content is not detected`() {
        showChildren(view("tweet_auto_playable_content_parent"), view("timeline_list"))
        assertNull(scanner.findVisibleBlockedContent(x))
    }

    @Test
    fun `scan reports X as the foreground app and its viewer as blocked content`() {
        showChildren(view("immersive_video_player"))
        val result = scanner.scan(eventPackage = packageId, windowsChanged = false, trackedApp = null, foregroundApp = null)
        assertEquals(x, result.foregroundApp)
        assertNotNull(result.content)
    }
}
