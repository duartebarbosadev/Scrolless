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
package com.scrolless.app.core.accessibility

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the blocking accessibility service is currently connected in this process.
 *
 * The enabled-services setting keeps listing a service after an OEM battery manager kills its
 * process, so this in-memory state is the only reliable liveness signal. It resets to `false`
 * whenever the process restarts and becomes `true` again once the system rebinds the service.
 */
object AccessibilityServiceConnection {
    private val connected = MutableStateFlow(false)

    val isConnectedFlow: StateFlow<Boolean> = connected.asStateFlow()

    fun onConnected() {
        connected.value = true
    }

    fun onDisconnected() {
        connected.value = false
    }

    private const val PREFS_NAME = "accessibility_service_connection"
    private const val KEY_RUNNING = "running"

    /**
     * Remembers across processes whether the service is running. Turning the service off destroys it
     * normally, but a force-stop (e.g. clearing recent apps on Xiaomi) kills it first and leaves this set.
     */
    fun setRunning(context: Context, running: Boolean) {
        prefs(context).edit().putBoolean(KEY_RUNNING, running).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Whether the service was running when the app was force-stopped, which also turns the service off.
     * Always false before Android 11, which can't tell a force-stop from any other kill.
     */
    fun wasForceStopped(context: Context): Boolean {
        if (!prefs(context).getBoolean(KEY_RUNNING, false)) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val lastExit = context.getSystemService(ActivityManager::class.java)
            ?.getHistoricalProcessExitReasons(context.packageName, 0, 1)
            ?.firstOrNull()
        return lastExit?.reason == ApplicationExitInfo.REASON_USER_REQUESTED
    }
}
