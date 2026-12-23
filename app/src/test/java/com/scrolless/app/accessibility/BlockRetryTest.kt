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

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import com.scrolless.app.core.blocking.BlockingManager
import com.scrolless.app.core.model.BlockOption
import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.BlockingResult
import com.scrolless.app.core.model.BlockingSettings
import com.scrolless.app.core.repository.SessionTracker
import com.scrolless.app.core.repository.UserSettingsStore
import com.scrolless.app.ui.overlay.TimerOverlayManager
import java.lang.reflect.Proxy
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Runs the real service to check what it presses when a video does or doesn't go away after a Back. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35, 37], shadows = [IndexedTestNode::class])
class BlockRetryTest {
    private val mainLooper = shadowOf(Looper.getMainLooper())

    private val blockingManager = AlwaysBlockingManager()

    // The service is never created, since that needs Hilt; the test sets the injected fields itself.
    private val service = Robolectric.buildService(ScrollessBlockAccessibilityService::class.java).get().also {
        it.sessionTracker = FakeSessionTracker
        it.blockingManager = blockingManager
        it.timerOverlayManager = TimerOverlayManager(unusedSettings())
    }
    private val pressed get() = shadowOf(service).globalActionsPerformed

    @Test
    fun `a video that stays on screen gets two backs and one home`() {
        openShort()

        mainLooper.idleFor(Duration.ofSeconds(70))

        assertEquals(listOf(GLOBAL_ACTION_BACK, GLOBAL_ACTION_BACK, GLOBAL_ACTION_HOME), pressed)
    }

    @Test
    fun `a video that left without an event does not get a second back`() {
        openShort()
        assertEquals(listOf(GLOBAL_ACTION_BACK), pressed)

        service.showTestWindow(YOUTUBE, viewId = "results")
        mainLooper.idleFor(Duration.ofSeconds(70))

        assertEquals(listOf(GLOBAL_ACTION_BACK), pressed)
    }

    @Test
    fun `no back is pressed while another app in split screen has focus`() {
        openShort()

        // The user moves to Chrome in the other half of the screen, with the Short still playing in this half.
        service.showTestWindows(
            service.testWindow(YOUTUBE, viewId = "reel_player_page_container", focused = false),
            service.testWindow(CHROME, windowId = 2),
        )
        mainLooper.idleFor(Duration.ofSeconds(70))
        assertEquals(listOf(GLOBAL_ACTION_BACK), pressed)

        // Back on the Short, the presses carry on where they stopped.
        service.showTestWindows(
            service.testWindow(YOUTUBE, viewId = "reel_player_page_container"),
            service.testWindow(CHROME, windowId = 2, focused = false),
        )
        mainLooper.idleFor(Duration.ofSeconds(70))
        assertEquals(listOf(GLOBAL_ACTION_BACK, GLOBAL_ACTION_BACK, GLOBAL_ACTION_HOME), pressed)
    }

    @Test
    fun `no back is pressed when the video's app is in front only while the other app changes pages`() {
        blockingManager.blocksOnEnter = false
        openShort()
        val settingsInFront = arrayOf(
            service.testWindow(YOUTUBE, viewId = "reel_player_page_container", focused = false),
            service.testWindow(SETTINGS, windowId = 2),
        )
        service.showTestWindows(*settingsInFront)

        // The time runs out while the user is in Settings, so the first Back closes a page there.
        mainLooper.idleFor(Duration.ofSeconds(1))
        assertEquals(listOf(GLOBAL_ACTION_BACK), pressed)

        // The next page is slow to show, and until it does Android says YouTube is in front.
        service.showTestWindow(YOUTUBE, viewId = "reel_player_page_container")
        mainLooper.idleFor(Duration.ofMillis(1_600))
        service.showTestWindows(*settingsInFront)
        mainLooper.idleFor(Duration.ofSeconds(70))

        assertEquals(listOf(GLOBAL_ACTION_BACK), pressed)
    }

    @Test
    fun `a sheet of the same app in front still gets the presses`() {
        openShort()

        service.showTestWindows(
            service.testWindow(YOUTUBE, viewId = "reel_player_page_container", focused = false),
            service.testWindow(YOUTUBE, viewId = "comments_sheet", windowId = 2),
        )
        mainLooper.idleFor(Duration.ofSeconds(70))

        assertEquals(listOf(GLOBAL_ACTION_BACK, GLOBAL_ACTION_BACK, GLOBAL_ACTION_HOME), pressed)
    }

    @Test
    fun `blocks asked for at once wait for the retry instead of pressing together`() {
        openShort()

        // Settings loading when Scrolless starts each ask to block the video that's already open.
        repeat(3) { ReflectionHelpers.callInstanceMethod<Unit>(service, "reconsiderVisibleContent") }
        mainLooper.idle()

        assertEquals(listOf(GLOBAL_ACTION_BACK), pressed)
    }

    private fun openShort() {
        service.showTestWindow(YOUTUBE, viewId = "reel_player_page_container")
        @Suppress("DEPRECATION")
        val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        event.packageName = YOUTUBE
        service.onAccessibilityEvent(event)
        mainLooper.idle()
    }

    /** Settings the timer needs only once it is on screen, which these tests never do. */
    private fun unusedSettings() = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(UserSettingsStore::class.java)) { _, method, _ ->
        error("Unexpected call to ${method.name}")
    } as UserSettingsStore

    private object FakeSessionTracker : SessionTracker {
        override suspend fun getDailyUsage(): Long = 0L
        override suspend fun addToDailyUsage(sessionTime: Long, app: BlockableApp) = Unit
        override fun onAppOpen(app: BlockableApp) = Unit
        override fun onAppClose() = Unit
    }

    private class AlwaysBlockingManager : BlockingManager {
        /** False when the time runs out only after the video opened. */
        var blocksOnEnter = true

        override suspend fun init(option: BlockOption, settings: BlockingSettings) = Unit
        override suspend fun onEnterBlockedContent(dailyUsageMillis: Long): Boolean = blocksOnEnter
        override suspend fun shouldBlockContent(): Boolean = true
        override suspend fun onPeriodicCheck(elapsedTime: Long): BlockingResult = BlockingResult.BlockNow
        override suspend fun onExitBlockedContent(sessionStartMillis: Long, sessionEndMillis: Long) = Unit
    }

    private companion object {
        const val YOUTUBE = "com.google.android.youtube"
        const val CHROME = "com.android.chrome"
        const val SETTINGS = "com.android.settings"
    }
}
