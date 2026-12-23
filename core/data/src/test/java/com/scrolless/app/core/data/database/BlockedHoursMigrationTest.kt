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
import com.scrolless.app.core.data.database.model.UserSettingsEntity
import com.scrolless.app.core.model.BlockOption
import com.scrolless.app.core.model.BlockedHours
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Opens a database written the way version 12 wrote it and reads it back through Room after the
 * migration, which also checks the migrated table matches what Room expects.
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
    fun `settings from version 12 keep everything else and have no blocked hours`() = runTest {
        writeVersion12Database()

        val expected = UserSettingsEntity(
            activeBlockOption = BlockOption.DailyLimit,
            dailyLimit = 1_200_000L,
            intervalAllowance = 900_000L,
            intervalLength = 5_400_000L,
            intervalWindowStartAt = 1_700_000_000_000L,
            intervalUsage = 22_902L,
            timerOverlayEnabled = false,
            timerOverlayX = 125,
            timerOverlayY = 5,
            waitingForAccessibility = true,
            hasSeenAccessibilityExplainer = true,
            pauseUntilAt = 1_700_000_000_001L,
            firstLaunchAt = 1_700_000_000_002L,
            hasSeenReviewPrompt = true,
            reviewPromptAttemptCount = 2,
            reviewPromptLastAttemptAt = 1_700_000_000_003L,
            pauseDurationMillis = 600_000L,
            includeStories = true,
            allowVideosSentByDm = true,
            hasSeenBackgroundSetup = true,
            blockedHours = BlockedHours.NONE,
        )
        assertEquals(expected, migrated().userSettingsDao().getUserSettings())
    }

    private fun migrated(): ScrollessDatabase = Room.databaseBuilder(context, ScrollessDatabase::class.java, name)
        .addMigrations(ScrollessDatabase.MIGRATION_12_13)
        .allowMainThreadQueries()
        .build()
        .also { database = it }

    private fun writeVersion12Database() {
        val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name).apply { parentFile?.mkdirs() }, null)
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
                "`has_seen_background_setup` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`))",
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
                "waiting_for_accessibility, has_seen_accessibility_explainer, pause_until_at, first_launch_at, " +
                "has_seen_review_prompt, review_prompt_attempt_count, review_prompt_last_attempt_at, pause_duration_millis, " +
                "include_stories, except_reels_sent_by_dm, has_seen_background_setup) " +
                "VALUES (1, 'DailyLimit', 1200000, 900000, 5400000, 1700000000000, 22902, 0, 125, 5, 1, 1, 1700000000001, " +
                "1700000000002, 1, 2, 1700000000003, 600000, 1, 1, 1)",
        )
        db.version = 12
        db.close()
    }
}
