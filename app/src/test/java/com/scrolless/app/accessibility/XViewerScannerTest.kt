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
import android.view.accessibility.AccessibilityNodeInfo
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

/** Checks that X's player is found by walking the screen, because its tags aren't in Android's view ID lookup. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35, 37])
class XViewerScannerTest {
    private val packageId = "com.twitter.android"
    private val service = Robolectric.buildService(TestAccessibilityService::class.java).create().get()
    private val scanner = ContentScanner(service, { false }, { false }, { false })
    private val x = ResolvedBlockableApp(BlockableApp.X, packageId)

    private fun AccessibilityNodeInfo.addTag(
        tag: String?,
        bounds: Rect = Rect(0, 97, 1080, 2298),
        visible: Boolean = true,
        addChildren: AccessibilityNodeInfo.() -> Unit = {},
    ) {
        val child = testNode().apply {
            packageName = packageId
            viewIdResourceName = tag
            className = "android.view.View"
            isVisibleToUser = visible
            setBoundsInScreen(bounds)
            addChildren()
        }
        shadowOf(this).addChild(child)
    }

    @Test
    fun `the full-screen player is blocked content`() {
        service.showTestWindow(packageId) { addTag("VideoTab") }
        val result = scanner.scan(eventPackage = packageId, windowsChanged = false, trackedApp = null, foregroundApp = null)
        assertEquals(x, result.foregroundApp)
        assertNotNull(result.content)
    }

    @Test
    fun `a small or hidden view with the same tag is not blocked`() {
        service.showTestWindow(packageId) { addTag("VideoTab", bounds = Rect(0, 2100, 270, 2298)) }
        assertNull(scanner.findVisibleBlockedContent(x))
        service.showTestWindow(packageId) { addTag("VideoTab", visible = false) }
        assertNull(scanner.findVisibleBlockedContent(x))
    }

    @Test
    fun `the player is found inside other full-screen views and small hidden ones`() {
        service.showTestWindow(packageId) { addTag(null) { addTag(null) { addTag("VideoTab") } } }
        assertNotNull(scanner.findVisibleBlockedContent(x))
        service.showTestWindow(packageId) { addTag(null, bounds = Rect(), visible = false) { addTag("VideoTab") } }
        assertNotNull(scanner.findVisibleBlockedContent(x))
    }

    @Test
    fun `nothing inside a small view is read`() {
        // The player never sits in a small view. Putting it there shows whether the scanner looked inside.
        service.showTestWindow(packageId) { addTag("timeline_post", bounds = Rect(0, 500, 1080, 1100)) { addTag("VideoTab") } }
        assertNull(scanner.findVisibleBlockedContent(x))
    }

    @Test
    fun `the feed and the photo viewer are not blocked`() {
        for (tag in listOf("MainLanding", "MediaGallery")) {
            service.showTestWindow(packageId) { addTag(tag) }
            assertNull(tag, scanner.findVisibleBlockedContent(x))
        }
    }
}
