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

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.os.Process
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import com.scrolless.app.core.accessibility.AccessibilityServiceConnection
import com.scrolless.app.core.model.BlockOption
import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.BlockingSettings
import com.scrolless.app.core.model.IntervalUsage
import com.scrolless.app.core.model.SessionSegment
import com.scrolless.app.designsystem.theme.LocalSharedTransitionScope
import com.scrolless.app.designsystem.theme.SETTINGS_TRANSITION_KEY
import com.scrolless.app.designsystem.theme.ScrollessTheme
import com.scrolless.app.designsystem.theme.progressbar_green_use
import com.scrolless.app.designsystem.theme.progressbar_orange_use
import com.scrolless.app.designsystem.theme.progressbar_red_use
import com.scrolless.app.designsystem.tooling.DevicePreviews
import com.scrolless.app.designsystem.util.radialGradientScrim
import com.scrolless.app.designsystem.util.rememberHapticHelper
import com.scrolless.app.feature.home.components.InlineUsageAnalyticsPanel
import com.scrolless.app.feature.home.components.ProgressCard
import com.scrolless.app.feature.home.components.ReelCountCard
import com.scrolless.app.feature.home.components.TodayBlockingControls
import com.scrolless.app.feature.home.components.WeekdayAverageSection
import com.scrolless.app.feature.home.components.analyticsForDate
import com.scrolless.app.feature.home.components.rememberLocalTime
import com.scrolless.app.feature.home.debug.FloatingDebugUsagePanel
import com.scrolless.app.feature.home.debug.ScreenshotMode
import com.scrolless.app.feature.home.dialogs.AccessibilityExplainerBottomSheet
import com.scrolless.app.feature.home.dialogs.AccessibilitySuccessBottomSheet
import com.scrolless.app.feature.home.dialogs.AccessibilitySuccessBottomSheetPreview
import com.scrolless.app.feature.home.dialogs.BackgroundSetupBottomSheet
import com.scrolless.app.feature.home.dialogs.BlockedHoursDialog
import com.scrolless.app.feature.home.dialogs.HelpDialog
import com.scrolless.app.feature.home.dialogs.IntervalTimerDialog
import com.scrolless.app.feature.home.dialogs.ReelLimitDialog
import com.scrolless.app.feature.home.dialogs.ServiceNotRunningBottomSheet
import com.scrolless.app.feature.home.dialogs.TimeLimitDialog
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber

private val DEFAULT_INTERVAL_BREAK_MILLIS = TimeUnit.MINUTES.toMillis(60)
private val DEFAULT_INTERVAL_ALLOWANCE_MILLIS = TimeUnit.MINUTES.toMillis(5)
private val SERVICE_BIND_GRACE = 1.5.seconds

/** How long after the process starts the system gets to bind the service on a cold start. */
private val COLD_START_BIND_GRACE = 5.seconds

/** The onboarding / recovery sheet currently shown on the home screen. */
private enum class SetupSheet {
    Explainer,
    BackgroundSetup,
    Success,
    ServiceStopped,

    /** The stopped sheet, after the user headed to Accessibility settings to restart the service. */
    RestartingService,
}

/**
 * Drops [SetupSheet.ServiceStopped] when saving, so a restored process re-checks the service (with
 * its cold start grace) instead of flashing the sheet before the service reconnects.
 */
private val SetupSheetSaver = Saver<SetupSheet?, String>(
    save = { sheet -> sheet?.takeIf { it != SetupSheet.ServiceStopped }?.name.orEmpty() },
    restore = { name -> SetupSheet.entries.firstOrNull { it.name == name } },
)

/** How long to wait for the system to (re)bind the service before treating it as stopped. */
private fun serviceBindGrace(): Duration {
    // On a cold start the process (and the service connection flag) is brand new, and the system
    // may take a few seconds to bind the service, so measure that window from the process start.
    val coldStartRemaining =
        COLD_START_BIND_GRACE - (SystemClock.uptimeMillis() - Process.getStartUptimeMillis()).milliseconds
    return maxOf(SERVICE_BIND_GRACE, coldStartRemaining)
}

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    onNavigateToSettings: () -> Unit = {},
    accessibilityServiceClass: Class<out AccessibilityService>? = null,
    onRequestAppReview: (Activity, (ReviewPromptResult) -> Unit) -> Unit = { _, onResult ->
        onResult(ReviewPromptResult.SkippedPermanent)
    },
    forceLegacyOverlay: Boolean = false,
    onForceLegacyOverlayChanged: (Boolean) -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var showTimeLimitDialog by remember { mutableStateOf(false) }
    var showReelLimitDialog by remember { mutableStateOf(false) }
    var showHelpDialog by remember { mutableStateOf(false) }
    var setupSheet by rememberSaveable(stateSaver = SetupSheetSaver) { mutableStateOf(null) }
    var debugBypassAccessibilityCheck by remember { mutableStateOf(false) }
    var showIntervalTimerDialog by remember { mutableStateOf(false) }
    var showBlockedHoursDialog by remember { mutableStateOf(false) }
    var pendingIntervalBreak by remember { mutableLongStateOf(DEFAULT_INTERVAL_BREAK_MILLIS) }
    var pendingIntervalAllowance by remember { mutableLongStateOf(DEFAULT_INTERVAL_ALLOWANCE_MILLIS) }
    val pauseRemainingMillis = rememberPauseRemainingTime(uiState.pauseUntilMillis)
    val isPauseActive = pauseRemainingMillis > 0L

    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestUiState by rememberUpdatedState(uiState)

    fun showAccessibilityExplainerPrompt() {
        // Mid-restart the service is briefly off; the stopped sheet already guides the user.
        if (setupSheet == SetupSheet.Explainer || setupSheet == SetupSheet.RestartingService) return
        Timber.d("Set waiting for accessibility for app auto open")
        viewModel.setWaitingForAccessibility(true)
        setupSheet = SetupSheet.Explainer
        if (!uiState.hasSeenAccessibilityExplainer) {
            viewModel.onAccessibilityExplainerShown()
        }
    }

    /** [afterRestart]: the phone just killed the service, so offer any step left even if it was seen before. */
    fun showBackgroundSetupOrSuccess(afterRestart: Boolean) {
        val state = latestUiState
        val shouldOffer = afterRestart || (state.hasLoadedSettings && !state.hasSeenBackgroundSetup)
        if (shouldOffer && context.needsBackgroundSetup()) {
            Timber.i("Accessibility service running - showing background setup")
            setupSheet = SetupSheet.BackgroundSetup
            viewModel.onBackgroundSetupShown()
        } else {
            Timber.i("Accessibility service running - showing success dialog")
            setupSheet = SetupSheet.Success
        }
    }

    // Observe lifecycle resume events so we can react when the user returns from settings: if accessibility
    // is still disabled while a block option is active (or first launch), re-open the explainer.
    // Once it is enabled, the service liveness check below moves the explainer on.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                Timber.d("HomeScreen resumed")
                if (!context.isAccessibilityServiceEnabled(accessibilityServiceClass) && latestUiState.hasLoadedSettings) {
                    val hasBlockSelection = latestUiState.blockOption != BlockOption.NothingSelected
                    val hasSeenExplainer = latestUiState.hasSeenAccessibilityExplainer
                    if ((!hasSeenExplainer || hasBlockSelection) && setupSheet != SetupSheet.Explainer) {
                        Timber.i(
                            "Accessibility service disabled on resume - auto showing explainer (firstLaunch=%s, hasBlock=%s)",
                            !hasSeenExplainer,
                            hasBlockSelection,
                        )
                        showAccessibilityExplainerPrompt()
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(uiState.hasLoadedSettings, uiState.hasSeenAccessibilityExplainer, uiState.blockOption) {
        if (
            uiState.hasLoadedSettings &&
            setupSheet != SetupSheet.Explainer &&
            !context.isAccessibilityServiceEnabled(accessibilityServiceClass)
        ) {
            when {
                !uiState.hasSeenAccessibilityExplainer -> {
                    Timber.i("First launch detected - showing accessibility explainer")
                    showAccessibilityExplainerPrompt()
                }

                uiState.blockOption != BlockOption.NothingSelected -> {
                    Timber.i("Block option selected while accessibility disabled - showing explainer")
                    showAccessibilityExplainerPrompt()
                }
            }
        }
    }

    // Snap (don't animate) from the placeholder state to the first loaded state to avoid a visible jump.
    var hasShownLoadedState by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.hasLoadedSettings) {
        if (uiState.hasLoadedSettings) {
            hasShownLoadedState = true
        }
    }
    val accentAnimationSpec: AnimationSpec<Float> = if (hasShownLoadedState) tween(durationMillis = 900) else snap()
    val accentColorAnimationSpec: AnimationSpec<Color> = if (hasShownLoadedState) tween(durationMillis = 900) else snap()

    val hasLimitTimer =
        (uiState.blockOption == BlockOption.DailyLimit && uiState.settings.dailyLimitMillis > 0L) ||
            (uiState.blockOption == BlockOption.IntervalTimer && uiState.settings.intervalAllowanceMillis > 0L)
    val limitProgressFraction = if (hasLimitTimer) {
        uiState.progress.coerceIn(0, 100) / 100f
    } else {
        0f
    }
    val limitAccentColor by animateColorAsState(
        targetValue = when {
            uiState.progress < 50 -> progressbar_green_use
            uiState.progress < 100 -> progressbar_orange_use
            else -> progressbar_red_use
        },
        animationSpec = accentColorAnimationSpec,
        label = "limitAccentColor",
    )
    // Green whenever everything is blocked: Block All, or a blocked time in any mode
    val now by rememberLocalTime()
    val isEverythingBlocked = uiState.blockOption == BlockOption.BlockAll || uiState.settings.blockedHours.isBlockedAt(now)
    val shouldShowHealthyBackground = isEverythingBlocked && !isPauseActive
    val backgroundAccentTargetColor = when {
        isPauseActive -> progressbar_orange_use
        shouldShowHealthyBackground -> progressbar_green_use
        hasLimitTimer -> limitAccentColor
        else -> Color.Transparent
    }
    val backgroundAccentColor by animateColorAsState(
        targetValue = backgroundAccentTargetColor,
        animationSpec = accentColorAnimationSpec,
        label = "backgroundAccentColor",
    )
    val backgroundAccentStrength by animateFloatAsState(
        targetValue = when {
            isPauseActive -> 1f
            shouldShowHealthyBackground -> 1f
            hasLimitTimer -> limitProgressFraction
            else -> 0f
        },
        animationSpec = accentAnimationSpec,
        label = "backgroundAccentStrength",
    )

    HomeBackground(
        modifier = modifier.fillMaxSize(),
        accentColor = backgroundAccentColor,
        accentStrength = backgroundAccentStrength,
    ) {
        fun openIntervalConfig() {
            pendingIntervalBreak = uiState.settings.intervalLengthMillis.takeIf { it > 0L } ?: DEFAULT_INTERVAL_BREAK_MILLIS
            pendingIntervalAllowance = uiState.settings.intervalAllowanceMillis.takeIf { it > 0L } ?: DEFAULT_INTERVAL_ALLOWANCE_MILLIS
            showIntervalTimerDialog = true
        }

        HomeContent(
            modifier = modifier,
            uiState = uiState,
            onNavigateToSettings = onNavigateToSettings,
            onBlockOptionSelected = { blockOption ->
                val shouldBypass = BuildConfig.DEBUG && debugBypassAccessibilityCheck
                if (shouldBypass || context.isAccessibilityServiceEnabled(accessibilityServiceClass)) {
                    Timber.i("Block option click -> %s (debug bypass: %s)", blockOption, shouldBypass)
                    viewModel.onBlockOptionSelected(blockOption)
                } else {
                    Timber.w("Accessibility service not enabled. Showing explainer.")
                    showAccessibilityExplainerPrompt()
                }
            },
            onConfigureDailyLimit = {
                val shouldBypass = BuildConfig.DEBUG && debugBypassAccessibilityCheck
                if (shouldBypass || context.isAccessibilityServiceEnabled(accessibilityServiceClass)) {
                    Timber.d("Open TimeLimitDialog (debug bypass: %s)", shouldBypass)
                    showTimeLimitDialog = true
                } else {
                    Timber.w("Accessibility service not enabled. Showing explainer (daily limit).")
                    showAccessibilityExplainerPrompt()
                }
            },
            onHelpClicked = {
                Timber.d("Help clicked -> show HelpDialog")
                showHelpDialog = true
            },
            onIntervalTimerClick = {
                val shouldBypass = BuildConfig.DEBUG && debugBypassAccessibilityCheck
                if (shouldBypass || context.isAccessibilityServiceEnabled(accessibilityServiceClass)) {
                    Timber.i("Interval timer clicked -> current=%s", uiState.blockOption)
                    if (uiState.blockOption == BlockOption.IntervalTimer) {
                        viewModel.onBlockOptionSelected(BlockOption.NothingSelected)
                    } else if (uiState.settings.intervalLengthMillis == 0L || uiState.settings.intervalAllowanceMillis == 0L) {
                        openIntervalConfig()
                    } else {
                        viewModel.onBlockOptionSelected(
                            BlockOption.IntervalTimer,
                        )
                    }
                } else {
                    Timber.w("Accessibility service not enabled. Showing explainer (interval timer).")
                    showAccessibilityExplainerPrompt()
                }
            },
            onIntervalTimerEdit = {
                val shouldBypass = BuildConfig.DEBUG && debugBypassAccessibilityCheck
                if (shouldBypass || context.isAccessibilityServiceEnabled(accessibilityServiceClass)) {
                    Timber.d("Interval timer edit requested")
                    openIntervalConfig()
                } else {
                    Timber.w("Accessibility service not enabled. Showing explainer (interval timer config).")
                    showAccessibilityExplainerPrompt()
                }
            },
            onBlockedHoursClick = {
                val shouldBypass = BuildConfig.DEBUG && debugBypassAccessibilityCheck
                if (shouldBypass || context.isAccessibilityServiceEnabled(accessibilityServiceClass)) {
                    Timber.d("Blocked hours edit requested")
                    showBlockedHoursDialog = true
                } else {
                    Timber.w("Accessibility service not enabled. Showing explainer (blocked hours).")
                    showAccessibilityExplainerPrompt()
                }
            },
            onConfigureReelLimit = {
                val shouldBypass = BuildConfig.DEBUG && debugBypassAccessibilityCheck
                if (shouldBypass || context.isAccessibilityServiceEnabled(accessibilityServiceClass)) {
                    Timber.d("Open ReelLimitDialog (debug bypass: %s)", shouldBypass)
                    showReelLimitDialog = true
                } else {
                    Timber.w("Accessibility service not enabled. Showing explainer (reel limit).")
                    showAccessibilityExplainerPrompt()
                }
            },
            onPauseToggle = { shouldPause ->

                val shouldBypass = BuildConfig.DEBUG && debugBypassAccessibilityCheck
                if (shouldBypass || context.isAccessibilityServiceEnabled(accessibilityServiceClass)) {
                    if (shouldPause) {
                        Timber.i("Pause clicked -> pausing blocking for 5 minutes")
                    } else {
                        Timber.i("Pause clicked -> resuming blocking immediately")
                    }
                    viewModel.onPauseToggle(shouldPause)
                } else {
                    Timber.w("Accessibility service not enabled. Showing explainer (pause).")
                    showAccessibilityExplainerPrompt()
                }
            },
            onDebugUsageChanged = { usageSegments ->
                viewModel.onDebugUsageSegmentsChanged(uiState.usageAnalytics.selectedDate, usageSegments)
            },
            onDebugUsageReset = {
                viewModel.onDebugResetUsage(uiState.usageAnalytics.selectedDate)
            },
            onUsageAnalyticsDateSelected = viewModel::onUsageAnalyticsDateSelected,
            onUsageAnalyticsTodaySelected = viewModel::onUsageAnalyticsTodaySelected,
            onAveragePeriodSelected = viewModel::onAveragePeriodSelected,
            forceLegacyOverlay = forceLegacyOverlay,
            onForceLegacyOverlayChanged = onForceLegacyOverlayChanged,
        )
    }

    // Show dialog when needed
    if (showTimeLimitDialog) {
        TimeLimitDialog(
            onDismiss = { selectedSeconds ->
                Timber.d("TimeLimitDialog dismissed: selected=%d s", selectedSeconds)
                showTimeLimitDialog = false
                if (selectedSeconds > 0) {
                    Timber.i("Setting time limit to %d seconds", selectedSeconds)
                    viewModel.onTimeLimitChange(selectedSeconds * 1000) // Convert to millis
                }
            },
        )
    }

    if (showReelLimitDialog) {
        ReelLimitDialog(
            initialReels = uiState.settings.reelLimit,
            onConfirm = { reels ->
                Timber.i("Setting reel limit to %d", reels)
                showReelLimitDialog = false
                viewModel.onReelLimitChange(reels)
            },
            onDismiss = {
                Timber.d("ReelLimitDialog dismissed")
                showReelLimitDialog = false
            },
        )
    }

    if (showIntervalTimerDialog) {
        IntervalTimerDialog(
            initialBreakMillis = pendingIntervalBreak,
            initialAllowanceMillis = pendingIntervalAllowance,
            onConfirm = { breakMillis, allowanceMillis ->
                Timber.i(
                    "Interval timer schedule saved: break=%d, allowance=%d",
                    breakMillis,
                    allowanceMillis,
                )
                showIntervalTimerDialog = false
                viewModel.onIntervalTimerConfigChange(breakMillis, allowanceMillis)
            },
            onDismiss = {
                Timber.d("Interval timer dialog dismissed")
                showIntervalTimerDialog = false
            },
        )
    }

    if (showBlockedHoursDialog) {
        BlockedHoursDialog(
            initialBlockedHours = uiState.settings.blockedHours,
            onConfirm = { blockedHours ->
                Timber.i("Blocked hours saved: %s", blockedHours.ranges())
                showBlockedHoursDialog = false
                viewModel.onBlockedHoursChange(blockedHours)
            },
            onDismiss = {
                Timber.d("Blocked hours dialog dismissed")
                showBlockedHoursDialog = false
            },
        )
    }

    if (showHelpDialog) {
        HelpDialog(
            onDismiss = {
                Timber.d("HelpDialog dismissed")
                showHelpDialog = false
            },
        )
    }

    // An OEM battery manager may kill the process while the service stays "enabled" in settings.
    // Android then shows it as not working and won't rebind it until it is toggled.
    val lifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
    val serviceConnected by AccessibilityServiceConnection.isConnectedFlow.collectAsStateWithLifecycle()
    LaunchedEffect(lifecycleState, serviceConnected) {
        if (lifecycleState != Lifecycle.State.RESUMED) return@LaunchedEffect
        var status = context.accessibilityServiceStatus(accessibilityServiceClass)
        // Give the system a moment to (re)bind the service after a cold start or returning from
        // settings. If it connects meanwhile, serviceConnected restarts this effect and cancels the wait.
        if (status == AccessibilityServiceStatus.EnabledNotRunning) {
            delay(serviceBindGrace())
            status = context.accessibilityServiceStatus(accessibilityServiceClass)
        }
        // The user is coming back from enabling the service (explainer) or restarting it (stopped sheet).
        val isAwaitingService = setupSheet == SetupSheet.RestartingService ||
            (setupSheet == SetupSheet.Explainer && status != AccessibilityServiceStatus.Disabled)
        if (isAwaitingService) {
            // Back from settings, restarted or not. Clear the flag so a later reconnect (e.g. after
            // a reboot) doesn't pull the app to the front; "Open" sets it again.
            viewModel.setWaitingForAccessibility(false)
        }
        if (status == AccessibilityServiceStatus.Disabled) viewModel.onServiceDisabled()
        when (status) {
            AccessibilityServiceStatus.EnabledNotRunning -> when (setupSheet) {
                // Recreating the activity (theme change, rotation) runs this again, so respect a
                // dismissal the user already made for this stop.
                null -> if (viewModel.isServiceStoppedSheetDismissed) {
                    Timber.d("Accessibility service still not running - recovery sheet was dismissed")
                } else {
                    Timber.w("Accessibility service enabled but not running - showing recovery sheet")
                    setupSheet = SetupSheet.ServiceStopped
                }

                // Enabled but never connected, so it needs the same off and on toggle as a stopped
                // service. Restarting (not Stopped) still celebrates if it connects later.
                SetupSheet.Explainer -> {
                    Timber.w("Accessibility service enabled but not connected - showing restart sheet")
                    setupSheet = SetupSheet.RestartingService
                }

                else -> Unit
            }

            // Only celebrate a setup or restart the user did. If the service connects after the grace
            // (a very slow cold start), the stopped sheet just closes.
            AccessibilityServiceStatus.Running -> if (isAwaitingService) {
                showBackgroundSetupOrSuccess(afterRestart = setupSheet == SetupSheet.RestartingService)
            } else if (setupSheet == SetupSheet.ServiceStopped) {
                setupSheet = null
            }

            // Turning it off is the first half of a restart, so RestartingService keeps its sheet.
            AccessibilityServiceStatus.Disabled -> if (setupSheet == SetupSheet.ServiceStopped) setupSheet = null
        }
    }

    when (setupSheet) {
        SetupSheet.Explainer -> AccessibilityExplainerBottomSheet(
            onDismiss = {
                Timber.d("AccessibilityExplainer: Dismiss from home screen")
                setupSheet = null
                viewModel.setWaitingForAccessibility(false)
            },
        )

        SetupSheet.BackgroundSetup -> BackgroundSetupBottomSheet(onContinue = { setupSheet = SetupSheet.Success })

        SetupSheet.ServiceStopped, SetupSheet.RestartingService -> ServiceNotRunningBottomSheet(
            // Lets the service bring the app back to the front once it is restarted.
            onRestartClick = {
                setupSheet = SetupSheet.RestartingService
                viewModel.setWaitingForAccessibility(true)
            },
            onDismiss = {
                setupSheet = null
                viewModel.setWaitingForAccessibility(false)
                viewModel.onServiceStoppedSheetDismissed()
            },
        )

        SetupSheet.Success -> AccessibilitySuccessBottomSheet(onDismiss = { setupSheet = null })

        null -> Unit
    }

    LaunchedEffect(uiState.requestReview) {
        if (uiState.requestReview && activity != null) {
            Timber.i("Requesting in-app review")
            viewModel.onReviewRequestStarted()
            onRequestAppReview(activity) { result ->
                viewModel.onReviewPromptResult(result)
                viewModel.onReviewRequestHandled()
            }
        }
    }
}

@Composable
private fun HomeContent(
    uiState: HomeUiState,
    modifier: Modifier = Modifier,
    onNavigateToSettings: () -> Unit = {},
    onBlockOptionSelected: (BlockOption) -> Unit,
    onConfigureDailyLimit: () -> Unit,
    onHelpClicked: () -> Unit,
    onIntervalTimerClick: () -> Unit,
    onIntervalTimerEdit: () -> Unit,
    onBlockedHoursClick: () -> Unit,
    onPauseToggle: (Boolean) -> Unit,
    onConfigureReelLimit: () -> Unit = {},
    onDebugUsageChanged: (List<SessionSegment>) -> Unit = {},
    onDebugUsageReset: () -> Unit = {},
    onUsageAnalyticsDateSelected: (LocalDate) -> Unit = {},
    onUsageAnalyticsTodaySelected: () -> Unit = {},
    onAveragePeriodSelected: (UsageAveragePeriod) -> Unit = {},
    forceLegacyOverlay: Boolean = false,
    onForceLegacyOverlayChanged: (Boolean) -> Unit = {},
) {
    val pauseRemainingMillis = rememberPauseRemainingTime(uiState.pauseUntilMillis)
    val isPauseActive = pauseRemainingMillis > 0L
    val showDebugPanel = (BuildConfig.DEBUG && !ScreenshotMode.isEnabled) || LocalInspectionMode.current
    var isDebugExpanded by remember { mutableStateOf(false) }
    var sessionChunksExpanded by remember(uiState.usageAnalytics.selectedDate) { mutableStateOf(false) }

    // Analytics pager state: page index 0 is the oldest day, today is the last page.
    val analytics = uiState.usageAnalytics
    val todayPage = remember(analytics.dataStartDate, analytics.today) {
        ChronoUnit.DAYS.between(analytics.dataStartDate, analytics.today).toInt()
    }
    val selectedPage = remember(analytics.dataStartDate, analytics.selectedDate, todayPage) {
        ChronoUnit.DAYS.between(analytics.dataStartDate, analytics.selectedDate).toInt()
            .coerceIn(0, todayPage.coerceAtLeast(0))
    }
    val pagerState = rememberPagerState(
        initialPage = selectedPage,
        pageCount = { (todayPage + 1).coerceAtLeast(1) },
    )

    // Screen-wide horizontal drags manually move only the progress-card pager.
    val dateSwipeThresholdPx = with(LocalDensity.current) { 32.dp.toPx() }
    val coroutineScope = rememberCoroutineScope()

    // Updates every minute, so a blocked hour starting or ending shows without anything else changing
    val now by rememberLocalTime()

    // Determine if blocking is currently active (user would be blocked if they tried to view content).
    // Blocked hours block whatever the mode, even with none selected.
    val isBlockingActive = uiState.settings.blockedHours.isBlockedAt(now) || when (uiState.blockOption) {
        // Always blocking
        BlockOption.BlockAll -> true

        BlockOption.DailyLimit ->
            uiState.settings.dailyLimitMillis > 0 && uiState.currentUsage >= uiState.settings.dailyLimitMillis

        BlockOption.IntervalTimer ->
            uiState.settings.intervalAllowanceMillis > 0 &&
                uiState.intervalUsage.usageMillis >= uiState.settings.intervalAllowanceMillis

        BlockOption.ReelLimit ->
            uiState.settings.reelLimit > 0 && uiState.todayReelCount >= uiState.settings.reelLimit

        BlockOption.NothingSelected -> false
    }

    var isInitialPageLoad by remember { mutableStateOf(true) }

    LaunchedEffect(selectedPage) {
        if (pagerState.currentPage != selectedPage) {
            if (isInitialPageLoad) {
                isInitialPageLoad = false
                pagerState.scrollToPage(selectedPage)
            } else {
                pagerState.animateScrollToPage(selectedPage)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .dateSwipeGesture(
                pagerState = pagerState,
                todayPage = todayPage,
                dateSwipeThresholdPx = dateSwipeThresholdPx,
                analytics = analytics,
                selectedPage = selectedPage,
                coroutineScope = coroutineScope,
                onUsageAnalyticsDateSelected = onUsageAnalyticsDateSelected,
            )
            .padding(horizontal = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.windowInsetsTopHeight(WindowInsets.statusBars))

            UsageOverviewHeader(
                uiState = uiState,
                analytics = analytics,
                pagerState = pagerState,
                todayPage = todayPage,
                selectedPage = selectedPage,
                onUsageAnalyticsDateSelected = onUsageAnalyticsDateSelected,
                onUsageAnalyticsTodaySelected = onUsageAnalyticsTodaySelected,
                onHelpClicked = onHelpClicked,
                onNavigateToSettings = onNavigateToSettings,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ReelCountCard(
                    count = analytics.dayReelCount,
                    limit = if (analytics.selectedDate == analytics.today && uiState.blockOption == BlockOption.ReelLimit) {
                        uiState.settings.reelLimit
                    } else {
                        0
                    },
                )
                Spacer(modifier = Modifier.height(8.dp))

                AnimatedVisibility(
                    visible = analytics.selectedDate == analytics.today,
                    enter = expandVertically(
                        expandFrom = Alignment.Top,
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    ) + fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
                    exit = shrinkVertically(
                        shrinkTowards = Alignment.Top,
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    ) + fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
                ) {
                    TodayBlockingControls(
                        uiState = uiState,
                        isBlockingActive = isBlockingActive,
                        isPauseActive = isPauseActive,
                        pauseRemainingMillis = pauseRemainingMillis,
                        onBlockOptionSelected = onBlockOptionSelected,
                        onConfigureDailyLimit = onConfigureDailyLimit,
                        onIntervalTimerClick = onIntervalTimerClick,
                        onIntervalTimerEdit = onIntervalTimerEdit,
                        onBlockedHoursClick = onBlockedHoursClick,
                        onPauseToggle = onPauseToggle,
                        onConfigureReelLimit = onConfigureReelLimit,
                    )
                }

                InlineUsageAnalyticsPanel(
                    analytics = analytics,
                    sessionChunksExpanded = sessionChunksExpanded,
                    onToggleSessionChunks = { sessionChunksExpanded = !sessionChunksExpanded },
                )

                if (analytics.selectedDate == analytics.today) {
                    Spacer(modifier = Modifier.height(24.dp))
                    WeekdayAverageSection(
                        weekdayAverages = analytics.weekdayAverages,
                        weekdayReelAverages = analytics.weekdayReelAverages,
                        selectedPeriod = uiState.averagePeriod,
                        onPeriodSelected = { onAveragePeriodSelected(it) },
                    )
                }
            }

            Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }

        if (showDebugPanel) {
            FloatingDebugUsagePanel(
                sessionSegments = analytics.sessionSegments,
                selectedDate = analytics.selectedDate,
                isExpanded = isDebugExpanded,
                onToggleExpanded = { isDebugExpanded = !isDebugExpanded },
                onUsageChanged = onDebugUsageChanged,
                onReset = {
                    onDebugUsageReset()
                },
                forceLegacyOverlay = forceLegacyOverlay,
                onForceLegacyOverlayChanged = onForceLegacyOverlayChanged,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun UsageOverviewHeader(
    modifier: Modifier = Modifier,
    uiState: HomeUiState,
    analytics: UsageAnalyticsUiState,
    pagerState: PagerState,
    todayPage: Int,
    selectedPage: Int,
    onUsageAnalyticsDateSelected: (LocalDate) -> Unit,
    onUsageAnalyticsTodaySelected: () -> Unit,
    onHelpClicked: () -> Unit,
    onNavigateToSettings: () -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            if (todayPage > 0) {
                DateNavigator(
                    selectedDate = analytics.selectedDate,
                    today = analytics.today,
                    canGoBack = selectedPage > 0,
                    canGoForward = selectedPage < todayPage,
                    onDateClick = onUsageAnalyticsTodaySelected,
                    onPrevious = {
                        val targetPage = (selectedPage - 1).coerceAtLeast(0)
                        onUsageAnalyticsDateSelected(analytics.dataStartDate.plusDays(targetPage.toLong()))
                    },
                    onNext = {
                        val targetPage = (selectedPage + 1).coerceAtMost(todayPage)
                        onUsageAnalyticsDateSelected(analytics.dataStartDate.plusDays(targetPage.toLong()))
                    },
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 8.dp),
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HelpButton(
                    onClick = onHelpClicked,
                )

                SettingsButton(
                    onClick = onNavigateToSettings,
                )
            }
        }

        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            userScrollEnabled = false,
        ) { page ->
            val pageDate = remember(page, analytics.dataStartDate) {
                analytics.dataStartDate.plusDays(page.toLong())
            }
            val pageAnalytics = remember(pageDate, analytics.daySummaries) {
                analyticsForDate(analytics = analytics, date = pageDate)
            }
            val isTodayPage = pageDate == analytics.today

            ProgressCard(
                blockOption = if (isTodayPage) uiState.blockOption else BlockOption.NothingSelected,
                progress = if (isTodayPage) uiState.progress else 0,
                currentUsage = if (isTodayPage) uiState.currentUsage else pageAnalytics.dailyTotalMillis,
                limitMillis = if (isTodayPage) {
                    when (uiState.blockOption) {
                        BlockOption.DailyLimit -> uiState.settings.dailyLimitMillis
                        BlockOption.IntervalTimer -> uiState.settings.intervalAllowanceMillis
                        else -> 0L
                    }
                } else {
                    0L
                },
                intervalLengthMillis = if (isTodayPage) uiState.settings.intervalLengthMillis else 0L,
                intervalUsage = if (isTodayPage) uiState.intervalUsage else IntervalUsage.NOT_STARTED,
                reelCount = if (isTodayPage) uiState.todayReelCount else 0,
                reelLimit = if (isTodayPage) uiState.settings.reelLimit else 0,
                listSessionSegments = if (isTodayPage) uiState.listSessionSegments else pageAnalytics.sessionSegments,
                onClick = onUsageAnalyticsTodaySelected,
            )
        }
    }
}

@Composable
private fun DateNavigator(
    selectedDate: LocalDate,
    today: LocalDate,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onDateClick: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hapticHelper = rememberHapticHelper()
    val dateLabel = if (selectedDate == today) {
        stringResource(R.string.usage_analytics_today)
    } else {
        selectedDate.formatHeaderDate()
    }

    Surface(
        modifier = modifier.height(40.dp),
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.1f)),
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // An arrow with nowhere to go slides away instead of sitting there dimmed
            AnimatedVisibility(
                visible = canGoBack,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally(),
            ) {
                DateNavButton(
                    onClick = onPrevious,
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.usage_analytics_previous_day),
                )
            }
            AnimatedContent(
                targetState = dateLabel,
                label = "selectedDateLabel",
            ) { label ->
                Text(
                    text = label,
                    modifier = Modifier
                        .widthIn(max = 176.dp)
                        .clickable(
                            enabled = selectedDate != today,
                            onClick = {
                                hapticHelper.playClick()
                                onDateClick()
                            },
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AnimatedVisibility(
                visible = canGoForward,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally(),
            ) {
                DateNavButton(
                    onClick = onNext,
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.usage_analytics_next_day),
                )
            }
        }
    }
}

@Composable
private fun DateNavButton(onClick: () -> Unit, imageVector: ImageVector, contentDescription: String) {
    val hapticHelper = rememberHapticHelper()
    IconButton(
        onClick = {
            hapticHelper.playClick()
            onClick()
        },
        modifier = Modifier.size(34.dp),
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            modifier = Modifier.size(22.dp),
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f),
        )
    }
}

@Composable
private fun LocalDate.formatHeaderDate(): String {
    val locale = LocalLocale.current.platformLocale
    // Let the locale decide the order and punctuation, e.g. "Wed, Oct 7", "Wed 7 Oct", "10月7日(水)".
    val formatter = remember(locale) {
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEMMMd"), locale)
    }
    return format(formatter)
}

@Composable
private fun rememberPauseRemainingTime(pauseUntilMillis: Long): Long {
    val isInspectionMode = LocalInspectionMode.current

    fun calculateRemaining(): Long {
        if (pauseUntilMillis <= 0L) return 0L
        val delta = pauseUntilMillis - System.currentTimeMillis()
        return delta.coerceAtLeast(0L)
    }

    var remaining by remember(pauseUntilMillis) {
        mutableLongStateOf(calculateRemaining())
    }

    LaunchedEffect(pauseUntilMillis, isInspectionMode) {
        if (pauseUntilMillis <= 0L || isInspectionMode) {
            remaining = calculateRemaining()
        } else {
            while (isActive) {
                remaining = calculateRemaining()
                if (remaining <= 0L) break
                delay(1_000L.milliseconds)
            }
        }
    }

    return remaining
}

@Composable
fun HelpButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val hapticHelper = rememberHapticHelper()
    FilledTonalIconButton(
        onClick = {
            hapticHelper.playClick()
            onClick()
        },
        modifier = modifier,
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Icon(
            painter = painterResource(id = R.drawable.baseline_help_outline_24),
            contentDescription = stringResource(R.string.help),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
fun SettingsButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val hapticHelper = rememberHapticHelper()
    val sharedTransitionScope = LocalSharedTransitionScope.current

    val sharedBoundsModifier = if (sharedTransitionScope != null) {
        val animatedVisibilityScope = LocalNavAnimatedContentScope.current
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = SETTINGS_TRANSITION_KEY),
                animatedVisibilityScope = animatedVisibilityScope,
                clipInOverlayDuringTransition = OverlayClip(clipShape = RoundedCornerShape(50)),
            )
        }
    } else {
        Modifier
    }

    FilledTonalIconButton(
        onClick = {
            hapticHelper.playClick()
            onClick()
        },
        modifier = modifier.then(sharedBoundsModifier),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_settings),
            contentDescription = stringResource(R.string.settings),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun HomeBackground(
    modifier: Modifier = Modifier,
    accentColor: Color? = null,
    accentStrength: Float = 0f,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier.background(MaterialTheme.colorScheme.background)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .radialGradientScrim(
                    baseColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                    accentColor = accentColor?.copy(alpha = 0.22f),
                    accentStrength = accentStrength,
                ),
        )
        content()
    }
}

fun Modifier.dateSwipeGesture(
    pagerState: PagerState,
    todayPage: Int,
    dateSwipeThresholdPx: Float,
    analytics: UsageAnalyticsUiState,
    selectedPage: Int,
    coroutineScope: kotlinx.coroutines.CoroutineScope,
    onUsageAnalyticsDateSelected: (LocalDate) -> Unit,
): Modifier = this.pointerInput(
    pagerState,
    dateSwipeThresholdPx,
    selectedPage,
    todayPage,
    analytics.dataStartDate,
    analytics.selectedDate,
) {
    var totalDragX = 0f
    var dragStartPage = selectedPage
    detectHorizontalDragGestures(
        onDragStart = {
            totalDragX = 0f
            dragStartPage = selectedPage
        },
        onHorizontalDrag = { change, dragAmount ->
            change.consume()
            totalDragX += dragAmount
            pagerState.dispatchRawDelta(-dragAmount)
        },
        onDragEnd = {
            val targetPage = when {
                totalDragX <= -dateSwipeThresholdPx -> dragStartPage + 1
                totalDragX >= dateSwipeThresholdPx -> dragStartPage - 1
                else -> dragStartPage
            }.coerceIn(0, todayPage)
            val targetDate = analytics.dataStartDate.plusDays(targetPage.toLong())

            if (targetDate != analytics.selectedDate) {
                onUsageAnalyticsDateSelected(targetDate)
            }

            coroutineScope.launch {
                pagerState.animateScrollToPage(targetPage)
            }
        },
        onDragCancel = {
            coroutineScope.launch {
                pagerState.animateScrollToPage(dragStartPage)
            }
        },
    )
}

@DevicePreviews
@Composable
fun HomeScreenPreview() {
    val mockState = HomeUiState(
        blockOption = BlockOption.DailyLimit,
        settings = BlockingSettings(dailyLimitMillis = TimeUnit.MINUTES.toMillis(60)),
        currentUsage = TimeUnit.MINUTES.toMillis(42),
        progress = 70,
        listSessionSegments = listOf(
            SessionSegment(BlockableApp.FACEBOOK, TimeUnit.MINUTES.toMillis(8), LocalDateTime.of(2026, 10, 2, 0, 55)),
            SessionSegment(BlockableApp.FACEBOOK_LITE, TimeUnit.MINUTES.toMillis(5), LocalDateTime.of(2026, 10, 2, 1, 0)),
            SessionSegment(BlockableApp.REELS, TimeUnit.MINUTES.toMillis(10), LocalDateTime.of(2026, 10, 2, 1, 2)),
            SessionSegment(BlockableApp.REELS, TimeUnit.MINUTES.toMillis(3), LocalDateTime.of(2026, 10, 2, 1, 2)),
            SessionSegment(BlockableApp.SHORTS, TimeUnit.MINUTES.toMillis(3), LocalDateTime.of(2026, 10, 2, 1, 2)),
        ),
    )

    ScrollessTheme {
        HomeBackground(modifier = Modifier.fillMaxSize()) {
            HomeContent(
                uiState = mockState,
                onBlockOptionSelected = {},
                onConfigureDailyLimit = {},
                onHelpClicked = {},
                onIntervalTimerClick = {},
                onIntervalTimerEdit = {},
                onBlockedHoursClick = {},
                onPauseToggle = { _ -> },
            )
        }
    }
}

@Preview(name = "Block All Active")
@Composable
fun PreviewBlockAll() {
    ScrollessTheme {
        HomeContent(
            uiState = HomeUiState(blockOption = BlockOption.BlockAll),
            onBlockOptionSelected = {},
            onConfigureDailyLimit = {},
            onHelpClicked = {},
            onIntervalTimerClick = {},
            onIntervalTimerEdit = {},
            onBlockedHoursClick = {},
            onPauseToggle = { _ -> },
        )
    }
}

@Preview(name = "Nothing Selected")
@Composable
fun PreviewNothingSelected() {
    ScrollessTheme {
        HomeContent(
            uiState = HomeUiState(blockOption = BlockOption.NothingSelected, currentUsage = 3590000L),
            onBlockOptionSelected = {},
            onConfigureDailyLimit = {},
            onHelpClicked = {},
            onIntervalTimerClick = {},
            onIntervalTimerEdit = {},
            onBlockedHoursClick = {},
            onPauseToggle = { _ -> },
        )
    }
}

@Preview(name = "Interval Timer Selected")
@Composable
fun PreviewIntervalTimerSelected() {
    ScrollessTheme {
        HomeContent(
            uiState = HomeUiState(
                blockOption = BlockOption.IntervalTimer,
                settings = BlockingSettings(
                    intervalAllowanceMillis = TimeUnit.MINUTES.toMillis(5),
                    intervalLengthMillis = TimeUnit.MINUTES.toMillis(60),
                ),
                intervalUsage = IntervalUsage(
                    startMillis = System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(30),
                    usageMillis = TimeUnit.MINUTES.toMillis(3),
                ),
                currentUsage = TimeUnit.MINUTES.toMillis(42),
            ),
            onBlockOptionSelected = {},
            onConfigureDailyLimit = {},
            onHelpClicked = {},
            onIntervalTimerClick = {},
            onIntervalTimerEdit = {},
            onBlockedHoursClick = {},
            onPauseToggle = { _ -> },
        )
    }
}

@Preview(name = "Interval Timer Active")
@Composable
fun PreviewIntervalTimer() {
    ScrollessTheme {
        HomeContent(
            uiState = HomeUiState(
                blockOption = BlockOption.IntervalTimer,
                settings = BlockingSettings(
                    intervalAllowanceMillis = TimeUnit.MINUTES.toMillis(5),
                    intervalLengthMillis = TimeUnit.MINUTES.toMillis(60),
                ),
                intervalUsage = IntervalUsage(
                    startMillis = System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(45),
                    usageMillis = TimeUnit.MINUTES.toMillis(4),
                ),
                currentUsage = TimeUnit.MINUTES.toMillis(50),
            ),
            onBlockOptionSelected = {},
            onConfigureDailyLimit = {},
            onHelpClicked = {},
            onIntervalTimerClick = {},
            onIntervalTimerEdit = {},
            onBlockedHoursClick = {},
            onPauseToggle = { _ -> },
        )
        IntervalTimerDialog(
            initialBreakMillis = TimeUnit.MINUTES.toMillis(60),
            initialAllowanceMillis = TimeUnit.MINUTES.toMillis(5),
            onConfirm = { _, _ -> },
            onDismiss = {},
        )
    }
}

@Preview(name = "Help Dialog")
@Composable
fun PreviewHelpDialog() {
    ScrollessTheme {
        HomeContent(
            uiState = HomeUiState(blockOption = BlockOption.BlockAll),
            onBlockOptionSelected = {},
            onConfigureDailyLimit = {},
            onHelpClicked = {},
            onIntervalTimerClick = {},
            onIntervalTimerEdit = {},
            onBlockedHoursClick = {},
            onPauseToggle = { _ -> },
        )
        HelpDialog { }
    }
}

@Preview(name = "Accessibility Explainer")
@Composable
fun PreviewAccessibilityExplainer() {
    ScrollessTheme {
        HomeContent(
            uiState = HomeUiState(blockOption = BlockOption.NothingSelected),
            onBlockOptionSelected = {},
            onConfigureDailyLimit = {},
            onHelpClicked = {},
            onIntervalTimerClick = {},
            onIntervalTimerEdit = {},
            onBlockedHoursClick = {},
            onPauseToggle = { _ -> },
        )
        AccessibilityExplainerBottomSheet { }
    }
}

@Preview(name = "Accessibility success dialog")
@Composable
fun PreviewAccessibilitySuccessDialog() {
    ScrollessTheme {
        HomeContent(
            uiState = HomeUiState(blockOption = BlockOption.NothingSelected),
            onBlockOptionSelected = {},
            onConfigureDailyLimit = {},
            onHelpClicked = {},
            onIntervalTimerClick = {},
            onIntervalTimerEdit = {},
            onBlockedHoursClick = {},
            onPauseToggle = { _ -> },
        )
        AccessibilitySuccessBottomSheetPreview()
    }
}
