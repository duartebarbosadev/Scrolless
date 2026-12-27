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
import android.view.accessibility.AccessibilityEvent
import com.scrolless.app.core.accessibility.AccessibilityServiceConnection
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** During a backup, Android can run Scrolless with a plain [Application] instead of ours. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], application = Application::class)
class ServiceDuringBackupTest {
    @Test
    fun `the service does nothing while Android backs up the app`() {
        val controller = Robolectric.buildService(ScrollessBlockAccessibilityService::class.java).create()
        val service = controller.get()

        ReflectionHelpers.callInstanceMethod<Unit>(service, "onServiceConnected")
        @Suppress("DEPRECATION")
        service.onAccessibilityEvent(AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED))

        assertFalse("Scrolless says it is blocking", AccessibilityServiceConnection.isConnectedFlow.value)
        controller.destroy()
    }
}
