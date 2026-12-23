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
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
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

    /** The button on the side of a reel that is nearest to the player's center. */
    private val sideButton = Rect(948, 1715, 1080, 1871)

    /** Leaving the full-screen player turns the window from landscape (90 degrees) to portrait. */
    private val turningAngles = 5..90 step 5

    @Test
    fun `a wide video opened from search plays`() {
        assertBlocked(false, listTop = searchViewerTop, button = fullscreenButton)
    }

    @Test
    fun `a wide video plays on while the window turns back from full screen`() {
        for (angle in turningAngles) {
            assertBlocked(false, listTop = searchViewerTop, button = fullscreenButton, angle = angle)
        }
    }

    @Test
    fun `a wide video reached by swiping stays a Reel while the window turns back from full screen`() {
        for (angle in turningAngles) {
            assertBlocked(true, listTop = searchViewerTop, canScrollBack = true, button = fullscreenButton, angle = angle)
        }
    }

    @Test
    fun `a tall video is a Reel while the window turns too`() {
        for (angle in turningAngles) {
            assertBlocked(true, listTop = searchViewerTop, button = null, angle = angle)
            assertBlocked(true, listTop = searchViewerTop, button = sideButton, angle = angle)
        }
        // Turned further than this, the Reels tab's list is too narrow for the window to look like a Reel at all.
        for (angle in 5..50 step 5) {
            assertBlocked(true, listTop = reelsTabTop, button = null, angle = angle)
            assertBlocked(true, listTop = reelsTabTop, button = sideButton, angle = angle)
        }
    }

    /** On a busy phone the window can already be straight while the views inside it aren't yet. */
    @Test
    fun `a wide video plays on when only its views are still turning`() {
        assertBlocked(false, listTop = searchViewerTop, button = fullscreenButton, angle = 14, windowAngle = 0)
    }

    /** The list and the player are read first, so the window can turn further, or end its turn, before main_layout is read. */
    @Test
    fun `a wide video plays on when the window turns while the screen is read`() {
        for (angle in 0..90) {
            for (containerAngle in setOf(0, (angle - 8).coerceAtLeast(0), (angle - 1).coerceAtLeast(0), angle + 1, angle + 8)) {
                assertBlocked(
                    false,
                    listTop = searchViewerTop,
                    button = fullscreenButton,
                    angle = angle,
                    containerAngle = containerAngle.coerceAtMost(90),
                    message = "list at $angle, main_layout at $containerAngle",
                )
            }
        }
    }

    /** Going full screen takes the list and its buttons away, which can happen after the list was found. */
    @Test
    fun `a wide video plays on when its list disappears while the screen is read`() {
        assertBlocked(false, listTop = searchViewerTop, button = null, isListGone = true)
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
            "at the side" to sideButton,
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
        angle: Int = 0,
        windowAngle: Int = angle,
        containerAngle: Int = angle,
        isListGone: Boolean = false,
        message: String? = null,
    ) {
        fun inViews(left: Int, top: Int, right: Int, bottom: Int) = Rect(left, top, right, bottom).turned(angle)
        service.showTestWindow(facebookLite.packageId) {
            setBoundsInScreen(Rect(0, 0, 1080, 2424).turned(windowAngle))
            // Android leaves this one out of the list's parents, so it can only be found by its ID.
            add("android.widget.FrameLayout", Rect(0, 152, 1080, 2365).turned(containerAngle), id = "main_layout")
            add("androidx.recyclerview.widget.RecyclerView", inViews(0, listTop, 1080, 2365)) {
                isScrollable = true
                shadowOf(this).setRefreshReturnValue(!isListGone)
                if (canScrollBack) addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD)
                add("android.view.ViewGroup", inViews(0, listTop, 1080, 2365)) {
                    add("android.view.ViewGroup", inViews(0, 299, 1080, 2219)) {
                        add("android.widget.FrameLayout", inViews(0, 299, 1080, 2219), id = "video_view")
                    }
                    if (button != null) add(buttonClass, button.turned(angle)) { isClickable = true }
                }
            }
        }
        assertEquals(message, expected, scanner.findVisibleBlockedContent(facebookLite) != null)
    }

    /** The upright box around this one after turning the screen by [degrees], which is what Android reports. */
    private fun Rect.turned(degrees: Int): Rect {
        val cos = cos(Math.toRadians(degrees.toDouble()))
        val sin = sin(Math.toRadians(degrees.toDouble()))
        val fromCenterX = exactCenterX() - 540
        val fromCenterY = exactCenterY() - 1212
        val centerX = 540 + fromCenterX * cos - fromCenterY * sin
        val centerY = 1212 + fromCenterX * sin + fromCenterY * cos
        val halfWidth = (width() * cos + height() * sin) / 2
        val halfHeight = (width() * sin + height() * cos) / 2
        return Rect(
            (centerX - halfWidth).roundToInt(),
            (centerY - halfHeight).roundToInt(),
            (centerX + halfWidth).roundToInt(),
            (centerY + halfHeight).roundToInt(),
        )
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
