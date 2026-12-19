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
package com.scrolless.app.core.data.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import com.scrolless.app.core.model.BlockOption
import com.scrolless.app.core.model.BlockedHours
import com.scrolless.app.core.model.BlockedWindow
import java.time.DayOfWeek
import java.time.LocalTime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Opens databases written the way versions 12 and 13 wrote them, and reads them back through Room
 * after the migrations, which also checks the rebuilt table matches what Room expects.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class BlockedHoursMigrationTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "migration-test.db"
    private var database: ScrollessDatabase? = null

    @After
    fun tearDown() {
        database?.close()
        context.deleteDatabase(name)
    }

    @Test
    fun `settings from version 12, before blocked hours, have none and keep everything else`() = runTest {
        writeDatabase(version = 12, blockedHoursMask = null)

        val settings = migrated().userSettingsDao().getUserSettings()

        assertEquals(BlockedHours.NONE, settings.blockedHours)
        assertEquals(BlockOption.DailyLimit, settings.activeBlockOption)
        assertEquals(1_200_000L, settings.dailyLimit)
        assertEquals(true, settings.includeStories)
        assertEquals(600_000L, settings.pauseDurationMillis)
    }

    @Test
    fun `no blocked hours in version 13 stay none`() = runTest {
        writeDatabase(version = 13, blockedHoursMask = 0L)

        assertEquals(BlockedHours.NONE, migrated().userSettingsDao().getUserSettings().blockedHours)
    }

    @Test
    fun `blocked hours from version 13 become windows on every day`() = runTest {
        // 22:00 to 07:00 and 12:00 to 13:30, every day
        writeDatabase(version = 13, blockedHoursMask = slots(44 until 48) or slots(0 until 14) or slots(24 until 27))

        val settings = migrated().userSettingsDao().getUserSettings()

        assertEquals(
            BlockedHours(listOf(window(12, 0, 13, 30, EVERY_DAY), window(22, 0, 7, 0, EVERY_DAY))),
            settings.blockedHours,
        )
        assertEquals(BlockOption.DailyLimit, settings.activeBlockOption)
    }

    @Test
    fun `the whole day from version 13 becomes one window from midnight to midnight`() = runTest {
        writeDatabase(version = 13, blockedHoursMask = slots(0 until 48))

        assertEquals(
            BlockedHours(listOf(window(0, 0, 0, 0, EVERY_DAY))),
            migrated().userSettingsDao().getUserSettings().blockedHours,
        )
    }

    private fun migrated(): ScrollessDatabase = Room.databaseBuilder(context, ScrollessDatabase::class.java, name)
        .addMigrations(ScrollessDatabase.MIGRATION_12_13, ScrollessDatabase.MIGRATION_13_14)
        .allowMainThreadQueries()
        .build()
        .also { database = it }

    /** Writes the settings row as version [version] did; [blockedHoursMask] only exists from 13. */
    private fun writeDatabase(version: Int, blockedHoursMask: Long?) {
        val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name).apply { parentFile?.mkdirs() }, null)
        val blockedHoursColumn = if (blockedHoursMask != null) ", `blocked_hours` INTEGER NOT NULL DEFAULT 0" else ""
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `user_settings` (`id` INTEGER NOT NULL, `active_block_option` TEXT NOT NULL, " +
                "`daily_limit` INTEGER NOT NULL, `interval_allowance` INTEGER NOT NULL, `interval_length` INTEGER NOT NULL, " +
                "`interval_window_start_at` INTEGER NOT NULL, `interval_usage` INTEGER NOT NULL, " +
                "`timer_overlay_enabled` INTEGER NOT NULL, `timer_overlay_x` INTEGER NOT NULL, `timer_overlay_y` INTEGER NOT NULL, " +
                "`waiting_for_accessibility` INTEGER NOT NULL, `has_seen_accessibility_explainer` INTEGER NOT NULL, " +
                "`pause_until_at` INTEGER NOT NULL, `first_launch_at` INTEGER NOT NULL DEFAULT 0, " +
                "`has_seen_review_prompt` INTEGER NOT NULL DEFAULT 0, `review_prompt_attempt_count` INTEGER NOT NULL DEFAULT 0, " +
                "`review_prompt_last_attempt_at` INTEGER NOT NULL DEFAULT 0, `pause_duration_millis` INTEGER NOT NULL DEFAULT 300000, " +
                "`include_stories` INTEGER NOT NULL DEFAULT 0, `except_reels_sent_by_dm` INTEGER NOT NULL DEFAULT 0, " +
                "`has_seen_background_setup` INTEGER NOT NULL DEFAULT 0$blockedHoursColumn, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_user_settings_id` ON `user_settings` (`id`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `session_segments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`app` TEXT NOT NULL, `durationMillis` INTEGER NOT NULL, `startDateTime` TEXT NOT NULL)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_session_segments_startDateTime` ON `session_segments` (`startDateTime`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_session_segments_app_startDateTime` ON `session_segments` (`app`, `startDateTime`)")
        db.execSQL(
            "INSERT INTO user_settings (id, active_block_option, daily_limit, interval_allowance, interval_length, " +
                "interval_window_start_at, interval_usage, timer_overlay_enabled, timer_overlay_x, timer_overlay_y, " +
                "waiting_for_accessibility, has_seen_accessibility_explainer, pause_until_at, pause_duration_millis, include_stories" +
                (if (blockedHoursMask != null) ", blocked_hours" else "") +
                ") VALUES (1, 'DailyLimit', 1200000, 0, 0, 0, 0, 1, 0, 100, 0, 1, 0, 600000, 1" +
                (if (blockedHoursMask != null) ", $blockedHoursMask" else "") + ")",
        )
        db.version = version
        db.close()
    }

    private fun slots(range: IntRange): Long = range.fold(0L) { mask, slot -> mask or (1L shl slot) }

    private fun window(startHour: Int, startMinute: Int, endHour: Int, endMinute: Int, days: Set<DayOfWeek>) =
        BlockedWindow(LocalTime.of(startHour, startMinute), LocalTime.of(endHour, endMinute), days)

    private companion object {
        val EVERY_DAY = DayOfWeek.entries.toSet()
    }
}
