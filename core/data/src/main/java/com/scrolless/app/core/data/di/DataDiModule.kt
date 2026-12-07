/*
 * Copyright 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * 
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
package com.scrolless.app.core.data.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.scrolless.app.core.blocking.time.SystemTimeProvider
import com.scrolless.app.core.blocking.time.TimeProvider
import com.scrolless.app.core.data.database.ScrollessDatabase
import com.scrolless.app.core.data.database.dao.ReelCountDao
import com.scrolless.app.core.data.database.dao.SessionSegmentDao
import com.scrolless.app.core.data.database.dao.UserSettingsDao
import com.scrolless.app.core.data.repository.BlockingConfigRepositoryImpl
import com.scrolless.app.core.data.repository.ReelCountStoreImpl
import com.scrolless.app.core.data.repository.SessionSegmentStoreImpl
import com.scrolless.app.core.data.repository.SessionTrackerImpl
import com.scrolless.app.core.data.repository.UserSettingsStoreImpl
import com.scrolless.app.core.repository.BlockingConfigRepository
import com.scrolless.app.core.repository.ReelCountStore
import com.scrolless.app.core.repository.SessionSegmentStore
import com.scrolless.app.core.repository.SessionTracker
import com.scrolless.app.core.repository.UserSettingsStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataDiModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): ScrollessDatabase =
        Room.databaseBuilder(context, ScrollessDatabase::class.java, "data.db").addMigrations(
                ScrollessDatabase.MIGRATION_2_3,
                ScrollessDatabase.MIGRATION_3_4,
                ScrollessDatabase.MIGRATION_4_5,
                ScrollessDatabase.MIGRATION_5_6,
                ScrollessDatabase.MIGRATION_6_7,
                ScrollessDatabase.MIGRATION_7_8,
                ScrollessDatabase.MIGRATION_8_9,
                ScrollessDatabase.MIGRATION_9_10,
                ScrollessDatabase.MIGRATION_10_11,
                ScrollessDatabase.MIGRATION_11_12,
                ScrollessDatabase.MIGRATION_12_13,
                ScrollessDatabase.MIGRATION_13_14,
                ScrollessDatabase.MIGRATION_14_15,
                ScrollessDatabase.MIGRATION_15_16,
            ).fallbackToDestructiveMigration(true) // Not recommended but for now it shouldn't matter
            .fallbackToDestructiveMigrationOnDowngrade(true).addCallback(
                object : RoomDatabase.Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        // Insert default user settings row
                        db.execSQL(
                            """
                        INSERT INTO user_settings (id, active_block_option, daily_limit,
                                                   interval_allowance, interval_length,
                                                   interval_window_start_at, interval_usage,
                                                   timer_overlay_enabled,
                                                   timer_overlay_x, timer_overlay_y, waiting_for_accessibility,
                                                   has_seen_accessibility_explainer, pause_until_at,
                                                   first_launch_at, has_seen_review_prompt,
                                                   review_prompt_attempt_count, review_prompt_last_attempt_at,
                                                   pause_duration_millis, except_reels_sent_by_dm)
                        VALUES (1, 'NothingSelected', 0, 0, 0, 0, 0, 1, 0, 100, 0, 0, 0,
                                CAST(strftime('%s','now') AS INTEGER) * 1000, 0, 0, 0, 300000, 0)
                        """,
                        )
                    }
                },
            ).build()

    @Provides
    @Singleton
    fun provideUserSettingsDao(database: ScrollessDatabase): UserSettingsDao = database.userSettingsDao()

    @Provides
    @Singleton
    fun provideUserSettingsStore(userSettingsDao: UserSettingsDao): UserSettingsStore =
        UserSettingsStoreImpl(userSettingsDao = userSettingsDao)

    @Provides
    @Singleton
    fun provideBlockingConfigRepository(userSettingsDao: UserSettingsDao, timeProvider: TimeProvider): BlockingConfigRepository =
        BlockingConfigRepositoryImpl(userSettingsDao = userSettingsDao, timeProvider = timeProvider)

    @Provides
    @Singleton
    fun provideSessionSegmentDao(database: ScrollessDatabase): SessionSegmentDao = database.sessionSegmentDao()

    @Provides
    @Singleton
    fun provideSessionSegmentStore(timeProvider: TimeProvider, sessionSegmentDao: SessionSegmentDao): SessionSegmentStore =
        SessionSegmentStoreImpl(timeProvider = timeProvider, sessionSegmentDao = sessionSegmentDao)

    @Provides
    @Singleton
    fun provideReelCountDao(database: ScrollessDatabase): ReelCountDao = database.reelCountDao()

    @Provides
    @Singleton
    fun provideReelCountStore(timeProvider: TimeProvider, reelCountDao: ReelCountDao): ReelCountStore =
        ReelCountStoreImpl(timeProvider = timeProvider, reelCountDao = reelCountDao)

    @Provides
    @Singleton
    fun provideSessionTracker(timeProvider: TimeProvider, sessionSegmentStore : SessionSegmentStore): SessionTracker = SessionTrackerImpl(
        sessionSegmentStore = sessionSegmentStore,
        timeProvider = timeProvider,
    )

    @Provides
    @Singleton
    fun provideTimeProvider(): TimeProvider = SystemTimeProvider
}
