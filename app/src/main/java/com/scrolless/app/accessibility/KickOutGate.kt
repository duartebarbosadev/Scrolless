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

internal class KickOutGate {

    private var armedApp: BlockableApp? = null
    private var waitingSinceMillis = 0L
    private var waitMillis = 0L
    private var isAsking = false

    val isArmed: Boolean get() = armedApp != null

    /**
     * Call when time runs out while viewing. Returns false if this viewing can't wait and must be
     * blocked now.
     */
    fun arm(app: BlockableApp, isStories: Boolean, enabled: Boolean, nowMillis: Long): Boolean {
        if (!enabled || isStories || app !in APPS_WITH_SWIPE_SIGNAL) return false
        armedApp = app
        isAsking = false
        restartWait(nowMillis, unconfirmedWaitMillis(app))
        return true
    }

    fun onSameReel(app: BlockableApp, nowMillis: Long) {
        if (armedApp == app) restartWait(nowMillis, unconfirmedWaitMillis(app))
    }

    fun hasWaitedTooLong(nowMillis: Long): Boolean = isArmed && !isAsking && nowMillis - waitingSinceMillis >= waitMillis

    fun ask() {
        isAsking = true
    }

    fun keepWaiting(nowMillis: Long) {
        isAsking = false
        restartWait(nowMillis, ASK_AGAIN_MILLIS)
    }

    /** Returns true if this swipe away from the current reel should be blocked. */
    fun onSwipe(app: BlockableApp): Boolean {
        if (armedApp != app) return false
        clear()
        return true
    }

    fun clear() {
        armedApp = null
    }

    private fun restartWait(nowMillis: Long, durationMillis: Long) {
        waitingSinceMillis = nowMillis
        waitMillis = durationMillis
    }

    private fun unconfirmedWaitMillis(app: BlockableApp) = if (app == BlockableApp.SHORTS) UNREAD_SHORT_WAIT_MILLIS else ASK_AGAIN_MILLIS

    private companion object {
        const val UNREAD_SHORT_WAIT_MILLIS = 60_000L
        const val ASK_AGAIN_MILLIS = 300_000L

        val APPS_WITH_SWIPE_SIGNAL =
            setOf(BlockableApp.REELS, BlockableApp.FACEBOOK, BlockableApp.TIKTOK, BlockableApp.SHORTS, BlockableApp.SNAPCHAT)
    }
}
