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
package com.scrolless.app.data

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import com.scrolless.app.core.data.database.ScrollessDatabase
import com.scrolless.app.core.data.database.model.UserSettingsEntity
import com.scrolless.app.core.model.BlockOption
import com.scrolless.app.core.model.BlockedHours
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class ReelCounterMigrationTest {

    private val context = RuntimeEnvironment.getApplication()

    private fun openDatabase() = Room.databaseBuilder(context, ScrollessDatabase::class.java, "reel-counter-migration.db")
        .addMigrations(ScrollessDatabase.MIGRATION_13_14, ScrollessDatabase.MIGRATION_14_15, ScrollessDatabase.MIGRATION_15_16)
        .allowMainThreadQueries()
        .build()

    @Test
    fun `upgrading from 13 keeps settings and history and starts with no reels or reel limit`() = runBlocking {
        val nights = BlockedHours.range(LocalTime.of(22, 0), LocalTime.of(7, 0))
        openDatabase().apply {
            userSettingsDao().insert(
                UserSettingsEntity(activeBlockOption = BlockOption.DailyLimit, dailyLimit = 90_000L, blockedHours = nights.mask),
            )
            val db = openHelper.writableDatabase
            db.execSQL(
                "INSERT INTO session_segments (app, durationMillis, startDateTime, reelCount) " +
                    "VALUES ('REELS', 5000, '2026-01-02T10:00:00', 0)",
            )
            db.dropColumn("session_segments", "reelCount")
            db.dropColumn("user_settings", "reel_limit")
            db.dropColumn("user_settings", "finish_current_reel")
            db.execSQL("DROP TABLE reel_counts")
            db.version = 13
            close()
        }

        val upgraded = openDatabase()
        val settings = upgraded.userSettingsDao().getUserSettings()
        val today = LocalDate.of(2026, 1, 2)
        val counts = upgraded.reelCountDao().observeRange(today, today).first()
        val segments = upgraded.openHelper.writableDatabase.query("SELECT durationMillis, reelCount FROM session_segments").use {
            assertTrue(it.moveToFirst())
            it.getLong(0) to it.getInt(1)
        }
        upgraded.close()

        assertEquals(BlockOption.DailyLimit, settings.activeBlockOption)
        assertEquals(90_000L, settings.dailyLimit)
        assertEquals(nights.mask, settings.blockedHours)
        assertEquals(0, settings.reelLimit)
        assertTrue(settings.finishCurrentReel)
        assertEquals(5_000L to 0, segments)
        assertTrue(counts.isEmpty())
    }

    /** Rebuilds [table] without [column], to recreate an older schema. SQLite can't drop columns here. */
    private fun SupportSQLiteDatabase.dropColumn(table: String, column: String) {
        fun sql(type: String) = query("SELECT sql FROM sqlite_master WHERE type = '$type' AND tbl_name = '$table' AND sql IS NOT NULL")
            .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }

        val indices = sql("index")
        val create = sql("table").single().replace(Regex(""",\s*`$column`[^,)]*(?=[,)])"""), "")
        val columns = query("PRAGMA table_info(`$table`)")
            .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(1)) } }
            .filterNot { it == column }
            .joinToString { "`$it`" }
        execSQL("ALTER TABLE `$table` RENAME TO `${table}_old`")
        execSQL(create)
        execSQL("INSERT INTO `$table` ($columns) SELECT $columns FROM `${table}_old`")
        execSQL("DROP TABLE `${table}_old`")
        indices.forEach(::execSQL)
    }
}
