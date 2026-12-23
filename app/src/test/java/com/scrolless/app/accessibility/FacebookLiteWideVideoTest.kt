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
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.ResolvedBlockableApp
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Bounds are from Facebook Lite on a 1080 x 2424 Pixel 9 Pro Fold cover screen (Android 16) emulator. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35, 37], shadows = [IndexedTestNode::class])
class FacebookLiteWideVideoTest {
    private val service = Robolectric.buildService(TestAccessibilityService::class.java).create().get()
    private val scanner = ContentScanner(service, { false }, { false }, { false })
    private val facebookLite = ResolvedBlockableApp(BlockableApp.FACEBOOK_LITE, "com.facebook.lite")

    private val searchViewerTop = 152
    private val reelsTabTop = 270
    private val fullscreenButton = Rect(404, 1587, 677, 1662)

    /** Where Android said the window, its views and two of its buttons were while it turned. */
    private class Turn(val window: Rect, val views: Rect, val button: Rect, val sideButton: Rect)

    private val turns = listOf(
        Turn(Rect(-450, -114, 1531, 2539), Rect(-450, -114, 1531, 2539), Rect(236, 1487, 516, 1668), Rect(-245, 1641, -142, 1744)),
        Turn(Rect(-134, -53, 1215, 2478), Rect(-134, -53, 1215, 2478), Rect(355, 1557, 635, 1663), Rect(-55, 1850, 30, 1937)),
        // On a busy phone the window can already be straight while the views inside it aren't yet.
        Turn(Rect(0, 0, 1080, 2424), Rect(-263, -91, 1344, 2516), Rect(307, 1534, 590, 1670), Rect(-135, 1777, -41, 1871)),
    )

    @Test
    fun `a wide video opened from search plays`() {
        assertBlocked(false, listTop = searchViewerTop, button = fullscreenButton)
    }

    /** The window turns from landscape to portrait when the full-screen player closes, which moves the button off the center. */
    @Test
    fun `a wide video plays on while the window turns back from full screen`() {
        for (turn in turns) {
            assertBlocked(false, listTop = searchViewerTop, button = turn.button, turn = turn)
            assertBlocked(true, listTop = reelsTabTop, button = turn.button, turn = turn)
            assertBlocked(true, listTop = searchViewerTop, canScrollBack = true, button = turn.button, turn = turn)
        }
    }

    @Test
    fun `a tall video is a Reel while the window turns too`() {
        for (turn in turns) {
            assertBlocked(true, listTop = searchViewerTop, button = null, turn = turn)
            assertBlocked(true, listTop = searchViewerTop, button = turn.sideButton, turn = turn)
        }
    }

    @Test
    fun `a wide video reached by swiping is a Reel`() {
        assertBlocked(true, listTop = searchViewerTop, canScrollBack = true, button = fullscreenButton)
    }

    @Test
    fun `a wide video in the Reels tab is a Reel`() {
        assertBlocked(true, listTop = reelsTabTop, button = fullscreenButton)
        assertBlocked(true, listTop = reelsTabTop, canScrollBack = true, button = fullscreenButton)
    }

    @Test
    fun `a tall or square video opened from search is a Reel`() {
        assertBlocked(true, listTop = searchViewerTop, button = null)
    }

    @Test
    fun `other buttons in a reel don't make it a wide video`() {
        for ((name, bounds) in mapOf(
            "comment bar under the player" to Rect(0, 2219, 1080, 2365),
            "full-width button on the player" to Rect(30, 1800, 1050, 1900),
            "above the middle" to Rect(404, 700, 677, 775),
            "at the side" to Rect(948, 1715, 1080, 1871),
        )) {
            assertBlocked(true, listTop = searchViewerTop, button = bounds, message = name)
        }
        // Play and Follow can sit in the center, but they aren't plain view groups.
        assertBlocked(true, listTop = searchViewerTop, button = fullscreenButton, buttonClass = "android.widget.Button")
    }

    /** Both fill the app from its top with no list around them, so only the full-screen player's own wrapper differs. */
    @Test
    fun `with Stories included a story is blocked but a wide video in full screen plays`() {
        val scanner = ContentScanner(service, { false }, { false }, { true })
        fun isBlocked(window: Rect, player: Rect, wrapperId: String?): Boolean {
            service.showTestWindow(facebookLite.packageId) {
                setBoundsInScreen(window)
                add("android.widget.FrameLayout", player, id = "main_layout")
                add("android.widget.FrameLayout", player, id = wrapperId) {
                    add("android.widget.FrameLayout", player, id = "video_view")
                }
            }
            return scanner.findVisibleBlockedContent(facebookLite) != null
        }

        assertEquals(true, isBlocked(Rect(0, 0, 1080, 2424), Rect(0, 152, 1080, 2365), wrapperId = null))
        assertEquals(false, isBlocked(Rect(0, 0, 2424, 1080), Rect(0, 0, 2424, 1021), wrapperId = "videoview"))
        // While the window turns to full screen.
        assertEquals(false, isBlocked(Rect(-107, -351, 2532, 1432), Rect(-107, -351, 2514, 1375), wrapperId = "videoview"))
    }

    private fun assertBlocked(
        expected: Boolean,
        listTop: Int,
        button: Rect?,
        canScrollBack: Boolean = false,
        buttonClass: String = "android.view.ViewGroup",
        turn: Turn? = null,
        message: String? = null,
    ) {
        val window = turn?.window ?: Rect(0, 0, 1080, 2424)
        val views = turn?.views ?: window
        // A turning window stretches everything in it by the same amount.
        fun inViews(left: Int, top: Int, right: Int, bottom: Int) = Rect(
            views.left + left * views.width() / 1080,
            views.top + top * views.height() / 2424,
            views.left + right * views.width() / 1080,
            views.top + bottom * views.height() / 2424,
        )
        service.showTestWindow(facebookLite.packageId) {
            setBoundsInScreen(window)
            add("android.widget.FrameLayout", inViews(0, 152, 1080, 2365), id = "main_layout") {
                add("androidx.recyclerview.widget.RecyclerView", inViews(0, listTop, 1080, 2365)) {
                    isScrollable = true
                    if (canScrollBack) addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD)
                    add("android.view.ViewGroup", inViews(0, listTop, 1080, 2365)) {
                        add("android.view.ViewGroup", inViews(0, 299, 1080, 2219)) {
                            add("android.widget.FrameLayout", inViews(0, 299, 1080, 2219), id = "video_view")
                        }
                        if (button != null) add(buttonClass, button) { isClickable = true }
                    }
                }
            }
        }
        assertEquals(message, expected, scanner.findVisibleBlockedContent(facebookLite) != null)
    }

    private fun AccessibilityNodeInfo.add(type: String, bounds: Rect, id: String? = null, content: AccessibilityNodeInfo.() -> Unit = {}) {
        val child = if (Build.VERSION.SDK_INT >= 33) {
            AccessibilityNodeInfo()
        } else {
            @Suppress("DEPRECATION")
            AccessibilityNodeInfo.obtain()
        }
        child.className = type
        child.viewIdResourceName = id?.let { "${facebookLite.packageId}:id/$it" }
        child.isVisibleToUser = true
        child.setBoundsInScreen(bounds)
        child.content()
        shadowOf(this).addChild(child)
    }
}
