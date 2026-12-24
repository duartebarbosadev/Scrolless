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
package com.scrolless.app.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundRestrictionOemTest {

    @Test
    fun `xiaomi family maps to xiaomi`() {
        assertEquals(BackgroundRestrictionOem.Xiaomi, BackgroundRestrictionOem.from("Xiaomi", "POCO"))
        assertEquals(BackgroundRestrictionOem.Xiaomi, BackgroundRestrictionOem.from("Xiaomi", "Redmi"))
        assertEquals(BackgroundRestrictionOem.Xiaomi, BackgroundRestrictionOem.from(null, "poco"))
    }

    @Test
    fun `other aggressive oems are detected`() {
        assertEquals(BackgroundRestrictionOem.Huawei, BackgroundRestrictionOem.from("HUAWEI", "HUAWEI"))
        assertEquals(BackgroundRestrictionOem.Honor, BackgroundRestrictionOem.from("HONOR", "HONOR"))
        assertEquals(BackgroundRestrictionOem.Oppo, BackgroundRestrictionOem.from("realme", "realme"))
        assertEquals(BackgroundRestrictionOem.OnePlus, BackgroundRestrictionOem.from("OnePlus", "OnePlus"))
        assertEquals(BackgroundRestrictionOem.Vivo, BackgroundRestrictionOem.from("vivo", "iQOO"))
        assertEquals(BackgroundRestrictionOem.Samsung, BackgroundRestrictionOem.from("samsung", "samsung"))
    }

    @Test
    fun `stock devices need no oem guidance`() {
        assertNull(BackgroundRestrictionOem.from("Google", "google"))
        assertNull(BackgroundRestrictionOem.from(null, null))
    }

    @Test
    fun `stock devices only need the battery exemption`() {
        val oem: BackgroundRestrictionOem? = null
        assertTrue(oem.hasPendingBackgroundSteps(isIgnoringBatteryOptimizations = false, isAutostartAllowed = null))
        assertFalse(oem.hasPendingBackgroundSteps(isIgnoringBatteryOptimizations = true, isAutostartAllowed = null))
    }

    @Test
    fun `samsung is done once exempt from battery optimization`() {
        val samsung = BackgroundRestrictionOem.Samsung
        assertTrue(samsung.hasPendingBackgroundSteps(isIgnoringBatteryOptimizations = false, isAutostartAllowed = null))
        assertFalse(samsung.hasPendingBackgroundSteps(isIgnoringBatteryOptimizations = true, isAutostartAllowed = null))
    }

    @Test
    fun `xiaomi is done once autostart is known to be allowed`() {
        val xiaomi = BackgroundRestrictionOem.Xiaomi
        assertFalse(xiaomi.hasPendingBackgroundSteps(isIgnoringBatteryOptimizations = true, isAutostartAllowed = true))
        assertTrue(xiaomi.hasPendingBackgroundSteps(isIgnoringBatteryOptimizations = true, isAutostartAllowed = false))
        assertTrue(xiaomi.hasPendingBackgroundSteps(isIgnoringBatteryOptimizations = false, isAutostartAllowed = true))
    }

    @Test
    fun `oems with an unreadable autostart manager stay pending after the battery exemption`() {
        val xiaomi = BackgroundRestrictionOem.Xiaomi
        assertTrue(xiaomi.hasPendingBackgroundSteps(isIgnoringBatteryOptimizations = false, isAutostartAllowed = null))
        assertTrue(xiaomi.hasPendingBackgroundSteps(isIgnoringBatteryOptimizations = true, isAutostartAllowed = null))
    }

    @Test
    fun `only xiaomi and oneplus get the recent apps lock tip`() {
        assertEquals(
            listOf(BackgroundRestrictionOem.Xiaomi, BackgroundRestrictionOem.OnePlus),
            BackgroundRestrictionOem.entries.filter { it.needsRecentAppsLock },
        )
    }
}
