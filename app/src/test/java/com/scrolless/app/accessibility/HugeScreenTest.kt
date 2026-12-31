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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Checks that a huge screen can't fill the memory. Facebook opens web pages inside its own app, and those can be very long. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35, 37])
class HugeScreenTest {
    private val packageId = "com.facebook.katana"
    private val service = Robolectric.buildService(TestAccessibilityService::class.java).create().get()
    private val scanner = ContentScanner(service, { false }, { false }, { false })
    private val facebook = ResolvedBlockableApp(BlockableApp.FACEBOOK, packageId)

    private fun AccessibilityNodeInfo.add(child: AccessibilityNodeInfo) = shadowOf(this).addChild(child)

    private fun node(className: String, addChildren: AccessibilityNodeInfo.() -> Unit = {}) = testNode().apply {
        packageName = packageId
        this.className = className
        isVisibleToUser = true
        setBoundsInScreen(Rect(0, 97, 1080, 2298))
        addChildren()
    }

    private fun halfReel(top: Int, bottom: Int) = node("android.widget.Button") {
        isLongClickable = true
        setBoundsInScreen(Rect(0, top, 1080, bottom))
    }

    private fun reel() = node("androidx.recyclerview.widget.RecyclerView") {
        isScrollable = true
        add(node("android.widget.Button") { isLongClickable = true })
    }

    @Test
    fun `nothing inside a web page is read`() {
        // A reel never sits in a web page. Putting it there shows whether the scanner looked inside.
        service.showTestWindow(packageId) { add(node("android.webkit.WebView") { add(reel()) }) }
        assertNull(scanner.findVisibleBlockedContent(facebook))
    }

    @Test
    fun `a reel next to a web page is found`() {
        service.showTestWindow(packageId) {
            add(node("android.webkit.WebView") { add(node("android.view.View")) })
            add(node("android.view.ViewGroup") { add(reel()) })
        }
        assertNotNull(scanner.findVisibleBlockedContent(facebook))
    }

    @Test
    fun `a reel is found halfway through a swipe`() {
        service.showTestWindow(packageId) {
            add(
                node("androidx.recyclerview.widget.RecyclerView") {
                    isScrollable = true
                    add(halfReel(97, 1197))
                    add(halfReel(1197, 2298))
                },
            )
        }
        assertNotNull(scanner.findVisibleBlockedContent(facebook))
    }

    @Test
    fun `a big card that can be tapped and held is not a reel`() {
        service.showTestWindow(packageId) {
            add(
                node("androidx.recyclerview.widget.RecyclerView") {
                    isScrollable = true
                    add(
                        node("android.widget.Button") {
                            isLongClickable = true
                            isClickable = true
                        },
                    )
                },
            )
        }
        assertNull(scanner.findVisibleBlockedContent(facebook))
    }

    @Test
    fun `a reel is found before the hidden feed is read`() {
        service.showTestWindow(packageId) {
            // More than one read may take, so the reel is only found if the feed waits.
            add(
                node("android.view.ViewGroup") {
                    isVisibleToUser = false
                    repeat(600) { add(node("android.view.View") { isVisibleToUser = false }) }
                },
            )
            add(node("android.view.ViewGroup") { add(node("android.view.ViewGroup") { add(reel()) }) })
        }
        assertNotNull(scanner.findVisibleBlockedContent(facebook))
    }

    @Test
    fun `a reel on a busy screen is found`() {
        service.showTestWindow(packageId) {
            repeat(300) { add(node("android.view.View")) }
            add(node("android.view.ViewGroup") { add(reel()) })
        }
        assertNotNull(scanner.findVisibleBlockedContent(facebook))
    }

    @Test(timeout = 60_000)
    fun `a screen that never ends is given up on`() {
        // Each view lists the whole screen as its child again, so without a limit this runs until the memory is full.
        service.showTestWindow(packageId) {
            val screen = this
            repeat(2) { add(node("android.view.View") { add(screen) }) }
        }
        assertNull(scanner.findVisibleBlockedContent(facebook))
    }
}
