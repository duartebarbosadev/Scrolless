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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelBoundaryDetectorTest {

    private val detector = ReelBoundaryDetector()

    private fun instagram(
        fromIndex: Int,
        packageName: String = "com.instagram.android",
        viewId: String? = "com.instagram.android:id/clips_viewer_view_pager",
        heightFraction: Float = 0.9f,
    ) = ScrollSignal(packageName, "androidx.viewpager.widget.ViewPager", viewId, heightFraction, fromIndex)

    private fun facebook(
        fromIndex: Int,
        packageName: String = "com.facebook.katana",
        className: String? = "androidx.recyclerview.widget.RecyclerView",
        viewId: String? = "com.facebook.katana:id/(name removed)",
        heightFraction: Float = 0.9f,
    ) = ScrollSignal(packageName, className, viewId, heightFraction, fromIndex)

    private fun tiktok(
        scrollY: Int,
        packageName: String = "com.zhiliaoapp.musically",
        viewId: String? = "com.zhiliaoapp.musically:id/viewpager",
        heightPx: Int = 1_000,
    ) = ScrollSignal(packageName, "androidx.viewpager.widget.ViewPager", viewId, 0.9f, -1, scrollY, heightPx)

    private fun resolved(app: BlockableApp, packageName: String) = ResolvedBlockableApp(app, packageName)

    private fun scroll(signal: ScrollSignal, atMillis: Long = 0L) = detector.onScroll(signal, atMillis)

    @Test
    fun `instagram counts each new position once`() {
        detector.onVisitStarted(BlockableApp.REELS, 0L)

        assertEquals(BlockableApp.REELS, scroll(instagram(4)))
        assertEquals(BlockableApp.REELS, scroll(instagram(5)))
        assertNull("half swipe snaps back to the same reel", scroll(instagram(5)))
        assertNull("swipe back", scroll(instagram(4)))
        assertNull("and forward again", scroll(instagram(5)))
        assertEquals(BlockableApp.REELS, scroll(instagram(6), atMillis = 1L))
        assertEquals("a fast second swipe", BlockableApp.REELS, scroll(instagram(7), atMillis = 2L))
    }

    @Test
    fun `instagram ignores other sources but not other heights`() {
        detector.onVisitStarted(BlockableApp.REELS, 0L)

        assertNull(scroll(instagram(1, packageName = "com.example.launcher")))
        assertNull(scroll(instagram(2, viewId = "com.instagram.android:id/sticky_header_list")))
        assertNull(scroll(instagram(3, viewId = null)))
        assertNull(scroll(instagram(-1)))
        assertEquals(BlockableApp.REELS, scroll(instagram(4, heightFraction = 0.3f)))
    }

    @Test
    fun `apps without a signal are never counted`() {
        assertFalse(detector.onVisitStarted(BlockableApp.FACEBOOK_LITE, 0L))
        assertFalse(detector.onVisitStarted(BlockableApp.INSTAGRAM_LITE, 0L))
        assertNull(scroll(instagram(1, packageName = "com.google.android.youtube")))
    }

    @Test
    fun `only the probed packages are counted`() {
        assertTrue(detector.countsReels(resolved(BlockableApp.REELS, "com.instagram.android")))
        assertTrue(detector.countsReels(resolved(BlockableApp.FACEBOOK, "com.facebook.katana")))
        assertTrue(detector.countsReels(resolved(BlockableApp.TIKTOK, "com.zhiliaoapp.musically")))
        assertFalse(detector.countsReels(resolved(BlockableApp.TIKTOK, "com.ss.android.ugc.trill")))
        assertFalse(detector.countsReels(resolved(BlockableApp.TIKTOK, "com.ss.android.ugc.aweme")))
        assertFalse(detector.countsReels(resolved(BlockableApp.TIKTOK_LITE, "com.zhiliaoapp.musically.go")))
        assertTrue(detector.countsReels(resolved(BlockableApp.SHORTS, "com.google.android.youtube")))
        assertFalse(detector.countsReels(resolved(BlockableApp.SHORTS, "com.google.android.apps.youtube.kids")))
        assertFalse(detector.countsReels(resolved(BlockableApp.SHORTS, "app.revanced.android.youtube")))
        assertTrue(detector.countsReels(resolved(BlockableApp.SNAPCHAT, "com.snapchat.android")))
        assertFalse(detector.countsReels(resolved(BlockableApp.INSTAGRAM_LITE, "com.instagram.lite")))
        assertFalse(detector.countsReels(resolved(BlockableApp.FACEBOOK_LITE, "com.facebook.lite")))
    }

    @Test
    fun `tiktok counts the opening video at visit start and each new page once`() {
        assertTrue(detector.onVisitStarted(BlockableApp.TIKTOK, 0L))

        assertEquals(BlockableApp.TIKTOK, scroll(tiktok(3_000)))
        assertEquals("a fast second swipe", BlockableApp.TIKTOK, scroll(tiktok(4_000), atMillis = 1L))
        assertNull("half swipe snaps back", scroll(tiktok(4_000)))
        assertNull("swipe back", scroll(tiktok(3_000)))
        assertNull("and forward again", scroll(tiktok(4_000)))
        assertNull("below the first page reported", scroll(tiktok(2_000)))
    }

    @Test
    fun `tiktok ignores a position between pages`() {
        detector.onVisitStarted(BlockableApp.TIKTOK, 0L)

        assertNull(scroll(tiktok(1_500)))
        assertEquals(BlockableApp.TIKTOK, scroll(tiktok(2_000)))
    }

    @Test
    fun `tiktok only accepts the main app's pager`() {
        detector.onVisitStarted(BlockableApp.TIKTOK, 0L)

        assertNull(scroll(tiktok(1_000, packageName = "com.ss.android.ugc.trill")))
        assertNull(scroll(tiktok(1_000, viewId = "com.zhiliaoapp.musically:id/comment_list")))
        assertNull(scroll(tiktok(1_000, viewId = null)))
        assertNull(scroll(tiktok(1_000, heightPx = 0)))
        assertNull(scroll(tiktok(-1_000)))
    }

    @Test
    fun `tiktok resumed within a minute does not recount`() {
        detector.onVisitStarted(BlockableApp.TIKTOK, 0L)
        scroll(tiktok(1_000))
        detector.onVisitEnded(BlockableApp.TIKTOK, 10_000L)

        assertFalse(detector.onVisitStarted(BlockableApp.TIKTOK, 20_000L))
        assertNull(scroll(tiktok(1_000)))
    }

    private fun droppedTikTokVisit(vararg scrolledTo: Int) {
        detector.onVisitStarted(BlockableApp.TIKTOK, 0L)
        scrolledTo.forEach { scroll(tiktok(it)) }
        detector.onVisitEnded(BlockableApp.TIKTOK, 10_000L)
    }

    @Test
    fun `tiktok counts a swipe that arrives while the visit is briefly dropped`() {
        droppedTikTokVisit(1_000)
        assertNull(scroll(tiktok(2_000), atMillis = 10_300L))

        assertTrue(detector.onVisitStarted(BlockableApp.TIKTOK, 10_500L))
        assertNull(scroll(tiktok(2_000), atMillis = 10_600L))
    }

    @Test
    fun `tiktok does not recount a seen page scrolled to while dropped`() {
        droppedTikTokVisit(1_000, 2_000)
        scroll(tiktok(1_000), atMillis = 10_300L)

        assertFalse(detector.onVisitStarted(BlockableApp.TIKTOK, 10_500L))
    }

    @Test
    fun `tiktok ignores the first position scrolled to while dropped`() {
        droppedTikTokVisit()
        scroll(tiktok(0), atMillis = 10_300L)

        assertFalse(detector.onVisitStarted(BlockableApp.TIKTOK, 10_500L))
    }

    @Test
    fun `tiktok drops a swipe held longer than two seconds`() {
        droppedTikTokVisit(1_000)
        scroll(tiktok(2_000), atMillis = 10_300L)

        assertFalse(detector.onVisitStarted(BlockableApp.TIKTOK, 12_301L))
    }

    @Test
    fun `tiktok counts only the opening video in a new visit after a held swipe`() {
        droppedTikTokVisit(1_000)
        scroll(tiktok(2_000), atMillis = 80_000L)

        assertTrue(detector.onVisitStarted(BlockableApp.TIKTOK, 80_500L))
        assertEquals(BlockableApp.TIKTOK, scroll(tiktok(3_000), atMillis = 80_600L))
    }

    private fun read(position: Int) = detector.onPagePosition(BlockableApp.SHORTS, position)

    @Test
    fun `shorts counts the first read and each new position once`() {
        assertFalse("the first short is counted by its read", detector.onVisitStarted(BlockableApp.SHORTS, 0L))

        assertEquals(1, read(0))
        assertEquals(0, read(0))
        assertEquals(1, read(1))
        assertEquals("swipe back", 0, read(0))
        assertEquals("and forward again", 0, read(1))
    }

    @Test
    fun `shorts counts every video a skipped read passed`() {
        detector.onVisitStarted(BlockableApp.SHORTS, 0L)
        read(5)

        assertEquals(2, read(7))
    }

    @Test
    fun `shorts opened at a later position counts one`() {
        detector.onVisitStarted(BlockableApp.SHORTS, 0L)

        assertEquals(1, read(8))
        assertEquals("below the first position read", 0, read(7))
        assertEquals(0, read(8))
        assertEquals(1, read(9))
    }

    @Test
    fun `shorts reads outside a visit count nothing`() {
        assertEquals(0, read(0))

        detector.onVisitStarted(BlockableApp.SHORTS, 0L)

        assertEquals(1, read(0))
    }

    @Test
    fun `shorts resumed within a minute keeps what was seen without filling the gap`() {
        detector.onVisitStarted(BlockableApp.SHORTS, 0L)
        read(0)
        read(1)
        detector.onVisitEnded(BlockableApp.SHORTS, 10_000L)
        detector.onVisitStarted(BlockableApp.SHORTS, 20_000L)

        assertEquals(0, read(1))
        detector.onVisitEnded(BlockableApp.SHORTS, 30_000L)
        detector.onVisitStarted(BlockableApp.SHORTS, 40_000L)
        assertEquals(1, read(6))
    }

    @Test
    fun `shorts after more than a minute starts fresh`() {
        detector.onVisitStarted(BlockableApp.SHORTS, 0L)
        read(0)
        detector.onVisitEnded(BlockableApp.SHORTS, 10_000L)
        detector.onVisitStarted(BlockableApp.SHORTS, 70_001L)

        assertEquals(1, read(0))
    }

    private fun spotlight(
        packageName: String = "com.snapchat.android",
        className: String? = "android.widget.FrameLayout",
        viewId: String? = null,
        widthFraction: Float = 1f,
        heightFraction: Float = 1f,
        descriptionChanged: Boolean = true,
    ) = ContentChangeSignal(packageName, className, viewId, widthFraction, heightFraction, descriptionChanged)

    @Test
    fun `spotlight counts the opening video at visit start and each content swap after`() {
        assertTrue(detector.onVisitStarted(BlockableApp.SNAPCHAT, 0L))

        assertEquals(BlockableApp.SNAPCHAT, detector.onContentSwap(spotlight()))
        assertEquals("no position, so close swaps both count", BlockableApp.SNAPCHAT, detector.onContentSwap(spotlight()))
    }

    @Test
    fun `spotlight ignores other content changes`() {
        detector.onVisitStarted(BlockableApp.SNAPCHAT, 0L)

        assertNull(detector.onContentSwap(spotlight(packageName = "com.android.systemui")))
        assertNull(detector.onContentSwap(spotlight(className = "android.view.View")))
        assertNull(detector.onContentSwap(spotlight(viewId = "com.snapchat.android:id/comments")))
        assertNull(detector.onContentSwap(spotlight(widthFraction = 0.5f)))
        assertNull(detector.onContentSwap(spotlight(heightFraction = 0.5f)))
        assertNull(detector.onContentSwap(spotlight(descriptionChanged = false)))
    }

    @Test
    fun `spotlight swaps count only during a visit`() {
        assertNull(detector.onContentSwap(spotlight()))
        assertFalse(detector.isVisiting(BlockableApp.SNAPCHAT))

        detector.onVisitStarted(BlockableApp.SNAPCHAT, 0L)
        assertTrue(detector.isVisiting(BlockableApp.SNAPCHAT))
        detector.onVisitEnded(BlockableApp.SNAPCHAT, 10_000L)

        assertNull(detector.onContentSwap(spotlight()))
        assertFalse("back within a minute", detector.onVisitStarted(BlockableApp.SNAPCHAT, 20_000L))
    }

    @Test
    fun `only flagged snapchat frames are read`() {
        val frame = "android.widget.FrameLayout"
        assertTrue(detector.mayBeContentSwap("com.snapchat.android", frame, descriptionChanged = true))
        assertFalse(detector.mayBeContentSwap("com.snapchat.android", frame, descriptionChanged = false))
        assertFalse(detector.mayBeContentSwap("com.snapchat.android", "android.view.View", descriptionChanged = true))
        assertFalse(detector.mayBeContentSwap("com.android.systemui", frame, descriptionChanged = true))
    }

    @Test
    fun `a different shorts position leaves the current one, in either direction`() {
        detector.onVisitStarted(BlockableApp.SHORTS, 0L)
        assertFalse("the first read is the opening short", detector.leavesPosition(BlockableApp.SHORTS, 3))
        read(3)

        assertFalse(detector.leavesPosition(BlockableApp.SHORTS, 3))
        assertTrue(detector.leavesPosition(BlockableApp.SHORTS, 4))
        assertTrue(detector.leavesPosition(BlockableApp.SHORTS, 2))

        detector.onVisitEnded(BlockableApp.SHORTS, 1_000L)
        assertFalse(detector.leavesPosition(BlockableApp.SHORTS, 4))
    }

    @Test
    fun `spotlight swipes can't be seen in a short window`() {
        assertFalse(detector.canSeeSwipes(BlockableApp.SNAPCHAT, windowHeightFraction = 0.5f))
        assertTrue(detector.canSeeSwipes(BlockableApp.SNAPCHAT, windowHeightFraction = 1f))
    }

    @Test
    fun `only scrolls that can carry a position are read`() {
        val pager = "androidx.viewpager.widget.ViewPager"
        assertTrue(detector.mayReportPosition("com.instagram.android", pager, 0))
        assertFalse(detector.mayReportPosition("com.instagram.android", pager, -1))
        assertTrue(detector.mayReportPosition("com.zhiliaoapp.musically", pager, -1))
        assertFalse(detector.mayReportPosition("com.zhiliaoapp.musically", "android.widget.HorizontalScrollView", -1))
        assertFalse(detector.mayReportPosition("com.google.android.youtube", pager, 0))
    }

    @Test
    fun `instagram visit start counts nothing on its own`() {
        assertFalse(detector.onVisitStarted(BlockableApp.REELS, 0L))
    }

    @Test
    fun `instagram opening position held from just before the visit counts once`() {
        assertNull(scroll(instagram(9), atMillis = 1_000L))

        assertTrue(detector.onVisitStarted(BlockableApp.REELS, 3_000L))
        assertNull(scroll(instagram(9), atMillis = 3_100L))
        assertEquals(BlockableApp.REELS, scroll(instagram(10), atMillis = 4_000L))
    }

    @Test
    fun `instagram drops a held position older than two seconds`() {
        scroll(instagram(9), atMillis = 1_000L)

        assertFalse(detector.onVisitStarted(BlockableApp.REELS, 3_001L))
        assertEquals(BlockableApp.REELS, scroll(instagram(9), atMillis = 3_100L))
    }

    @Test
    fun `a blocked visit drops the held position`() {
        scroll(instagram(9), atMillis = 1_000L)
        detector.onVisitBlocked(BlockableApp.REELS)

        assertFalse(detector.onVisitStarted(BlockableApp.REELS, 1_500L))
    }

    @Test
    fun `facebook counts the opening reel at visit start`() {
        assertTrue(detector.onVisitStarted(BlockableApp.FACEBOOK, 0L))
        assertNull("opening event has no position", scroll(facebook(-1)))
        assertEquals(BlockableApp.FACEBOOK, scroll(facebook(2)))
        assertEquals(BlockableApp.FACEBOOK, scroll(facebook(3)))
        assertNull(scroll(facebook(2)))
    }

    @Test
    fun `facebook treats positions below the first one reported as seen`() {
        detector.onVisitStarted(BlockableApp.FACEBOOK, 0L)
        scroll(facebook(2))

        assertNull(scroll(facebook(1)))
        assertNull(scroll(facebook(0)))
    }

    @Test
    fun `facebook ignores scrolls outside a visit`() {
        assertNull(scroll(facebook(7), atMillis = 1_000L))

        assertTrue(detector.onVisitStarted(BlockableApp.FACEBOOK, 1_500L))
        assertEquals(BlockableApp.FACEBOOK, scroll(facebook(7), atMillis = 2_000L))
    }

    @Test
    fun `facebook only accepts the full screen reels list`() {
        detector.onVisitStarted(BlockableApp.FACEBOOK, 0L)

        assertNull(scroll(facebook(1, packageName = "com.example.launcher")))
        assertNull(scroll(facebook(2, heightFraction = 0.74f)))
        assertNull(scroll(facebook(3, className = "androidx.viewpager.widget.ViewPager")))
        assertNull(scroll(facebook(4, viewId = "android:id/list")))
        assertNull(scroll(facebook(5, viewId = null)))
        assertNull(scroll(facebook(-1)))
        assertEquals(BlockableApp.FACEBOOK, scroll(facebook(6, heightFraction = 0.75f)))
    }

    @Test
    fun `back within a minute carries on the same visit`() {
        detector.onVisitStarted(BlockableApp.FACEBOOK, 0L)
        scroll(facebook(2))
        detector.onVisitEnded(BlockableApp.FACEBOOK, 10_000L)

        assertFalse(detector.onVisitStarted(BlockableApp.FACEBOOK, 70_000L))
        assertNull(scroll(facebook(2)))
        assertEquals(BlockableApp.FACEBOOK, scroll(facebook(3)))
    }

    @Test
    fun `back after more than a minute starts fresh`() {
        detector.onVisitStarted(BlockableApp.FACEBOOK, 0L)
        scroll(facebook(5))
        detector.onVisitEnded(BlockableApp.FACEBOOK, 10_000L)

        assertTrue(detector.onVisitStarted(BlockableApp.FACEBOOK, 70_001L))
        assertEquals(BlockableApp.FACEBOOK, scroll(facebook(1)))
    }

    @Test
    fun `ending a visit that never started does not extend the gap`() {
        detector.onVisitStarted(BlockableApp.FACEBOOK, 0L)
        detector.onVisitEnded(BlockableApp.FACEBOOK, 0L)
        detector.onVisitEnded(BlockableApp.FACEBOOK, 59_000L)

        assertTrue(detector.onVisitStarted(BlockableApp.FACEBOOK, 61_000L))
    }

    @Test
    fun `each app keeps its own visit`() {
        detector.onVisitStarted(BlockableApp.REELS, 0L)
        scroll(instagram(3))
        detector.onVisitEnded(BlockableApp.REELS, 1_000L)

        assertTrue(detector.onVisitStarted(BlockableApp.FACEBOOK, 2_000L))
        detector.onVisitEnded(BlockableApp.FACEBOOK, 3_000L)

        detector.onVisitStarted(BlockableApp.REELS, 4_000L)
        assertNull(scroll(instagram(3), atMillis = 4_100L))
    }

    @Test
    fun `leaving the current reel is reported in either direction`() {
        detector.onVisitStarted(BlockableApp.REELS, 0L)

        assertNull("the opening reel's own position", detector.reelLeftBy(instagram(4)))
        assertNull("snapping back to it", detector.reelLeftBy(instagram(4)))
        assertEquals(BlockableApp.REELS, detector.reelLeftBy(instagram(5)))
        assertEquals("back to a seen reel", BlockableApp.REELS, detector.reelLeftBy(instagram(4)))
    }

    @Test
    fun `an opening position from just before the visit is the current reel`() {
        detector.reelLeftBy(instagram(9))
        detector.onVisitStarted(BlockableApp.REELS, 0L)

        assertNull(detector.reelLeftBy(instagram(9)))
        assertEquals(BlockableApp.REELS, detector.reelLeftBy(instagram(8)))
    }

    @Test
    fun `facebook's first position in a new visit is already a swipe`() {
        detector.onVisitStarted(BlockableApp.FACEBOOK, 0L)
        detector.reelLeftBy(facebook(3))
        detector.onVisitEnded(BlockableApp.FACEBOOK, 0L)
        detector.onVisitStarted(BlockableApp.FACEBOOK, 120_000L)

        assertEquals(BlockableApp.FACEBOOK, detector.reelLeftBy(facebook(3)))
        assertNull(detector.reelLeftBy(facebook(3)))
    }

    @Test
    fun `facebook's first position after resuming a visit is already a swipe`() {
        detector.onVisitStarted(BlockableApp.FACEBOOK, 0L)
        detector.reelLeftBy(facebook(1))
        detector.onVisitEnded(BlockableApp.FACEBOOK, 10_000L)
        detector.onVisitStarted(BlockableApp.FACEBOOK, 20_000L)

        assertEquals(BlockableApp.FACEBOOK, detector.reelLeftBy(facebook(1)))
    }

    @Test
    fun `facebook swipes can't be seen in a short window`() {
        assertFalse(detector.canSeeSwipes(BlockableApp.FACEBOOK, windowHeightFraction = 0.5f))
        assertTrue(detector.canSeeSwipes(BlockableApp.FACEBOOK, windowHeightFraction = 1f))
        assertTrue("instagram's pager has no height filter", detector.canSeeSwipes(BlockableApp.REELS, windowHeightFraction = 0.5f))
    }

    @Test
    fun `nothing is left outside a visit or from another list`() {
        detector.reelLeftBy(instagram(1))
        assertNull("no visit", detector.reelLeftBy(instagram(2)))

        detector.onVisitStarted(BlockableApp.REELS, 0L)

        assertNull(detector.reelLeftBy(instagram(7, viewId = "com.instagram.android:id/sticky_header_list")))
    }
}
