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

/** The parts of a scroll event that reel counting reads. Holds no on-screen text. */
internal data class ScrollSignal(
    val packageName: String?,
    val className: String?,
    val viewId: String?,
    /** Height of the scrolling view as a fraction of the screen height. */
    val sourceHeightFraction: Float,
    val fromIndex: Int,
    val scrollY: Int = -1,
    val sourceHeightPx: Int = 0,
)

internal data class ContentChangeSignal(
    val packageName: String?,
    val className: String?,
    val viewId: String?,
    val widthFraction: Float,
    val heightFraction: Float,
    val descriptionChanged: Boolean,
)

internal class ReelBoundaryDetector {

    private class Visit {
        var active = false
        var endedAtMillis: Long? = null
        val seen = mutableSetOf<Int>()
        var firstPosition: Int? = null
        var current: Int? = null
        var heldPosition: Int? = null
        var heldAtMillis = 0L

        fun addFromFirstPosition(position: Int): Boolean {
            val first = firstPosition ?: position.also { firstPosition = it }
            return position >= first && seen.add(position)
        }
    }

    private val visits = COUNTED_PACKAGES.keys.associateWith { Visit() }

    /** Call when the user is allowed to view [app]'s reels. Returns true if a reel should be counted now. */
    fun onVisitStarted(app: BlockableApp, nowMillis: Long): Boolean {
        val visit = visits[app] ?: return false
        if (visit.active) return false
        val resumed = visit.endedAtMillis?.let { nowMillis - it <= RESUME_WINDOW_MILLIS } == true
        if (!resumed) {
            visit.seen.clear()
            visit.firstPosition = null
        }
        // Instagram's current position may be the opening report held from just before this start.
        if (app != BlockableApp.REELS) visit.current = null
        visit.active = true
        if (app == BlockableApp.SHORTS) return false

        val held = visit.heldPosition?.takeIf { nowMillis - visit.heldAtMillis <= HOLD_MILLIS }
        visit.heldPosition = null
        return when {
            app == BlockableApp.REELS -> held != null && visit.seen.add(held)
            !resumed -> true
            else -> held != null && held > 0 && visit.addFromFirstPosition(held)
        }
    }

    /** Returns the app that just showed a new reel, or null if this scroll doesn't add one. */
    fun onScroll(signal: ScrollSignal, nowMillis: Long): BlockableApp? {
        val (app, position) = pagerPosition(signal) ?: return null
        val visit = visits.getValue(app)
        if (!visit.active) {
            if (app == BlockableApp.REELS || app == BlockableApp.TIKTOK) {
                visit.heldPosition = position
                visit.heldAtMillis = nowMillis
            }
            return null
        }
        val isNew = if (app == BlockableApp.REELS) visit.seen.add(position) else visit.addFromFirstPosition(position)
        return app.takeIf { isNew }
    }

    fun onPagePosition(app: BlockableApp, position: Int): Int {
        val visit = visits[app]?.takeIf { it.active } ?: return 0
        val previous = visit.current
        visit.current = position
        val firstPosition = visit.firstPosition ?: position.also { visit.firstPosition = it }
        if (position < firstPosition) return 0
        val from = if (previous != null && previous < position) previous + 1 else position
        return (maxOf(from, firstPosition)..position).count(visit.seen::add)
    }

    fun leavesPosition(app: BlockableApp, position: Int): Boolean {
        val visit = visits[app]?.takeIf { it.active } ?: return false
        return visit.current?.let { it != position } == true
    }

    fun mayBeContentSwap(packageName: String?, className: String?, descriptionChanged: Boolean): Boolean =
        descriptionChanged && packageName == SNAPCHAT_PACKAGE && className == SNAPCHAT_PLAYER_CLASS

    fun onContentSwap(signal: ContentChangeSignal): BlockableApp? {
        val fillsScreen = signal.widthFraction >= SNAPCHAT_MIN_SCREEN_FRACTION && signal.heightFraction >= SNAPCHAT_MIN_SCREEN_FRACTION
        if (!mayBeContentSwap(signal.packageName, signal.className, signal.descriptionChanged)) return null
        if (signal.viewId != null || !fillsScreen) return null
        return BlockableApp.SNAPCHAT.takeIf(::isVisiting)
    }

    fun isVisiting(app: BlockableApp): Boolean = visits[app]?.active == true

    /**
     * Returns the app whose current reel this scroll moved away from, in either direction. Unlike
     * [onScroll], reels already seen count too.
     */
    fun reelLeftBy(signal: ScrollSignal): BlockableApp? {
        val (app, position) = pagerPosition(signal) ?: return null
        val visit = visits.getValue(app)
        val previous = visit.current
        visit.current = position
        val moved = if (previous == null) app != BlockableApp.REELS else previous != position
        return app.takeIf { visit.active && moved }
    }

    fun countsReels(app: ResolvedBlockableApp): Boolean = COUNTED_PACKAGES[app.app] == app.packageId

    fun mayReportPosition(packageName: String, className: String?, fromIndex: Int): Boolean = when (packageName) {
        TIKTOK_PACKAGE -> className == TIKTOK_PAGER_CLASS
        INSTAGRAM_PACKAGE, FACEBOOK_PACKAGE -> fromIndex >= 0
        else -> false
    }

    /** False when [app]'s window is too short for its pager to pass the height filter. */
    fun canSeeSwipes(app: BlockableApp, windowHeightFraction: Float): Boolean = when (app) {
        BlockableApp.FACEBOOK -> windowHeightFraction >= FACEBOOK_MIN_HEIGHT_FRACTION
        BlockableApp.SNAPCHAT -> windowHeightFraction >= SNAPCHAT_MIN_SCREEN_FRACTION
        else -> true
    }

    fun onVisitEnded(app: BlockableApp, nowMillis: Long) {
        val visit = visits[app]?.takeIf { it.active } ?: return
        visit.active = false
        visit.endedAtMillis = nowMillis
    }

    /** Call when [app]'s reels are blocked on entry, so nothing seen on the way in is counted later. */
    fun onVisitBlocked(app: BlockableApp) {
        visits[app]?.heldPosition = null
    }

    private fun pagerPosition(signal: ScrollSignal): Pair<BlockableApp, Int>? = when {
        signal.packageName == TIKTOK_PACKAGE && signal.viewId == TIKTOK_PAGER_ID -> tikTokPage(signal)?.let { BlockableApp.TIKTOK to it }

        signal.fromIndex < 0 -> null

        signal.packageName == INSTAGRAM_PACKAGE && signal.viewId == INSTAGRAM_PAGER_ID -> BlockableApp.REELS to signal.fromIndex

        signal.packageName == FACEBOOK_PACKAGE &&
            signal.className == FACEBOOK_PAGER_CLASS &&
            signal.viewId == FACEBOOK_PAGER_ID &&
            signal.sourceHeightFraction >= FACEBOOK_MIN_HEIGHT_FRACTION -> BlockableApp.FACEBOOK to signal.fromIndex

        else -> null
    }

    private fun tikTokPage(signal: ScrollSignal): Int? {
        val height = signal.sourceHeightPx
        if (height <= 0 || signal.scrollY < 0 || signal.scrollY % height != 0) return null
        return signal.scrollY / height
    }

    private companion object {
        const val RESUME_WINDOW_MILLIS = 60_000L
        const val HOLD_MILLIS = 2_000L

        const val INSTAGRAM_PACKAGE = "com.instagram.android"
        const val INSTAGRAM_PAGER_ID = "com.instagram.android:id/clips_viewer_view_pager"

        const val FACEBOOK_PACKAGE = "com.facebook.katana"
        const val FACEBOOK_PAGER_CLASS = "androidx.recyclerview.widget.RecyclerView"
        const val FACEBOOK_PAGER_ID = "com.facebook.katana:id/(name removed)"
        const val FACEBOOK_MIN_HEIGHT_FRACTION = 0.75f

        const val YOUTUBE_PACKAGE = "com.google.android.youtube"

        const val SNAPCHAT_PACKAGE = "com.snapchat.android"
        const val SNAPCHAT_PLAYER_CLASS = "android.widget.FrameLayout"
        const val SNAPCHAT_MIN_SCREEN_FRACTION = 0.9f

        const val TIKTOK_PACKAGE = "com.zhiliaoapp.musically"
        const val TIKTOK_PAGER_CLASS = "androidx.viewpager.widget.ViewPager"
        const val TIKTOK_PAGER_ID = "com.zhiliaoapp.musically:id/viewpager"

        val COUNTED_PACKAGES = mapOf(
            BlockableApp.REELS to INSTAGRAM_PACKAGE,
            BlockableApp.FACEBOOK to FACEBOOK_PACKAGE,
            BlockableApp.TIKTOK to TIKTOK_PACKAGE,
            BlockableApp.SHORTS to YOUTUBE_PACKAGE,
            BlockableApp.SNAPCHAT to SNAPCHAT_PACKAGE,
        )
    }
}
