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
package com.scrolless.app.core.data.database.dao

import androidx.room.Dao
import androidx.room.Query
import com.scrolless.app.core.data.database.model.UserSettingsEntity
import com.scrolless.app.core.model.BlockOption
import kotlinx.coroutines.flow.Flow

/**
 * [androidx.room.Room] DAO for [UserSettingsEntity] related operations.
 */
@Dao
abstract class UserSettingsDao : BaseDao<UserSettingsEntity> {

    @Query("SELECT * FROM user_settings WHERE id = 1")
    abstract fun observeUserSettings(): Flow<UserSettingsEntity>

    @Query("SELECT * FROM user_settings WHERE id = 1")
    abstract suspend fun getUserSettings(): UserSettingsEntity

    @Query("UPDATE user_settings SET active_block_option = :blockOption WHERE id = 1")
    abstract suspend fun setActiveBlockOption(blockOption: BlockOption)

    @Query("UPDATE user_settings SET active_block_option = :blockOption, daily_limit = :limitMillis WHERE id = 1")
    protected abstract suspend fun configureDailyLimit(blockOption: BlockOption, limitMillis: Long)

    suspend fun configureDailyLimit(limitMillis: Long) = configureDailyLimit(BlockOption.DailyLimit, limitMillis)

    @Query("UPDATE user_settings SET active_block_option = :blockOption, reel_limit = :reels WHERE id = 1")
    protected abstract suspend fun configureReelLimit(blockOption: BlockOption, reels: Int)

    suspend fun configureReelLimit(reels: Int) = configureReelLimit(BlockOption.ReelLimit, reels)

    @Query(
        """
        UPDATE user_settings
        SET active_block_option = :blockOption,
            interval_allowance = :allowanceMillis,
            interval_length = :intervalLengthMillis,
            interval_window_start_at = :windowStart,
            interval_usage = :usage
        WHERE id = 1
        """,
    )
    protected abstract suspend fun configureIntervalTimer(
        blockOption: BlockOption,
        allowanceMillis: Long,
        intervalLengthMillis: Long,
        windowStart: Long,
        usage: Long,
    )

    suspend fun configureIntervalTimer(allowanceMillis: Long, intervalLengthMillis: Long, windowStart: Long, usage: Long) =
        configureIntervalTimer(BlockOption.IntervalTimer, allowanceMillis, intervalLengthMillis, windowStart, usage)

    @Query("UPDATE user_settings SET blocked_hours = :mask WHERE id = 1")
    abstract suspend fun setBlockedHours(mask: Long)

    @Query("UPDATE user_settings SET interval_window_start_at = :windowStart, interval_usage = :usage WHERE id = 1")
    abstract suspend fun updateIntervalState(windowStart: Long, usage: Long)

    @Query("SELECT timer_overlay_enabled FROM user_settings WHERE id = 1")
    abstract fun getTimerOverlayEnabled(): Flow<Boolean>

    @Query("UPDATE user_settings SET timer_overlay_enabled = :enabled WHERE id = 1")
    abstract suspend fun setTimerOverlayEnabled(enabled: Boolean)

    @Query("SELECT timer_overlay_x FROM user_settings WHERE id = 1")
    abstract fun getTimerOverlayPositionX(): Flow<Int>

    @Query("SELECT timer_overlay_y FROM user_settings WHERE id = 1")
    abstract fun getTimerOverlayPositionY(): Flow<Int>

    @Query("UPDATE user_settings SET timer_overlay_x = :x WHERE id = 1")
    abstract suspend fun setTimerOverlayPositionX(x: Int)

    @Query("UPDATE user_settings SET timer_overlay_y = :y WHERE id = 1")
    abstract suspend fun setTimerOverlayPositionY(y: Int)

    @Query("SELECT waiting_for_accessibility FROM user_settings WHERE id = 1")
    abstract fun getWaitingForAccessibility(): Flow<Boolean>

    @Query("UPDATE user_settings SET waiting_for_accessibility = :waiting WHERE id = 1")
    abstract suspend fun setWaitingForAccessibility(waiting: Boolean)

    @Query("SELECT has_seen_accessibility_explainer FROM user_settings WHERE id = 1")
    abstract fun getHasSeenAccessibilityExplainer(): Flow<Boolean>

    @Query("UPDATE user_settings SET has_seen_accessibility_explainer = :seen WHERE id = 1")
    abstract suspend fun setHasSeenAccessibilityExplainer(seen: Boolean)

    @Query("SELECT has_seen_background_setup FROM user_settings WHERE id = 1")
    abstract fun getHasSeenBackgroundSetup(): Flow<Boolean>

    @Query("UPDATE user_settings SET has_seen_background_setup = :seen WHERE id = 1")
    abstract suspend fun setHasSeenBackgroundSetup(seen: Boolean)

    @Query("SELECT pause_until_at FROM user_settings WHERE id = 1")
    abstract fun getPauseUntil(): Flow<Long>

    @Query("UPDATE user_settings SET pause_until_at = :pauseUntil WHERE id = 1")
    abstract suspend fun setPauseUntil(pauseUntil: Long)

    @Query("SELECT first_launch_at FROM user_settings WHERE id = 1")
    abstract fun getFirstLaunchAt(): Flow<Long>

    @Query("SELECT has_seen_review_prompt FROM user_settings WHERE id = 1")
    abstract fun getHasSeenReviewPrompt(): Flow<Boolean>

    @Query("UPDATE user_settings SET has_seen_review_prompt = :seen WHERE id = 1")
    abstract suspend fun setHasSeenReviewPrompt(seen: Boolean)

    @Query("SELECT review_prompt_attempt_count FROM user_settings WHERE id = 1")
    abstract fun getReviewPromptAttemptCount(): Flow<Int>

    @Query("UPDATE user_settings SET review_prompt_attempt_count = :count WHERE id = 1")
    abstract suspend fun setReviewPromptAttemptCount(count: Int)

    @Query("SELECT review_prompt_last_attempt_at FROM user_settings WHERE id = 1")
    abstract fun getReviewPromptLastAttemptAt(): Flow<Long>

    @Query("UPDATE user_settings SET review_prompt_last_attempt_at = :timestamp WHERE id = 1")
    abstract suspend fun setReviewPromptLastAttemptAt(timestamp: Long)

    @Query("SELECT pause_duration_millis FROM user_settings WHERE id = 1")
    abstract fun getPauseDuration(): Flow<Long>

    @Query("UPDATE user_settings SET pause_duration_millis = :durationMillis WHERE id = 1")
    abstract suspend fun setPauseDuration(durationMillis: Long)

    @Query("SELECT finish_current_reel FROM user_settings WHERE id = 1")
    abstract fun getFinishCurrentReel(): Flow<Boolean>

    @Query("UPDATE user_settings SET finish_current_reel = :enabled WHERE id = 1")
    abstract suspend fun setFinishCurrentReel(enabled: Boolean)

    @Query("SELECT include_stories FROM user_settings WHERE id = 1")
    abstract fun getIncludeStories(): Flow<Boolean>

    @Query("UPDATE user_settings SET include_stories = :enabled WHERE id = 1")
    abstract suspend fun setIncludeStories(enabled: Boolean)

    @Query("SELECT except_reels_sent_by_dm FROM user_settings WHERE id = 1")
    abstract fun getAllowVideosSentByDm(): Flow<Boolean>

    @Query("UPDATE user_settings SET except_reels_sent_by_dm = :checked WHERE id = 1")
    abstract suspend fun setAllowVideosSentByDm(checked: Boolean)
}
