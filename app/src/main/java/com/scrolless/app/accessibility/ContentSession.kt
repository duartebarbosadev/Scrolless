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

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
import com.scrolless.app.core.model.ContentBlockAction
import com.scrolless.app.core.model.ResolvedBlockableApp
import com.scrolless.app.ui.overlay.ContentCover

/** Whether the user's allowance for videos sent in DMs lets a detected video play. */
internal enum class DmExemption {
    /** The screen shows every sign of a video sent in a DM. */
    Applies,

    /** The allowance is off, the app has no DM rule, or the screen shows a sign of a video not sent in a DM. */
    DoesNotApply,

    /**
     * Some signs of a DM are missing but nothing rules one out, such as while the app hides its controls.
     * A new session treats this as [DoesNotApply]; an ongoing one keeps its earlier answer.
     */
    Unclear,
}

/** Information about blocked content detected on screen. */
internal data class DetectedBlockedContent(val app: ResolvedBlockableApp, val dmExemption: DmExemption, val cover: ContentCover? = null) {
    /** Whether the user's DM allowance lets this video play while its viewing time is still counted. */
    val blockingSuppressed: Boolean get() = dmExemption == DmExemption.Applies

    /**
     * Keeps [previous]'s DM answer when this screen can't give one. Holding a shared Instagram reel to play it
     * at 2x hides the sender and timestamp, and without this the reel would be blocked as if it came from the feed.
     * Only for content that continues [previous]'s session, so a new visit must show it came from a DM again.
     * A session isn't tied to one reel: it covers every reel the user swipes to in the same viewer, so the answer
     * carries over to any of them that still shows some DM views.
     */
    fun keepingDmExemptionOf(previous: DetectedBlockedContent): DetectedBlockedContent =
        if (dmExemption == DmExemption.Unclear) copy(dmExemption = previous.dmExemption) else this

    /** The action required for this screen: cover its video when possible, otherwise use the app's normal action. */
    val blockAction: ContentBlockAction
        get() = if (cover != null) ContentBlockAction.CoverVideoRegion else app.getBlockAction()

    /** Layout changes keep the session; changing the app or blocking action starts a new one. */
    fun canContinueWith(next: DetectedBlockedContent): Boolean = app == next.app && blockAction == next.blockAction
}

/** Tracks a viewing session while the user is inside blocked content. */
internal class ContentSession(var content: DetectedBlockedContent, val startedAtMillis: Long) {
    val app: ResolvedBlockableApp get() = content.app

    /** Whether blocking is temporarily skipped for this screen while viewing time is still counted. */
    val blockingSuppressed: Boolean get() = content.blockingSuppressed

    /** Whether a cover has stopped this session's viewing time but screen detection must continue. */
    var isCovered: Boolean = false
        private set

    /** Prevents more than one usage record from being produced for this visit. */
    private var viewingFinished: Boolean = false

    /** Presses of the app's own action (Back) already sent to leave this visit's screen. */
    private var backPresses: Int = 0

    /**
     * Returns the global action to send for this block attempt: the app's own [action], which is Back in every app.
     * Back doesn't always leave: in a YouTube Short opened from a link it returns to that first Short, and with a
     * comment box open it only closes the keyboard or the comments. After [MAX_BACK_PRESSES] tries on a video that
     * is still on screen we go Home, which leaves the app whatever is behind the video. Home is the last try.
     */
    fun nextGlobalAction(action: ContentBlockAction.PerformGlobalAction): Int =
        if (backPresses++ < MAX_BACK_PRESSES) action.action else GLOBAL_ACTION_HOME

    /**
     * Marks the video as covered and returns the viewing period that just ended.
     * Later calls return `null` so the same viewing time cannot be saved twice.
     */
    fun cover(nowMillis: Long): FinishedViewing? {
        if (viewingFinished) return null
        isCovered = true
        return finishOnce(nowMillis)
    }

    /**
     * Ends this visit and returns its viewing period.
     * Later calls return `null` because a visit must be saved only once.
     */
    fun finish(nowMillis: Long): FinishedViewing? {
        if (viewingFinished) return null
        return finishOnce(nowMillis)
    }

    private fun finishOnce(nowMillis: Long): FinishedViewing {
        viewingFinished = true
        return FinishedViewing(app, startedAtMillis, maxOf(startedAtMillis, nowMillis))
    }

    private companion object {
        const val MAX_BACK_PRESSES = 2
    }
}

/** Completed viewing session ready to be saved to usage history. */
internal data class FinishedViewing(val app: ResolvedBlockableApp, val startedAtMillis: Long, val endedAtMillis: Long) {
    val durationMillis: Long get() = endedAtMillis - startedAtMillis
}
