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

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scrolless.app.core.accessibility.AccessibilityServiceConnection
import com.scrolless.app.core.model.BlockOption
import com.scrolless.app.core.model.BlockingConfig
import com.scrolless.app.core.model.BlockingSettings
import com.scrolless.app.core.model.ChangeRequestResult
import com.scrolless.app.core.model.CommitmentMode
import com.scrolless.app.core.model.IntervalUsage
import com.scrolless.app.core.model.PendingChange
import com.scrolless.app.core.model.SessionSegment
import com.scrolless.app.core.model.SettingsChange
import com.scrolless.app.core.model.usage.DailyUsageTotal
import com.scrolless.app.core.model.usage.calculateWeekdayAverages
import com.scrolless.app.core.repository.BlockingConfigRepository
import com.scrolless.app.core.repository.CommitmentRepository
import com.scrolless.app.core.repository.SessionSegmentStore
import com.scrolless.app.core.repository.UserSettingsStore
import com.scrolless.app.core.repository.applyPendingChangesWhenDue
import com.scrolless.app.core.util.combine
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber

private const val FIRST_LAUNCH_LOADING = -1L

/**
 * ViewModel that handles the business logic and screen state of the HomeScreen.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val userSettingsStore: UserSettingsStore,
    private val blockingConfigRepository: BlockingConfigRepository,
    private val sessionSegmentStore: SessionSegmentStore,
    private val commitmentRepository: CommitmentRepository,
) : ViewModel() {

    private val _selectedAveragePeriod = MutableStateFlow(UsageAveragePeriod.LAST_WEEK)
    private val selectedAnalyticsDate = MutableStateFlow(ZonedDateTime.now().toLocalDate())
    private val currentDate = currentDayFlow().stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = ZonedDateTime.now().toLocalDate(),
    )
    private val reviewPromptDismissed = MutableStateFlow(false)

    private val requestReview = combine(
        userSettingsStore.getFirstLaunchAt(),
        userSettingsStore.getHasSeenReviewPrompt(),
        userSettingsStore.getReviewPromptAttemptCount(),
        userSettingsStore.getReviewPromptLastAttemptAt(),
        reviewPromptDismissed,
    ) { firstLaunchAt, hasSeenReviewPrompt, attemptCount, lastAttemptAt, dismissed ->
        if (dismissed) return@combine false
        if (firstLaunchAt == FIRST_LAUNCH_LOADING) return@combine false
        val now = System.currentTimeMillis()

        // Avoid spamming
        // Require an initial delay, a retry cooldown, and a max attempt cap.
        !hasSeenReviewPrompt &&
            attemptCount < REVIEW_PROMPT_MAX_ATTEMPTS &&
            (lastAttemptAt == 0L || now - lastAttemptAt >= REVIEW_PROMPT_RETRY_DELAY_MILLIS) &&
            now - firstLaunchAt >= REVIEW_PROMPT_DELAY_MILLIS
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = false,
    )

    companion object {
        private const val PROGRESS_MAX = 100
        private val REVIEW_PROMPT_DELAY_MILLIS = TimeUnit.MINUTES.toMillis(5) // Show review popup after 5 minutes
        private const val REVIEW_PROMPT_MAX_ATTEMPTS = 3
        private val REVIEW_PROMPT_RETRY_DELAY_MILLIS = TimeUnit.DAYS.toMillis(1)
    }

    private val commitmentPrompt = MutableStateFlow<CommitmentPrompt?>(null)

    val commitmentUiState: StateFlow<HomeCommitmentUiState> = combine(
        commitmentRepository.observeState(),
        commitmentPrompt,
    ) { state, prompt ->
        HomeCommitmentUiState(mode = state.mode, pendingChange = state.pendingChange, prompt = prompt)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeCommitmentUiState(),
    )

    init {
        viewModelScope.launch {
            commitmentRepository.applyPendingChangesWhenDue(System::currentTimeMillis)
        }
        viewModelScope.launch {
            currentDate.collect { today ->
                if (selectedAnalyticsDate.value.isAfter(today)) {
                    selectedAnalyticsDate.value = today
                }
            }
        }
    }

    private val sessionSegmentsForCurrentDay = currentDate.flatMapLatest { currentDate ->
        sessionSegmentStore.getListSessionSegments(currentDate)
    }

    private val dailyUsageTotals = combine(currentDate, userSettingsStore.getFirstLaunchDate()) { today, firstLaunchDate ->
        val actualFirstLaunchDate = firstLaunchDate ?: today
        val pagerStart = today.minusDays(ANALYTICS_PAGER_DAY_COUNT.toLong())
        val windowStart = maxOf(pagerStart, actualFirstLaunchDate)
        today to windowStart
    }.flatMapLatest { (today, windowStart) ->
        sessionSegmentStore.getDailyUsageTotals(
            startDate = windowStart,
            endDateInclusive = today,
        )
    }

    private val detailedWindowSegments = selectedAnalyticsDate.flatMapLatest { selectedDate ->
        sessionSegmentStore.getListSessionSegments(
            startDate = selectedDate.minusDays(1),
            endDateInclusive = selectedDate.plusDays(1),
        )
    }

    private val analyticsSnapshot = combine(
        selectedAnalyticsDate,
        currentDate,
        dailyUsageTotals,
        detailedWindowSegments,
        _selectedAveragePeriod,
        userSettingsStore.getFirstLaunchDate(),
    ) { selectedDate, today, dailyTotals, detailedSegments, period, firstLaunchDate ->
        buildUsageAnalyticsUiState(
            selectedDate = selectedDate.coerceAtMost(today),
            today = today,
            dailyTotals = dailyTotals,
            detailedSegments = detailedSegments,
            period = period,
            firstLaunchDate = firstLaunchDate ?: LocalDate.EPOCH,
        )
    }

    /** The blocking config, with its interval window rolled forward to the one running now. */
    private val currentBlockingConfig: Flow<BlockingConfig> = blockingConfigRepository.observeConfig()
        .flatMapLatest { config ->
            config.intervalUsage.emitUntilExpired(config.settings.intervalLengthMillis)
                .map { usage -> config.copy(intervalUsage = usage) }
        }
        .distinctUntilChanged()

    private val usageSnapshot = combine(
        currentBlockingConfig,
        currentDate.flatMapLatest { date -> sessionSegmentStore.observeTotalDuration(date) },
        sessionSegmentsForCurrentDay,
    ) { blockingConfig, currentUsage, usageSegment ->
        UsageSnapshot(
            blockingConfig = blockingConfig,
            currentUsage = currentUsage,
            sessionSegment = usageSegment,
        )
    }

    private val onboardingFlags = combine(
        userSettingsStore.getHasSeenAccessibilityExplainer(),
        userSettingsStore.getHasSeenBackgroundSetup(),
        ::Pair,
    )

    val uiState: StateFlow<HomeUiState> = combine(
        usageSnapshot,
        userSettingsStore.getPauseUntil(),
        requestReview,
        onboardingFlags,
        userSettingsStore.getPauseDuration(),
        analyticsSnapshot,
        _selectedAveragePeriod,
    ) {
            usage,
            pauseUntil,
            requestReview,
            (hasSeenAccessibilityExplainer, hasSeenBackgroundSetup),
            pauseDuration,
            analytics,
            averagePeriod,
        ->

        val progress = calculateProgress(
            activeOption = usage.blockingConfig.activeOption,
            settings = usage.blockingConfig.settings,
            currentUsage = usage.currentUsage,
            intervalUsageMillis = usage.blockingConfig.intervalUsage.usageMillis,
        )

        HomeUiState(
            blockOption = usage.blockingConfig.activeOption,
            settings = usage.blockingConfig.settings,
            intervalUsage = usage.blockingConfig.intervalUsage,
            currentUsage = usage.currentUsage,
            progress = progress,
            pauseUntilMillis = pauseUntil,
            pauseDurationMillis = pauseDuration,
            requestReview = requestReview,
            hasSeenAccessibilityExplainer = hasSeenAccessibilityExplainer,
            hasSeenBackgroundSetup = hasSeenBackgroundSetup,
            hasLoadedSettings = true,
            listSessionSegments = usage.sessionSegment,
            usageAnalytics = analytics,
            averagePeriod = averagePeriod,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    fun onBlockOptionSelected(blockOption: BlockOption) {
        Timber.i("Block option selected: %s", blockOption)
        submitChange(SettingsChange.SelectOption(blockOption))
    }

    fun onTimeLimitChange(durationMillis: Long) {
        Timber.d("Time limit changed: %d ms", durationMillis)
        submitChange(SettingsChange.DailyLimit(durationMillis))
    }

    /**
     * Sends [change] through commitment mode. While content is blocked right now, a loosening
     * change first offers a pause instead, since a short break is usually what the user wants.
     */
    private fun submitChange(change: SettingsChange, offerPause: Boolean = true) {
        viewModelScope.launch {
            val state = uiState.value
            val isPaused = state.pauseUntilMillis > System.currentTimeMillis()
            if (offerPause && state.isBlockingActive && !isPaused && commitmentRepository.isLoosening(change)) {
                Timber.i("Offering a pause instead of loosening the limits")
                commitmentPrompt.value = CommitmentPrompt.OfferPause(change)
                return@launch
            }
            commitmentPrompt.value = when (val result = commitmentRepository.request(change)) {
                ChangeRequestResult.Applied -> null
                ChangeRequestResult.PinRequired -> CommitmentPrompt.EnterPin(change)
                is ChangeRequestResult.Scheduled -> CommitmentPrompt.Scheduled(result.applyAtMillis)
            }
        }
    }

    fun onPauseInsteadAccepted() {
        commitmentPrompt.value = null
        onPauseToggle(true)
    }

    fun onChangeAnyway() {
        val prompt = commitmentPrompt.value as? CommitmentPrompt.OfferPause ?: return
        commitmentPrompt.value = null
        submitChange(prompt.change, offerPause = false)
    }

    fun onPinSubmitted(pin: String) {
        val prompt = commitmentPrompt.value as? CommitmentPrompt.EnterPin ?: return
        viewModelScope.launch {
            val applied = commitmentRepository.applyWithPin(prompt.change, pin)
            commitmentPrompt.value = if (applied) null else prompt.copy(wrongPin = true)
        }
    }

    fun onCommitmentPromptDismissed() {
        commitmentPrompt.value = null
    }

    fun onCancelPendingChange() {
        Timber.i("Queued change cancelled")
        viewModelScope.launch {
            commitmentRepository.cancelPendingChange()
        }
    }

    fun onPauseToggle(shouldPause: Boolean) {
        val pauseDuration = uiState.value.pauseDurationMillis.takeIf { it > 0 } ?: (5 * 60 * 1000L)
        val targetTimestamp = if (shouldPause) {
            System.currentTimeMillis() + pauseDuration
        } else {
            0L
        }
        if (shouldPause) {
            Timber.i("Pause requested until %d", targetTimestamp)
        } else {
            Timber.i("Pause cancelled early, resuming automatic blocking")
        }
        viewModelScope.launch {
            userSettingsStore.setPauseUntil(targetTimestamp)
        }
    }

    fun onIntervalTimerConfigChange(intervalBreakMillis: Long, allowanceMillis: Long) {
        Timber.d(
            "Interval timer config change: break=%d ms, allowance=%d ms",
            intervalBreakMillis,
            allowanceMillis,
        )
        submitChange(SettingsChange.IntervalTimer(allowanceMillis = allowanceMillis, intervalLengthMillis = intervalBreakMillis))
    }

    /**
     * Daily progress uses today's total usage. Interval progress uses the current window only.
     */
    private fun calculateProgress(
        activeOption: BlockOption,
        settings: BlockingSettings,
        currentUsage: Long,
        intervalUsageMillis: Long,
    ): Int = when (activeOption) {
        BlockOption.DailyLimit -> usageToProgress(usage = currentUsage, limit = settings.dailyLimitMillis)

        BlockOption.IntervalTimer -> usageToProgress(usage = intervalUsageMillis, limit = settings.intervalAllowanceMillis)

        BlockOption.BlockAll,
        BlockOption.NothingSelected,
        -> 0
    }

    /**
     * Keeps non-zero progress visible even when it is less than one percent.
     */
    private fun usageToProgress(usage: Long, limit: Long): Int {
        if (limit <= 0L) return 0
        if (usage <= 0L) return 0
        if (usage >= limit) return PROGRESS_MAX

        val rawProgress = ((usage.toDouble() / limit.toDouble()) * PROGRESS_MAX).toInt()
        return rawProgress.coerceIn(1, PROGRESS_MAX - 1)
    }

    fun onReviewRequestHandled() {
        Timber.v("Review request handled")
        reviewPromptDismissed.value = true
    }

    fun onReviewRequestStarted() {
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            val currentCount = userSettingsStore.getReviewPromptAttemptCount().first()
            val nextAttemptCount = currentCount + 1
            userSettingsStore.setReviewPromptAttemptCount(nextAttemptCount)
            userSettingsStore.setReviewPromptLastAttemptAt(now)
            reviewPromptDismissed.value = false
        }
    }

    fun onUsageAnalyticsDateSelected(date: LocalDate) {
        selectedAnalyticsDate.value = date.coerceAtMost(currentDate.value)
    }

    fun onUsageAnalyticsTodaySelected() {
        selectedAnalyticsDate.value = currentDate.value
    }

    fun onReviewPromptResult(result: ReviewPromptResult) {
        viewModelScope.launch {
            val attemptCount = userSettingsStore.getReviewPromptAttemptCount().first()
            val shouldMarkSeen = when (result) {
                ReviewPromptResult.Shown -> true
                ReviewPromptResult.SkippedPermanent -> true
                ReviewPromptResult.SkippedTemporary -> false
            } || attemptCount >= REVIEW_PROMPT_MAX_ATTEMPTS

            if (!shouldMarkSeen) {
                Timber.d("Review prompt was not shown; leaving eligible for future prompts.")
                return@launch
            }

            Timber.d("Review prompt resolved; marking as seen.")
            userSettingsStore.setHasSeenReviewPrompt(true)
        }
    }

    fun setWaitingForAccessibility(waiting: Boolean) {
        Timber.d("Setting waiting for accessibility: %s", waiting)
        viewModelScope.launch {
            userSettingsStore.setWaitingForAccessibility(waiting)
        }
    }

    /**
     * Whether the user closed the stopped service sheet while the service was still down. It lives
     * here, not in saved state, so a theme change or rotation doesn't bring the sheet back, while a
     * new process or a fresh visit to the screen checks the service again.
     */
    var isServiceStoppedSheetDismissed = false
        private set

    init {
        // A connection ends the stop the user dismissed, so the next stop shows the sheet again.
        // Watched here, not on screen, so a reconnect while the app is in the background counts too.
        viewModelScope.launch {
            AccessibilityServiceConnection.isConnectedFlow.collect { connected ->
                if (connected) isServiceStoppedSheetDismissed = false
            }
        }
    }

    fun onServiceStoppedSheetDismissed() {
        Timber.d("Service stopped sheet dismissed")
        isServiceStoppedSheetDismissed = true
    }

    /** The service was turned off, so a later stop is new and worth showing again. */
    fun onServiceDisabled() {
        isServiceStoppedSheetDismissed = false
    }

    fun onBackgroundSetupShown() {
        Timber.d("Background setup shown")
        viewModelScope.launch {
            userSettingsStore.setHasSeenBackgroundSetup(true)
        }
    }

    fun onAccessibilityExplainerShown() {
        Timber.d("Accessibility explainer shown")
        viewModelScope.launch {
            userSettingsStore.setHasSeenAccessibilityExplainer(true)
        }
    }

    fun onDebugUsageSegmentsChanged(date: LocalDate, sessionSegments: List<SessionSegment>) {
        viewModelScope.launch {
            val normalizedSegments = sessionSegments.map { segment ->
                segment.copy(
                    durationMillis = segment.durationMillis.coerceAtLeast(0L),
                    startDateTime = segment.startDateTime.withSecond(0).withNano(0),
                )
            }
            sessionSegmentStore.replaceSessionSegmentsForDate(
                date = date,
                sessionSegments = normalizedSegments,
            )
        }
    }

    fun onDebugResetUsage(date: LocalDate) {
        viewModelScope.launch {
            sessionSegmentStore.replaceSessionSegmentsForDate(
                date = date,
                sessionSegments = emptyList(),
            )
        }
    }

    fun onAveragePeriodSelected(period: UsageAveragePeriod) {
        _selectedAveragePeriod.value = period
    }

    private fun currentDayFlow() = flow {
        while (true) {
            val now = ZonedDateTime.now()
            emit(now.toLocalDate())
            val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
            val delayMillis = Duration.between(now, nextMidnight).toMillis().coerceAtLeast(1L)
            delay(delayMillis.milliseconds)
        }
    }.distinctUntilChanged()
}

@Immutable
data class HomeUiState(
    val blockOption: BlockOption = BlockOption.NothingSelected,
    val settings: BlockingSettings = BlockingSettings(),
    val intervalUsage: IntervalUsage = IntervalUsage.NOT_STARTED,
    val currentUsage: Long = 0L,
    val progress: Int = 0,
    val requestReview: Boolean = false,
    val pauseUntilMillis: Long = 0L,
    val pauseDurationMillis: Long = 5 * 60 * 1000L,
    val hasSeenAccessibilityExplainer: Boolean = false,

    /**
     * Whether the background setup step was already shown. It is only shown once because some of
     * its steps (like Xiaomi's Autostart) can't be detected, so it would otherwise show every time.
     */
    val hasSeenBackgroundSetup: Boolean = false,

    /**
     * `true` after the app has loaded the user's settings for the first time.
     *
     * The Home screen waits for this before opening dialogs automatically. Without this check, it
     * could mistake temporary default values for the user's saved settings.
     */
    val hasLoadedSettings: Boolean = false,

    /**
     * Per-app usage breakdown for the segmented progress indicator.
     */
    val listSessionSegments: List<SessionSegment> = emptyList(),
    val usageAnalytics: UsageAnalyticsUiState = UsageAnalyticsUiState(),
    val averagePeriod: UsageAveragePeriod = UsageAveragePeriod.LAST_WEEK,
) {
    /** Whether content would be blocked if the user opened it right now, ignoring a pause. */
    val isBlockingActive: Boolean
        get() = when (blockOption) {
            BlockOption.BlockAll -> true

            BlockOption.DailyLimit -> settings.dailyLimitMillis > 0 && currentUsage >= settings.dailyLimitMillis

            BlockOption.IntervalTimer ->
                settings.intervalAllowanceMillis > 0 && intervalUsage.usageMillis >= settings.intervalAllowanceMillis

            BlockOption.NothingSelected -> false
        }
}

@Immutable
data class HomeCommitmentUiState(
    val mode: CommitmentMode = CommitmentMode.Off,
    val pendingChange: PendingChange? = null,
    val prompt: CommitmentPrompt? = null,
)

/** A dialog commitment mode needs the user to answer. */
@Immutable
sealed interface CommitmentPrompt {

    /** Content is blocked right now, so suggest a pause before loosening the limits. */
    data class OfferPause(val change: SettingsChange) : CommitmentPrompt

    data class EnterPin(val change: SettingsChange, val wrongPin: Boolean = false) : CommitmentPrompt

    /** The change was queued and applies at [applyAtMillis]. */
    data class Scheduled(val applyAtMillis: Long) : CommitmentPrompt
}

private fun buildUsageAnalyticsUiState(
    selectedDate: LocalDate,
    today: LocalDate,
    dailyTotals: List<DailyUsageTotal>,
    detailedSegments: List<SessionSegment>,
    period: UsageAveragePeriod = UsageAveragePeriod.LAST_WEEK,
    firstLaunchDate: LocalDate = LocalDate.EPOCH,
): UsageAnalyticsUiState {
    val windowStart = today.minusDays(ANALYTICS_PAGER_DAY_COUNT.toLong())
    val detailedSegmentsByDate = detailedSegments.groupBy { it.startDateTime.toLocalDate() }
    val dailyTotalsMap = dailyTotals.associate { it.date to it.totalMillis }

    val daySummaries = buildMap {
        val dayCount = java.time.temporal.ChronoUnit.DAYS.between(windowStart, today).toInt()
        (0..dayCount).forEach { offset ->
            val date = windowStart.plusDays(offset.toLong())
            val segments = detailedSegmentsByDate[date].orEmpty()
            if (segments.isNotEmpty() || date == selectedDate || date == selectedDate.minusDays(1) || date == selectedDate.plusDays(1)) {
                put(date, buildUsageAnalyticsDayUiState(date = date, segments = segments))
            } else {
                put(
                    date,
                    UsageAnalyticsDayUiState(
                        date = date,
                        dailyTotalMillis = dailyTotalsMap[date] ?: 0L,
                        sessionSegments = emptyList(),
                        appTotals = emptyList(),
                    ),
                )
            }
        }
    }

    val selectedDay = daySummaries[selectedDate]
        ?: buildUsageAnalyticsDayUiState(date = selectedDate, segments = detailedSegmentsByDate[selectedDate].orEmpty())

    val averageStartDate = when (period) {
        UsageAveragePeriod.LAST_WEEK -> maxOf(today.minusDays(7), firstLaunchDate)
        UsageAveragePeriod.LAST_MONTH -> maxOf(today.minusDays(30), firstLaunchDate)
        UsageAveragePeriod.LAST_YEAR -> maxOf(today.minusDays(365), firstLaunchDate)
    }
    val dataStartDate = maxOf(today.minusDays(ANALYTICS_PAGER_DAY_COUNT.toLong()), firstLaunchDate)

    return UsageAnalyticsUiState(
        selectedDate = selectedDate,
        today = today,
        dailyTotalMillis = selectedDay.dailyTotalMillis,
        sessionSegments = selectedDay.sessionSegments,
        appTotals = selectedDay.appTotals,
        daySummaries = daySummaries,
        weekdayAverages = dailyTotals.calculateWeekdayAverages(
            startDate = averageStartDate,
            endDateInclusive = today,
        ),
        canNavigateNext = selectedDate.isBefore(today),
        dataStartDate = dataStartDate,
    )
}

private fun buildUsageAnalyticsDayUiState(date: LocalDate, segments: List<SessionSegment>): UsageAnalyticsDayUiState {
    val sortedSegments = segments.sortedBy { it.startDateTime }
    val appTotals = sortedSegments
        .groupBy { it.app }
        .map { (app, appSegments) ->
            AppUsageTotal(
                app = app,
                totalMillis = appSegments.sumOf { it.durationMillis.coerceAtLeast(0L) },
            )
        }
        .filter { it.totalMillis > 0L }
        .sortedByDescending { it.totalMillis }

    return UsageAnalyticsDayUiState(
        date = date,
        dailyTotalMillis = sortedSegments.sumOf { it.durationMillis.coerceAtLeast(0L) },
        sessionSegments = sortedSegments,
        appTotals = appTotals,
    )
}

/**
 * Emits the active interval window, and once it ends, emits [IntervalUsage.NOT_STARTED] so the screen resets to idle.
 *
 * The stored window is only written when a viewing session ends, but it expires on its own as time
 * passes. Without this, the repository would emit nothing when the window ends and the screen would keep
 * showing the spent window: usage stuck at the allowance, the progress bar full, and the countdown
 * measured from a start that already passed.
 */
private fun IntervalUsage.emitUntilExpired(lengthMillis: Long): Flow<IntervalUsage> = flow {
    var usage = this@emitUntilExpired

    while (true) {
        // If the stored window expired while the screen was closed or when its duration ended,
        // emit the active interval (or NOT_STARTED if expired).
        usage = usage.activeIntervalAt(System.currentTimeMillis(), lengthMillis)
        emit(usage)

        // A timer that never started or has expired has no running window. Stop and wait for
        // the next video session to start.
        if (!usage.isStarted || lengthMillis <= 0L) return@flow

        // Wake up when this active window ends instead of polling on a fixed tick.
        delay(usage.remainingMillisAt(System.currentTimeMillis(), lengthMillis).milliseconds)
    }
}

private data class UsageSnapshot(val blockingConfig: BlockingConfig, val currentUsage: Long, val sessionSegment: List<SessionSegment>)
