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
package com.scrolless.app.ui

import android.app.Application
import android.os.Looper
import android.os.Process
import android.view.ViewGroup
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowProcess

/** During a backup, Android can open Scrolless with a plain [Application] instead of ours. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], application = Application::class)
class OpenDuringBackupTest {
    @Test
    fun `opening Scrolless during a backup shows nothing instead of crashing`() {
        Robolectric.buildActivity(MainActivity::class.java).use { controller ->
            val screen = controller.setup().get().findViewById<ViewGroup>(android.R.id.content)
            assertEquals(0, screen.childCount)
        }
    }

    @Test
    fun `a slow backup is not waited for`() {
        Robolectric.buildActivity(MainActivity::class.java).use { controller ->
            controller.setup()
            shadowOf(Looper.getMainLooper()).idleFor(9, TimeUnit.SECONDS)
            assertFalse(ShadowProcess.wasKilled(Process.myPid()))

            shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
            assertTrue(ShadowProcess.wasKilled(Process.myPid()))
        }
    }
}
