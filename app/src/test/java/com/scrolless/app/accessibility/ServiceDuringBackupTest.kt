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

import android.app.Application
import android.os.Looper
import android.os.Process
import android.view.accessibility.AccessibilityEvent
import com.scrolless.app.ScrollessApplication
import com.scrolless.app.core.accessibility.AccessibilityServiceConnection
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowProcess
import org.robolectric.util.ReflectionHelpers

/** During a backup, Android can run Scrolless with a plain [Application] instead of ours. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 28, 35], application = Application::class, shadows = [IndexedTestNode::class])
class ServiceDuringBackupTest {
    private val controller = Robolectric.buildService(ScrollessBlockAccessibilityService::class.java).create()
    private val service = controller.get()

    @After
    fun tearDown() {
        controller.destroy()
    }

    private fun connect() = ReflectionHelpers.callInstanceMethod<Unit>(service, "onServiceConnected")

    @Test
    fun `the service does nothing while Android backs up the app`() {
        connect()
        service.showTestWindow(YOUTUBE, viewId = "reel_player_page_container")
        @Suppress("DEPRECATION")
        val shortOpened = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        shortOpened.packageName = YOUTUBE
        service.onAccessibilityEvent(shortOpened)
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse("Scrolless says it is blocking", AccessibilityServiceConnection.isConnectedFlow.value)
        assertTrue("Scrolless pressed something", shadowOf(service).globalActionsPerformed.isEmpty())
    }

    @Test
    fun `the app closes itself when Android leaves it running after a backup`() {
        shadowOf(Looper.getMainLooper()).idleFor(4, TimeUnit.MINUTES)
        assertFalse(ShadowProcess.wasKilled(Process.myPid()))

        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.MINUTES)
        assertTrue(ShadowProcess.wasKilled(Process.myPid()))
    }

    @Test
    @Config(application = ScrollessApplication::class)
    fun `the service works after a normal start`() {
        connect()
        assertTrue("Scrolless says it is not blocking", AccessibilityServiceConnection.isConnectedFlow.value)

        shadowOf(Looper.getMainLooper()).idleFor(6, TimeUnit.MINUTES)
        assertFalse(ShadowProcess.wasKilled(Process.myPid()))
    }

    private companion object {
        const val YOUTUBE = "com.google.android.youtube"
    }
}
