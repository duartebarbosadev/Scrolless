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

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.scrolless.app.core.data.database.dao.SessionSegmentDao
import com.scrolless.app.core.data.database.dao.UserSettingsDao
import com.scrolless.app.core.data.database.model.SessionSegmentEntity
import com.scrolless.app.core.data.database.model.UserSettingsEntity
import com.scrolless.app.core.model.BlockedHours
import com.scrolless.app.core.model.BlockedWindow
import java.time.DayOfWeek
import java.time.LocalTime

/**
 * The [RoomDatabase]
 */
@Database(
    entities = [
        UserSettingsEntity::class,
        SessionSegmentEntity::class,
    ],
    version = 14,
    exportSchema = false,
)
@TypeConverters(
    LocalDateTypeConverters::class,
    BlockableAppTypeConverters::class,
    LocalDateTimeTypeConverters::class,
    BlockedHoursTypeConverters::class,
)
abstract class ScrollessDatabase : RoomDatabase() {
    abstract fun userSettingsDao(): UserSettingsDao

    abstract fun sessionSegmentDao(): SessionSegmentDao

    companion object {
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_settings ADD COLUMN reels_daily_usage INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_settings ADD COLUMN shorts_daily_usage INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_settings ADD COLUMN tiktok_daily_usage INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_settings ADD COLUMN first_launch_at INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_settings ADD COLUMN has_seen_review_prompt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_settings ADD COLUMN review_prompt_attempt_count INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_settings ADD COLUMN review_prompt_last_attempt_at INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    UPDATE user_settings
                    SET first_launch_at = CAST(strftime('%s','now') AS INTEGER) * 1000
                    WHERE first_launch_at = 0
                    """.trimIndent(),
                )
            }
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS session_segments (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        app TEXT NOT NULL,
                        durationMillis INTEGER NOT NULL,
                        startDateTime TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS index_session_segments_startDateTime 
                    ON session_segments (startDateTime)
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS index_session_segments_app_startDateTime 
                    ON session_segments (app, startDateTime)
                    """.trimIndent(),
                )
            }
        }
        // Remove legacy usage columns.
        // SQLite on Android does not support dropping columns directly, so rebuild user_settings.
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Preserve per-app daily counters as migrated session rows.
                db.execSQL(
                    """
                        INSERT INTO session_segments (app, durationMillis, startDateTime)
                        SELECT 'REELS', reels_daily_usage, last_reset_day || 'T00:00:00'
                        FROM user_settings
                        WHERE reels_daily_usage > 0 AND last_reset_day IS NOT NULL
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                        INSERT INTO session_segments (app, durationMillis, startDateTime)
                        SELECT 'SHORTS', shorts_daily_usage, last_reset_day || 'T00:00:00'
                        FROM user_settings
                        WHERE shorts_daily_usage > 0 AND last_reset_day IS NOT NULL
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                        INSERT INTO session_segments (app, durationMillis, startDateTime)
                        SELECT 'TIKTOK', tiktok_daily_usage, last_reset_day || 'T00:00:00'
                        FROM user_settings
                        WHERE tiktok_daily_usage > 0 AND last_reset_day IS NOT NULL
                    """.trimIndent(),
                )

                // Preserve any residual total usage not represented by the per-app counters.
                db.execSQL(
                    """
                        INSERT INTO session_segments (app, durationMillis, startDateTime)
                        SELECT
                            'REELS',
                            CASE
                                WHEN total_daily_usage - (reels_daily_usage + shorts_daily_usage + tiktok_daily_usage) > 0
                                    THEN total_daily_usage - (reels_daily_usage + shorts_daily_usage + tiktok_daily_usage)
                                ELSE 0
                            END,
                            last_reset_day || 'T00:00:00'
                        FROM user_settings
                        WHERE total_daily_usage - (reels_daily_usage + shorts_daily_usage + tiktok_daily_usage) > 0
                            AND last_reset_day IS NOT NULL
                    """.trimIndent(),
                )

                // Rebuild user_settings without the removed daily-usage columns, then copy forward
                //  the settings we still keep in v6 before swapping the new table into place.
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS user_settings_new (
                        id INTEGER NOT NULL,
                        active_block_option TEXT NOT NULL,
                        time_limit INTEGER NOT NULL,
                        interval_length INTEGER NOT NULL,
                        interval_window_start_at INTEGER NOT NULL,
                        interval_usage INTEGER NOT NULL,
                        timer_overlay_enabled INTEGER NOT NULL,
                        timer_overlay_x INTEGER NOT NULL,
                        timer_overlay_y INTEGER NOT NULL,
                        waiting_for_accessibility INTEGER NOT NULL,
                        has_seen_accessibility_explainer INTEGER NOT NULL,
                        pause_until_at INTEGER NOT NULL,
                        first_launch_at INTEGER NOT NULL DEFAULT 0,
                        has_seen_review_prompt INTEGER NOT NULL DEFAULT 0,
                        review_prompt_attempt_count INTEGER NOT NULL DEFAULT 0,
                        review_prompt_last_attempt_at INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(id)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO user_settings_new (
                        id,
                        active_block_option,
                        time_limit,
                        interval_length,
                        interval_window_start_at,
                        interval_usage,
                        timer_overlay_enabled,
                        timer_overlay_x,
                        timer_overlay_y,
                        waiting_for_accessibility,
                        has_seen_accessibility_explainer,
                        pause_until_at,
                        first_launch_at,
                        has_seen_review_prompt,
                        review_prompt_attempt_count,
                        review_prompt_last_attempt_at
                    )
                    SELECT
                        id,
                        active_block_option,
                        time_limit,
                        interval_length,
                        interval_window_start_at,
                        interval_usage,
                        timer_overlay_enabled,
                        timer_overlay_x,
                        timer_overlay_y,
                        waiting_for_accessibility,
                        has_seen_accessibility_explainer,
                        pause_until_at,
                        COALESCE(first_launch_at, 0),
                        COALESCE(has_seen_review_prompt, 0),
                        COALESCE(review_prompt_attempt_count, 0),
                        COALESCE(review_prompt_last_attempt_at, 0)
                    FROM user_settings
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE user_settings")
                db.execSQL("ALTER TABLE user_settings_new RENAME TO user_settings")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_user_settings_id ON user_settings (id)")
            }
        }
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_settings ADD COLUMN pause_duration_millis INTEGER NOT NULL DEFAULT 300000")
            }
        }
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_settings ADD COLUMN except_reels_sent_by_dm INTEGER NOT NULL DEFAULT 0")
            }
        }
        // Repair first_launch_at values overwritten by the cold-start settings race. When session history
        // exists, the earliest local session is our best persisted lower bound for the install/start date.
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    UPDATE user_settings
                    SET first_launch_at = (
                        SELECT CAST(strftime('%s', replace(substr(MIN(startDateTime), 1, 19), 'T', ' '), 'utc') AS INTEGER) * 1000
                        FROM session_segments
                    )
                    WHERE EXISTS (SELECT 1 FROM session_segments)
                        AND (
                            first_launch_at = 0
                            OR first_launch_at > (
                                SELECT CAST(strftime('%s', replace(substr(MIN(startDateTime), 1, 19), 'T', ' '), 'utc') AS INTEGER) * 1000
                                FROM session_segments
                            )
                        )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    UPDATE user_settings
                    SET first_launch_at = CAST(strftime('%s','now') AS INTEGER) * 1000
                    WHERE first_launch_at = 0
                    """.trimIndent(),
                )
            }
        }

        /**
         * Gives the daily limit and the interval allowance their own columns.
         *
         * Version 9 kept whichever mode was active in `time_limit`, so its value seeds both new
         * columns. From here on each mode keeps its own setting.
         */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_settings RENAME TO user_settings_old")
                db.execSQL(
                    """
                    CREATE TABLE user_settings (
                        id INTEGER NOT NULL,
                        active_block_option TEXT NOT NULL,
                        daily_limit INTEGER NOT NULL,
                        interval_allowance INTEGER NOT NULL,
                        interval_length INTEGER NOT NULL,
                        interval_window_start_at INTEGER NOT NULL,
                        interval_usage INTEGER NOT NULL,
                        timer_overlay_enabled INTEGER NOT NULL,
                        timer_overlay_x INTEGER NOT NULL,
                        timer_overlay_y INTEGER NOT NULL,
                        waiting_for_accessibility INTEGER NOT NULL,
                        has_seen_accessibility_explainer INTEGER NOT NULL,
                        pause_until_at INTEGER NOT NULL,
                        first_launch_at INTEGER NOT NULL DEFAULT 0,
                        has_seen_review_prompt INTEGER NOT NULL DEFAULT 0,
                        review_prompt_attempt_count INTEGER NOT NULL DEFAULT 0,
                        review_prompt_last_attempt_at INTEGER NOT NULL DEFAULT 0,
                        pause_duration_millis INTEGER NOT NULL DEFAULT 300000,
                        except_reels_sent_by_dm INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(id)
                    )
                    """.trimIndent(),
                )
                // The selected columns must stay in the same order as the table created above.
                db.execSQL(
                    """
                    INSERT INTO user_settings
                    SELECT id, active_block_option, time_limit, time_limit, interval_length,
                           interval_window_start_at, interval_usage, timer_overlay_enabled,
                           timer_overlay_x, timer_overlay_y, waiting_for_accessibility,
                           has_seen_accessibility_explainer, pause_until_at, first_launch_at,
                           has_seen_review_prompt, review_prompt_attempt_count,
                           review_prompt_last_attempt_at, pause_duration_millis,
                           except_reels_sent_by_dm
                    FROM user_settings_old
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE user_settings_old")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_user_settings_id ON user_settings (id)")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_settings ADD COLUMN include_stories INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_settings ADD COLUMN has_seen_background_setup INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_settings ADD COLUMN blocked_hours INTEGER NOT NULL DEFAULT 0")
            }
        }

        // Blocked hours move from one mask shared by every day to windows with their own days, stored
        // as text. SQLite on Android can't drop the old column, so rebuild user_settings without it.
        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val mask = db.query("SELECT blocked_hours FROM user_settings WHERE id = 1").use { cursor ->
                    if (cursor.moveToFirst()) cursor.getLong(0) else 0L
                }
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS user_settings_new (
                        `id` INTEGER NOT NULL,
                        `active_block_option` TEXT NOT NULL,
                        `daily_limit` INTEGER NOT NULL,
                        `interval_allowance` INTEGER NOT NULL,
                        `interval_length` INTEGER NOT NULL,
                        `interval_window_start_at` INTEGER NOT NULL,
                        `interval_usage` INTEGER NOT NULL,
                        `timer_overlay_enabled` INTEGER NOT NULL,
                        `timer_overlay_x` INTEGER NOT NULL,
                        `timer_overlay_y` INTEGER NOT NULL,
                        `waiting_for_accessibility` INTEGER NOT NULL,
                        `has_seen_accessibility_explainer` INTEGER NOT NULL,
                        `pause_until_at` INTEGER NOT NULL,
                        `first_launch_at` INTEGER NOT NULL DEFAULT 0,
                        `has_seen_review_prompt` INTEGER NOT NULL DEFAULT 0,
                        `review_prompt_attempt_count` INTEGER NOT NULL DEFAULT 0,
                        `review_prompt_last_attempt_at` INTEGER NOT NULL DEFAULT 0,
                        `pause_duration_millis` INTEGER NOT NULL DEFAULT 300000,
                        `include_stories` INTEGER NOT NULL DEFAULT 0,
                        `except_reels_sent_by_dm` INTEGER NOT NULL DEFAULT 0,
                        `has_seen_background_setup` INTEGER NOT NULL DEFAULT 0,
                        `blocked_hours_windows` TEXT NOT NULL DEFAULT '',
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO user_settings_new (
                        id,
                        active_block_option,
                        daily_limit,
                        interval_allowance,
                        interval_length,
                        interval_window_start_at,
                        interval_usage,
                        timer_overlay_enabled,
                        timer_overlay_x,
                        timer_overlay_y,
                        waiting_for_accessibility,
                        has_seen_accessibility_explainer,
                        pause_until_at,
                        first_launch_at,
                        has_seen_review_prompt,
                        review_prompt_attempt_count,
                        review_prompt_last_attempt_at,
                        pause_duration_millis,
                        include_stories,
                        except_reels_sent_by_dm,
                        has_seen_background_setup
                    )
                    SELECT
                        id,
                        active_block_option,
                        daily_limit,
                        interval_allowance,
                        interval_length,
                        interval_window_start_at,
                        interval_usage,
                        timer_overlay_enabled,
                        timer_overlay_x,
                        timer_overlay_y,
                        waiting_for_accessibility,
                        has_seen_accessibility_explainer,
                        pause_until_at,
                        first_launch_at,
                        has_seen_review_prompt,
                        review_prompt_attempt_count,
                        review_prompt_last_attempt_at,
                        pause_duration_millis,
                        include_stories,
                        except_reels_sent_by_dm,
                        has_seen_background_setup
                    FROM user_settings
                    """.trimIndent(),
                )
                db.execSQL(
                    "UPDATE user_settings_new SET blocked_hours_windows = ? WHERE id = 1",
                    arrayOf(blockedHoursOfMask(mask).toStoredText()),
                )
                db.execSQL("DROP TABLE user_settings")
                db.execSQL("ALTER TABLE user_settings_new RENAME TO user_settings")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_user_settings_id ON user_settings (id)")
            }
        }
    }
}

/**
 * The windows a version 13 `blocked_hours` mask stood for. Bit `n`, below 48, blocked the half hour
 * that starts `n * 30` minutes after midnight, every day. Bits 48 to 54 skipped Monday to Sunday; no
 * release set them, but builds of the weekday change did. Neighbouring half hours become one window,
 * across midnight too, and the whole day becomes two windows, since a window can't end where it starts.
 */
internal fun blockedHoursOfMask(mask: Long): BlockedHours {
    fun isBlocked(slot: Int) = mask and (1L shl slot.mod(LEGACY_SLOTS)) != 0L
    fun timeOf(slot: Int): LocalTime = LocalTime.MIDNIGHT.plusMinutes(slot.mod(LEGACY_SLOTS) * 30L)

    val slots = 0 until LEGACY_SLOTS
    if (slots.none(::isBlocked)) return BlockedHours.NONE
    val days = DayOfWeek.entries.filterTo(mutableSetOf()) { mask and (1L shl (LEGACY_SLOTS + it.ordinal)) == 0L }
        .ifEmpty { DayOfWeek.entries.toSet() }
    if (slots.all(::isBlocked)) {
        return BlockedHours(
            listOf(BlockedWindow(LocalTime.MIDNIGHT, LocalTime.NOON, days), BlockedWindow(LocalTime.NOON, LocalTime.MIDNIGHT, days)),
        )
    }
    return BlockedHours(
        slots.filter { isBlocked(it) && !isBlocked(it - 1) }.map { start ->
            var end = start
            while (isBlocked(end)) end++
            BlockedWindow(timeOf(start), timeOf(end), days)
        },
    )
}

private const val LEGACY_SLOTS = 48
